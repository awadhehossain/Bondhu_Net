package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.ChannelForm;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.ChannelService;
import com.error404.bondhunet.service.ChannelService.JoinOutcome;
import com.error404.bondhunet.service.ChannelService.JoinResult;
import com.error404.bondhunet.service.NotAllowedException;
import com.error404.bondhunet.service.Permissions;
import com.error404.bondhunet.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Join a private channel with a 6-digit code, create a channel (Teacher, CR, Admin),
 * and see the members of a private channel (its creator or an Admin).
 * With JavaScript on, code-tiles.js calls POST /api/channels/join instead and plays the animations;
 * the join form here is the plain-HTML fallback.
 */
@Controller
public class ChannelController {

    private final ChannelService channelService;
    private final UserService userService;

    public ChannelController(ChannelService channelService, UserService userService) {
        this.channelService = channelService;
        this.userService = userService;
    }

    // ---------- Join with a code (everyone) ----------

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
        return redirectTo(outcome.channel());
    }

    // ---------- New channel (Teacher, CR, Admin) ----------

    @GetMapping("/channels/new")
    public String newChannelPage(@SessionAttribute(SessionKeys.USER_ID) Long userId, Model model) {
        User me = allowedToCreate(userId);
        if (!model.containsAttribute("channelForm")) {
            model.addAttribute("channelForm", new ChannelForm());
        }
        model.addAttribute("canMakePublic", Permissions.canCreatePublicChannel(me.getRole()));
        return "channels/new";
    }

    @PostMapping("/channels/new")
    public String create(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                         @Valid @ModelAttribute("channelForm") ChannelForm form, BindingResult errors,
                         Model model, RedirectAttributes redirect) {
        User me = allowedToCreate(userId);
        model.addAttribute("canMakePublic", Permissions.canCreatePublicChannel(me.getRole()));
        if (errors.hasErrors()) {
            return "channels/new";
        }
        try {
            Channel channel = channelService.createFor(me, form);
            redirect.addFlashAttribute("notice", channel.isPrivateChannel()
                    ? "Channel created. Share the join code " + channel.getJoinCode() + " with your batch."
                    : "Channel created. Everyone can read it.");
            return redirectTo(channel);
        } catch (NotAllowedException e) {
            errors.rejectValue("name", "taken", e.getMessage());
            return "channels/new";
        }
    }

    // ---------- Members of a private channel (its creator or an Admin) ----------

    @GetMapping("/channels/{name}/members")
    public String members(@SessionAttribute(SessionKeys.USER_ID) Long userId, @PathVariable String name,
                          Model model) {
        User me = userService.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        Channel channel = channelService.findByName(name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!Permissions.canSeeMembers(me.getRole(), me.getId(), channel.getCreatedById())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the channel's creator or an admin can see members.");
        }
        model.addAttribute("channel", channel);
        model.addAttribute("members", channel.isPrivateChannel() ? channelService.members(channel) : List.of());
        return "channels/members";
    }

    // ---------- Helpers ----------

    private User allowedToCreate(Long userId) {
        User me = userService.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        if (!Permissions.canCreateChannel(me.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Students can't create channels.");
        }
        return me;
    }

    private static String redirectTo(Channel channel) {
        return "redirect:/app?channel=" + UriUtils.encode(channel.getName(), StandardCharsets.UTF_8);
    }
}
