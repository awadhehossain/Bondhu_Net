package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.MessageForm;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.Message;
import com.error404.bondhunet.entity.Role;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The dashboard: channel list, message feed and composer, role tasks, and the Network panel. */
@Controller
public class AppController {

    private final UserService userService;
    private final ChannelService channelService;
    private final MessageService messageService;
    private final NetworkModel networkModel;

    public AppController(UserService userService, ChannelService channelService, MessageService messageService,
                         NetworkModel networkModel) {
        this.userService = userService;
        this.channelService = channelService;
        this.messageService = messageService;
        this.networkModel = networkModel;
    }

    @GetMapping("/app")
    public String dashboard(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                            @RequestParam(required = false) String channel,
                            @RequestParam(required = false) String welcome,
                            Model model) {
        Optional<User> found = userService.findById(userId);
        if (found.isEmpty()) {
            return "redirect:/login"; // account was deleted while logged in
        }
        User me = found.get();

        List<Channel> channels = channelService.visibleTo(userId);
        Channel selected = pickChannel(channels, channel);
        if (selected == null && channel != null) {
            // Unknown or private channel the user hasn't joined yet
            boolean privateExists = channelService.findByName(channel)
                    .map(Channel::isPrivateChannel).orElse(false);
            if (privateExists) {
                return "redirect:/channels/join";
            }
        }
        if (selected == null && !channels.isEmpty()) {
            selected = channels.get(0);
        }

        if (!model.containsAttribute("messageForm")) {
            MessageForm form = new MessageForm();
            form.setChannelId(selected == null ? null : selected.getId());
            model.addAttribute("messageForm", form);
        }
        List<Message> messages = selected == null ? List.of() : messageService.feed(selected.getId());
        Long creatorId = selected == null ? null : selected.getCreatedById();

        model.addAttribute("channels", channels);
        model.addAttribute("counts", channelService.messageCounts(channels));
        model.addAttribute("selected", selected);
        model.addAttribute("messages", messages);
        model.addAttribute("deletable", deletableIds(me, messages, creatorId));
        model.addAttribute("myTasks", Permissions.tasksFor(me.getRole()));
        model.addAttribute("canCreateChannel", Permissions.canCreateChannel(me.getRole()));
        model.addAttribute("canPostNoticeHere", selected != null
                && Permissions.canPostNotice(me.getRole(), me.getId(), creatorId));
        model.addAttribute("canSeeMembersHere", selected != null && selected.isPrivateChannel()
                && Permissions.canSeeMembers(me.getRole(), me.getId(), creatorId));
        model.addAttribute("adminView", selected != null && channelService.isAdminView(userId, selected));
        model.addAttribute("welcome", welcome != null);
        networkModel.addTo(model);
        return "app";
    }

    @PostMapping("/app/messages")
    public String post(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                       @Valid @ModelAttribute("messageForm") MessageForm form, BindingResult errors,
                       RedirectAttributes redirect) {
        Optional<User> user = userService.findById(userId);
        Optional<Channel> channel = form.getChannelId() == null
                ? Optional.empty() : channelService.findById(form.getChannelId());

        if (user.isEmpty() || channel.isEmpty() || !channelService.canAccess(userId, channel.get())) {
            return "redirect:/app";
        }
        String back = backTo(channel.get().getName());

        if (errors.hasErrors()) {
            redirect.addFlashAttribute("org.springframework.validation.BindingResult.messageForm", errors);
            redirect.addFlashAttribute("messageForm", form);
            return back;
        }
        if (form.isNotice()) {
            try {
                messageService.postNotice(user.get(), channel.get(), form.getContent());
            } catch (NotAllowedException e) {
                redirect.addFlashAttribute("error", e.getMessage());
                redirect.addFlashAttribute("messageForm", form);
                return back;
            }
        } else {
            messageService.post(user.get(), channel.get().getId(), form.getContent());
        }
        return back + "#latest";
    }

    /** Remove a message: the author, a Teacher in a channel they created, or an Admin. */
    @PostMapping("/messages/{id}/delete")
    public String delete(@SessionAttribute(SessionKeys.USER_ID) Long userId, @PathVariable Long id,
                         RedirectAttributes redirect) {
        User me = userService.findById(userId).orElse(null);
        if (me == null) {
            return "redirect:/login";
        }
        try {
            String channelName = messageService.delete(me, id);
            redirect.addFlashAttribute("notice", "Message removed.");
            return backTo(channelName);
        } catch (NotAllowedException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/app";
        }
    }

    /** Ids of messages this user may remove, so the page shows the remove button only on those. */
    private static Set<Long> deletableIds(User me, List<Message> messages, Long channelCreatorId) {
        Set<Long> ids = new HashSet<>();
        for (Message m : messages) {
            Role authorRole = m.getAuthor() == null ? null : m.getAuthor().getRole();
            if (Permissions.canDeleteMessage(me.getRole(), me.getId(), m.getAuthorId(), authorRole, channelCreatorId)) {
                ids.add(m.getId());
            }
        }
        return ids;
    }

    private static String backTo(String channelName) {
        return "redirect:/app?channel=" + UriUtils.encode(channelName, StandardCharsets.UTF_8);
    }

    private static Channel pickChannel(List<Channel> channels, String name) {
        if (name == null) {
            return null;
        }
        return channels.stream().filter(c -> c.getName().equals(name)).findFirst().orElse(null);
    }
}
