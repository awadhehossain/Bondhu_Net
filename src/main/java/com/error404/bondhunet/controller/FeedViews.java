package com.error404.bondhunet.controller;

import com.error404.bondhunet.dto.ApiDtos.MessageView;
import com.error404.bondhunet.entity.Message;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.service.Permissions;
import com.error404.bondhunet.service.PeerService;
import com.error404.bondhunet.sync.SyncIds;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Per-message details for the feed, the same for the page and for the live feed (app.js):
 * may this user remove it, and which laptop it came from (for messages that arrived by sync).
 */
@Component
public class FeedViews {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH);

    public record Extras(Set<Long> deletable, Map<Long, String> via) {
    }

    private final PeerService peerService;
    private final NodeIdentity self;

    public FeedViews(PeerService peerService, NodeIdentity self) {
        this.peerService = peerService;
        this.self = self;
    }

    public Extras extras(User me, List<Message> messages, Long channelCreatorId) {
        Set<Long> deletable = new HashSet<>();
        Map<Long, String> via = new HashMap<>();
        Map<String, String> laptopNames = null;
        for (Message m : messages) {
            Role authorRole = m.getAuthorRole() != null ? m.getAuthorRole()
                    : m.getAuthor() == null ? null : m.getAuthor().getRole();
            if (Permissions.canDeleteMessage(me.getRole(), me.getId(), m.getAuthorId(), authorRole, channelCreatorId)) {
                deletable.add(m.getId());
            }
            String origin = m.getOriginNodeId();
            if (origin != null && !origin.equals(self.getNodeId()) && !origin.equals(SyncIds.SEED_ORIGIN)) {
                if (laptopNames == null) {
                    laptopNames = peerService.namesById();
                }
                via.put(m.getId(), laptopNames.getOrDefault(origin, "another laptop"));
            }
        }
        return new Extras(deletable, via);
    }

    public MessageView view(Message m, User me, Extras extras) {
        return new MessageView(m.getId(), m.getAuthorName(), m.getAuthorId(), m.getAuthorBatch(),
                m.getAuthorRole() == null ? null : m.getAuthorRole().getLabel(), m.getContent(), m.getType().name(),
                m.getLamportClock(), m.getCreatedAt() == null ? "" : TIME.format(m.getCreatedAt()),
                m.getCreatedAt() == null ? "" : m.getCreatedAt().toString(),
                me.getId().equals(m.getAuthorId()), extras.deletable().contains(m.getId()), extras.via().get(m.getId()));
    }
}
