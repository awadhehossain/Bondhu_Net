package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.MessageForm;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.network.DiscoveryService;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.service.ChannelService;
import com.error404.bondhunet.service.MessageService;
import com.error404.bondhunet.service.PeerService;
import com.error404.bondhunet.service.UserService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

/** The dashboard: channel list, message feed and composer, and the Network panel. */
@Controller
public class AppController {

    private final UserService userService;
    private final ChannelService channelService;
    private final MessageService messageService;
    private final PeerService peerService;
    private final NodeIdentity nodeIdentity;
    private final DiscoveryService discoveryService;

    public AppController(UserService userService, ChannelService channelService, MessageService messageService,
                         PeerService peerService, NodeIdentity nodeIdentity, DiscoveryService discoveryService) {
        this.userService = userService;
        this.channelService = channelService;
        this.messageService = messageService;
        this.peerService = peerService;
        this.nodeIdentity = nodeIdentity;
        this.discoveryService = discoveryService;
    }

    @GetMapping("/app")
    public String dashboard(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                            @RequestParam(required = false) String channel,
                            @RequestParam(required = false) String welcome,
                            Model model) {
        Optional<User> user = userService.findById(userId);
        if (user.isEmpty()) {
            return "redirect:/login"; // account was deleted while logged in
        }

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
        model.addAttribute("channels", channels);
        model.addAttribute("counts", channelService.messageCounts(channels));
        model.addAttribute("selected", selected);
        model.addAttribute("messages", selected == null ? List.of() : messageService.feed(selected.getId()));
        model.addAttribute("peers", peerService.all());
        model.addAttribute("node", nodeIdentity);
        model.addAttribute("discoveryRunning", discoveryService.isRunning());
        model.addAttribute("discoveryStatus", discoveryService.getStatus());
        model.addAttribute("beaconIntervalMs", discoveryService.getBeaconIntervalMs());
        model.addAttribute("welcome", welcome != null);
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
        String back = "redirect:/app?channel=" + UriUtils.encode(channel.get().getName(), StandardCharsets.UTF_8);

        if (errors.hasErrors()) {
            redirect.addFlashAttribute("org.springframework.validation.BindingResult.messageForm", errors);
            redirect.addFlashAttribute("messageForm", form);
            return back;
        }
        messageService.post(user.get(), channel.get().getId(), form.getContent());
        return back + "#latest";
    }

    private static Channel pickChannel(List<Channel> channels, String name) {
        if (name == null) {
            return null;
        }
        return channels.stream().filter(c -> c.getName().equals(name)).findFirst().orElse(null);
    }
}
