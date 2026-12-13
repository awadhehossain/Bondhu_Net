package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.service.ChannelService;
import com.error404.bondhunet.service.ChannelService.JoinOutcome;
import com.error404.bondhunet.service.ChannelService.JoinResult;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;

/**
 * Join a private channel with a 6-digit code.
 * With JavaScript on, code-tiles.js calls POST /api/channels/join instead and plays the animations;
 * this controller is the plain-HTML fallback.
 */
@Controller
public class ChannelController {

    private final ChannelService channelService;

    public ChannelController(ChannelService channelService) {
        this.channelService = channelService;
    }

    @GetMapping("/channels/join")
    public String joinPage() {
        return "join";
    }

    @PostMapping("/channels/join")
    public String join(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                       @RequestParam(name = "digit", required = false) String[] digits,
                       Model model) {
        String code = digits == null ? "" : String.join("", digits).replaceAll("\\s", "");
        JoinOutcome outcome = channelService.joinWithCode(userId, code);
        if (outcome.result() == JoinResult.INVALID) {
            model.addAttribute("codeError", "That code didn't match. Try again.");
            return "join";
        }
        return "redirect:/app?channel=" + UriUtils.encode(outcome.channel().getName(), StandardCharsets.UTF_8);
    }
}
