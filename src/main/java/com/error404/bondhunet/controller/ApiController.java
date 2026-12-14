package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.ApiDtos.CodeRequest;
import com.error404.bondhunet.dto.ApiDtos.CodeResponse;
import com.error404.bondhunet.dto.ApiDtos.DiscoveryView;
import com.error404.bondhunet.dto.ApiDtos.MessageView;
import com.error404.bondhunet.dto.ApiDtos.NetworkResponse;
import com.error404.bondhunet.dto.ApiDtos.NodeView;
import com.error404.bondhunet.dto.ApiDtos.PeerView;
import com.error404.bondhunet.dto.ApiDtos.ResendResponse;
import com.error404.bondhunet.dto.ApiDtos.StatsResponse;
import com.error404.bondhunet.dto.ApiDtos.ThemeRequest;
import com.error404.bondhunet.dto.ApiDtos.ThemeResponse;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.Theme;
import com.error404.bondhunet.network.DiscoveryService;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.service.AuthFlowService;
import com.error404.bondhunet.service.AuthFlowService.ResendOutcome;
import com.error404.bondhunet.service.AuthFlowService.VerifyOutcome;
import com.error404.bondhunet.service.ChannelService;
import com.error404.bondhunet.service.ChannelService.JoinOutcome;
import com.error404.bondhunet.service.MessageService;
import com.error404.bondhunet.service.PeerService;
import com.error404.bondhunet.service.StatsService;
import com.error404.bondhunet.service.ThemeService;
import com.error404.bondhunet.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

/** JSON endpoints used by the small JavaScript files for live parts of the UI. */
@RestController
@RequestMapping("/api")
public class ApiController {

    private final StatsService statsService;
    private final ThemeService themeService;
    private final UserService userService;
    private final ChannelService channelService;
    private final MessageService messageService;
    private final PeerService peerService;
    private final NodeIdentity nodeIdentity;
    private final DiscoveryService discoveryService;
    private final AuthFlowService authFlow;

    public ApiController(StatsService statsService, ThemeService themeService, UserService userService,
                         ChannelService channelService, MessageService messageService, PeerService peerService,
                         NodeIdentity nodeIdentity, DiscoveryService discoveryService, AuthFlowService authFlow) {
        this.statsService = statsService;
        this.themeService = themeService;
        this.userService = userService;
        this.channelService = channelService;
        this.messageService = messageService;
        this.peerService = peerService;
        this.nodeIdentity = nodeIdentity;
        this.discoveryService = discoveryService;
        this.authFlow = authFlow;
    }

    @GetMapping("/stats")
    public StatsResponse stats() {
        return statsService.current();
    }

    /** Saves the theme for logged-in users in MySQL and, for everyone, in a cookie. */
    @PostMapping("/theme")
    public ThemeResponse theme(@RequestBody ThemeRequest body, HttpSession session, HttpServletResponse response) {
        Theme theme = Theme.parse(body == null ? null : body.theme());
        if (session.getAttribute(SessionKeys.USER_ID) instanceof Long userId) {
            userService.updateTheme(userId, theme);
        }
        themeService.writeCookie(theme, response);
        return new ThemeResponse(theme.css());
    }

    @PostMapping("/channels/join")
    public CodeResponse join(@SessionAttribute(SessionKeys.USER_ID) Long userId, @RequestBody CodeRequest body) {
        String code = body == null || body.code() == null ? "" : body.code().replaceAll("\\s", "");
        JoinOutcome outcome = channelService.joinWithCode(userId, code);
        return switch (outcome.result()) {
            case INVALID -> CodeResponse.failure("invalid", "That code didn't match. Try again.", null);
            case ALREADY_MEMBER -> CodeResponse.success("already",
                    "You're already in #" + outcome.channel().getName(),
                    "This channel's messages already live on this laptop.", redirectFor(outcome.channel()));
            case JOINED -> CodeResponse.success("joined",
                    "You're in #" + outcome.channel().getName(),
                    "This channel's messages now live on this laptop.", redirectFor(outcome.channel()));
        };
    }

    // ---------- Two-step verification (sign-up and login) ----------

    /** Step 2: checks the 6-digit code from the email. Public: the user isn't logged in yet. */
    @PostMapping("/otp/verify")
    public CodeResponse verifyCode(@RequestBody CodeRequest body, HttpServletRequest request,
                                   HttpServletResponse response) {
        String code = body == null || body.code() == null ? "" : body.code().replaceAll("\\s", "");
        VerifyOutcome outcome = authFlow.verify(request, code);
        if (outcome.ok()) {
            themeService.writeCookie(outcome.theme(), response);
            return CodeResponse.success("verified", outcome.title(), outcome.subtitle(), outcome.redirect());
        }
        return CodeResponse.failure(outcome.status().name().toLowerCase(), outcome.message(), outcome.redirect());
    }

    @PostMapping("/otp/resend")
    public ResendResponse resendCode(HttpSession session) {
        ResendOutcome outcome = authFlow.resend(session);
        return switch (outcome.status()) {
            case SENT -> new ResendResponse("sent", outcome.retryInSeconds(), "We sent a new code.");
            case WAIT -> new ResendResponse("wait", outcome.retryInSeconds(),
                    "Please wait a few seconds before asking again.");
            case NO_SESSION -> new ResendResponse("no_session", 0, "Your sign-in timed out. Please start again.");
        };
    }

    @GetMapping("/messages")
    public ResponseEntity<List<MessageView>> messages(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                                                      @RequestParam String channel,
                                                      @RequestParam(required = false) Long after) {
        Optional<Channel> found = channelService.findByName(channel);
        if (found.isEmpty() || !channelService.canAccess(userId, found.get())) {
            return ResponseEntity.notFound().build();
        }
        List<MessageView> views = messageService.feedAfter(found.get().getId(), after)
                .stream().map(MessageView::of).toList();
        return ResponseEntity.ok(views);
    }

    @GetMapping("/peers")
    public NetworkResponse peers() {
        NodeView node = new NodeView(nodeIdentity.getNodeId(), nodeIdentity.getNodeName(), nodeIdentity.getTcpPort());
        DiscoveryView discovery = new DiscoveryView(discoveryService.isRunning(), discoveryService.getStatus(),
                discoveryService.getBeaconIntervalMs(), discoveryService.getNextBeaconInMs());
        List<PeerView> peers = peerService.all().stream().map(PeerView::of).toList();
        return new NetworkResponse(node, discovery, peers);
    }

    private static String redirectFor(Channel channel) {
        return "/app?channel=" + UriUtils.encode(channel.getName(), StandardCharsets.UTF_8);
    }
}
