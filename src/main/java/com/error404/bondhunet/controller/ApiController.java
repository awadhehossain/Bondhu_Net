package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.ApiDtos.CodeRequest;
import com.error404.bondhunet.dto.ApiDtos.CodeResponse;
import com.error404.bondhunet.dto.ApiDtos.DiscoveryView;
import com.error404.bondhunet.dto.ApiDtos.FeedResponse;
import com.error404.bondhunet.dto.ApiDtos.MessageView;
import com.error404.bondhunet.dto.ApiDtos.SyncView;
import com.error404.bondhunet.dto.ApiDtos.NetworkResponse;
import com.error404.bondhunet.dto.ApiDtos.NodeView;
import com.error404.bondhunet.dto.ApiDtos.OnlineView;
import com.error404.bondhunet.dto.ApiDtos.PeerView;
import com.error404.bondhunet.dto.ApiDtos.ResendResponse;
import com.error404.bondhunet.dto.ApiDtos.StatsResponse;
import com.error404.bondhunet.dto.ApiDtos.ThemeRequest;
import com.error404.bondhunet.dto.ApiDtos.ThemeResponse;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.Message;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.sync.SyncService;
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
import com.error404.bondhunet.service.PresenceService;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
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
    private final FeedViews feedViews;
    private final SyncService syncService;
    private final PresenceService presence;

    public ApiController(StatsService statsService, ThemeService themeService, UserService userService,
                         ChannelService channelService, MessageService messageService, PeerService peerService,
                         NodeIdentity nodeIdentity, DiscoveryService discoveryService, AuthFlowService authFlow,
                         FeedViews feedViews, SyncService syncService, PresenceService presence) {
        this.presence = presence;
        this.statsService = statsService;
        this.themeService = themeService;
        this.userService = userService;
        this.channelService = channelService;
        this.messageService = messageService;
        this.peerService = peerService;
        this.nodeIdentity = nodeIdentity;
        this.discoveryService = discoveryService;
        this.authFlow = authFlow;
        this.feedViews = feedViews;
        this.syncService = syncService;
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

    /** Step 2: checks the 6-digit code (campus code or SMS code). Public: the user isn't logged in yet. */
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
            case NOT_NEEDED -> new ResendResponse("not_needed", 0, "Nothing is sent: use the campus code from your admin.");
        };
    }

    /**
     * Live feed, polled by app.js every 3 s: messages after the last one the page has (written here or
     * arrived by sync), and messages removed in the last 10 minutes so open pages take them away.
     */
    @GetMapping("/messages")
    public ResponseEntity<FeedResponse> messages(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                                                 @RequestParam String channel,
                                                 @RequestParam(required = false) Long after) {
        Optional<Channel> found = channelService.findByName(channel);
        Optional<User> me = userService.findById(userId);
        if (found.isEmpty() || me.isEmpty() || !channelService.canAccess(userId, found.get())) {
            return ResponseEntity.notFound().build();
        }
        List<Message> fresh = messageService.feedAfter(found.get().getId(), after);
        FeedViews.Extras extras = feedViews.extras(me.get(), fresh, found.get().getCreatedById());
        List<MessageView> views = fresh.stream().map(m -> feedViews.view(m, me.get(), extras)).toList();
        List<Long> removed = messageService.removedSince(found.get().getId(), LocalDateTime.now().minusMinutes(10));
        return ResponseEntity.ok(new FeedResponse(views, removed));
    }

    /** "Sync now" on the Network page: one gossip round right away. */
    @PostMapping("/sync/now")
    public Map<String, Integer> syncNow() {
        return Map.of("started", syncService.syncNow());
    }

    @GetMapping("/peers")
    public NetworkResponse peers(@SessionAttribute(SessionKeys.USER_ID) Long userId) {
        NodeView node = new NodeView(nodeIdentity.getNodeId(), nodeIdentity.getNodeName(), nodeIdentity.getTcpPort());
        DiscoveryView discovery = new DiscoveryView(discoveryService.isRunning(), discoveryService.getStatus(),
                discoveryService.getBeaconIntervalMs(), discoveryService.getNextBeaconInMs());
        SyncView sync = new SyncView(syncService.isRunning(), syncService.getStatus(), syncService.getGossipIntervalMs(),
                syncService.getNextSyncInMs(), syncService.getTotalSent(), syncService.getTotalReceived(),
                syncService.getQueued(), syncService.networkKeyFingerprint());
        List<PeerView> peers = peerService.all().stream()
                .map(p -> PeerView.of(p, syncService.lastSync(p.getNodeId()).orElse(null),
                        peerService.onlineUsers(p), syncService.trustOf(p))).toList();
        boolean admin = userService.findById(userId).map(u -> u.getRole() == Role.ADMIN).orElse(false);
        List<OnlineView> online = presence.online().stream().map(s -> OnlineView.of(s, userId, admin)).toList();
        return new NetworkResponse(node, discovery, sync, peers, online);
    }

    private static String redirectFor(Channel channel) {
        return "/app?channel=" + UriUtils.encode(channel.getName(), StandardCharsets.UTF_8);
    }
}
