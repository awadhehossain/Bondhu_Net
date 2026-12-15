package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.NoticeForm;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.ChannelService;
import com.error404.bondhunet.service.MessageService;
import com.error404.bondhunet.service.NotAllowedException;
import com.error404.bondhunet.service.Permissions;
import com.error404.bondhunet.service.UserService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/**
 * Notice board: every official notice in the channels this user can open, newest first.
 * Teachers and Admins can post in any of those channels, a CR only in channels the CR created.
 */
@Controller
public class NoticeController {

    private final UserService userService;
    private final ChannelService channelService;
    private final MessageService messageService;

    public NoticeController(UserService userService, ChannelService channelService, MessageService messageService) {
        this.userService = userService;
        this.channelService = channelService;
        this.messageService = messageService;
    }

    @GetMapping("/notices")
    public String notices(@SessionAttribute(SessionKeys.USER_ID) Long userId, Model model) {
        User me = userService.findById(userId).orElse(null);
        if (me == null) {
            return "redirect:/login";
        }
        if (!model.containsAttribute("noticeForm")) {
            model.addAttribute("noticeForm", new NoticeForm());
        }
        fill(me, model);
        return "notices";
    }

    @PostMapping("/notices")
    public String post(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                       @Valid @ModelAttribute("noticeForm") NoticeForm form, BindingResult errors,
                       Model model, RedirectAttributes redirect) {
        User me = userService.findById(userId).orElse(null);
        if (me == null) {
            return "redirect:/login";
        }
        Channel channel = form.getChannelId() == null ? null
                : channelService.findById(form.getChannelId())
                        .filter(c -> channelService.canAccess(userId, c)).orElse(null);
        if (channel == null && !errors.hasFieldErrors("channelId")) {
            errors.rejectValue("channelId", "missing", "Choose a channel.");
        }
        if (errors.hasErrors()) {
            fill(me, model);
            return "notices";
        }
        try {
            messageService.postNotice(me, channel, form.getContent());
        } catch (NotAllowedException e) {
            errors.rejectValue("channelId", "notAllowed", e.getMessage());
            fill(me, model);
            return "notices";
        }
        redirect.addFlashAttribute("notice", "Notice posted in " + channel.getName() + ".");
        return "redirect:/notices";
    }

    private void fill(User me, Model model) {
        List<Channel> visible = channelService.visibleTo(me.getId());
        List<Channel> postable = visible.stream()
                .filter(c -> Permissions.canPostNotice(me.getRole(), me.getId(), c.getCreatedById()))
                .toList();
        model.addAttribute("notices", messageService.notices(visible.stream().map(Channel::getId).toList()));
        model.addAttribute("postable", postable);
        model.addAttribute("canPost", Permissions.can(me.getRole(), Permissions.Task.POST_NOTICE));
    }
}
