package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.entity.Peer;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.service.AuthFlowService;
import com.error404.bondhunet.service.PeerService;
import com.error404.bondhunet.service.ResumeTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.SessionAttribute;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Failover: when this laptop goes off, the browsers using it move to another laptop by themselves.
 * 1. /api/heartbeat (every 5 s from failover.js): "still here", the other laptops' web addresses,
 *    and once after login the browser's resume token.
 * 2. If the heartbeat stops answering, failover.js opens another laptop's /resume page with the token.
 * 3. /api/resume there checks the token (its hash came by account sync) and starts a login that skips
 *    the password: only the campus code (or SMS code) is asked on /verify.
 */
@Controller
public class FailoverController {

    public record Server(String name, String url) {
    }

    public record Heartbeat(String node, List<Server> servers, String resumeToken) {
    }

    public record ResumeRequest(String token, String next) {
    }

    public record ResumeResponse(boolean ok, String message, String redirect) {
    }

    private final PeerService peerService;
    private final NodeIdentity self;
    private final ResumeTokenService resumeTokens;
    private final AuthFlowService authFlow;

    public FailoverController(PeerService peerService, NodeIdentity self, ResumeTokenService resumeTokens,
                              AuthFlowService authFlow) {
        this.peerService = peerService;
        this.self = self;
        this.resumeTokens = resumeTokens;
        this.authFlow = authFlow;
    }

    /** Public and tiny: another laptop's page checks with it that this laptop is up. */
    @GetMapping(value = "/api/ping", produces = MediaType.TEXT_PLAIN_VALUE)
    @ResponseBody
    public String ping() {
        return "ok";
    }

    /** Logged-in pages call this every 5 s (it also keeps the person's dot on the network map). */
    @GetMapping("/api/heartbeat")
    @ResponseBody
    public Heartbeat heartbeat(@SessionAttribute(SessionKeys.USER_ID) Long userId, HttpSession session) {
        List<Server> servers = new ArrayList<>();
        for (Peer p : peerService.online()) {
            String url = peerService.webUrl(p);
            if (url != null) {
                servers.add(new Server(p.getNodeName(), url));
            }
        }
        // A new token is handed to the browser once, right after login
        Object fresh = session.getAttribute(SessionKeys.RESUME_FRESH);
        session.removeAttribute(SessionKeys.RESUME_FRESH);
        return new Heartbeat(self.getNodeName(), servers, fresh instanceof String s ? s : null);
    }

    /** The page a browser opens on this laptop after its own laptop went off. */
    @GetMapping("/resume")
    public String resumePage(Model model) {
        model.addAttribute("nodeName", self.getNodeName());
        return "resume";
    }

    @PostMapping("/api/resume")
    @ResponseBody
    public ResumeResponse resume(@RequestBody ResumeRequest body, HttpServletRequest request) {
        String next = AuthController.safeNext(body == null ? null : body.next());
        if (next.isEmpty() || next.startsWith("/resume") || next.startsWith("/login")) {
            next = "/app";
        }
        Optional<User> user = resumeTokens.userFor(body == null ? null : body.token());
        if (user.isEmpty()) {
            return new ResumeResponse(false,
                    "This browser can't continue by itself here (it was logged out, or the laptops hadn't "
                            + "synced yet). Please log in.", "/login");
        }
        HttpSession session = request.getSession(true);
        if (user.get().getId().equals(session.getAttribute(SessionKeys.USER_ID))) {
            return new ResumeResponse(true, null, next); // already logged in here
        }
        authFlow.startResume(user.get(), next, ResumeTokenService.hash(body.token()), session);
        return new ResumeResponse(true, null, "/verify");
    }
}
