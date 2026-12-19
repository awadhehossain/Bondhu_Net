package com.error404.bondhunet.service;

import com.error404.bondhunet.concurrency.LamportClock;
import com.error404.bondhunet.entity.AuditLog;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.Message;
import com.error404.bondhunet.entity.MessageType;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.repository.AuditLogRepository;
import com.error404.bondhunet.repository.ChannelRepository;
import com.error404.bondhunet.repository.MessageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class MessageService {

    private final MessageRepository messageRepository;
    private final ChannelRepository channelRepository;
    private final AuditLogRepository auditLogRepository;
    private final LamportClock lamportClock;
    private final NodeIdentity nodeIdentity;

    public MessageService(MessageRepository messageRepository, ChannelRepository channelRepository,
                          AuditLogRepository auditLogRepository, LamportClock lamportClock,
                          NodeIdentity nodeIdentity) {
        this.messageRepository = messageRepository;
        this.channelRepository = channelRepository;
        this.auditLogRepository = auditLogRepository;
        this.lamportClock = lamportClock;
        this.nodeIdentity = nodeIdentity;
    }

    @Transactional(readOnly = true)
    public List<Message> feed(Long channelId) {
        return messageRepository.findFeed(channelId);
    }

    @Transactional(readOnly = true)
    public List<Message> feedAfter(Long channelId, Long afterId) {
        return messageRepository.findFeedAfter(channelId, afterId == null ? 0L : afterId);
    }

    /** Saves a chat message written on this laptop. It gets a global UUID and the next Lamport time. */
    @Transactional
    public Message post(User author, Long channelId, String content) {
        return save(author, channelRepository.getReferenceById(channelId), MessageType.CHAT, content);
    }

    /**
     * Saves an official notice. Teacher and Admin may post in any channel they can open,
     * a CR only in channels the CR created (see {@link Permissions#canPostNotice}).
     */
    @Transactional
    public Message postNotice(User author, Channel channel, String content) {
        if (!Permissions.canPostNotice(author.getRole(), author.getId(), channel.getCreatedById())) {
            throw new NotAllowedException(author.getRole() == Role.CR
                    ? "Class representatives can post notices only in channels they created."
                    : "Your role can't post official notices.");
        }
        return save(author, channel, MessageType.NOTICE, content);
    }

    /** Notices from the given channels, newest first. */
    @Transactional(readOnly = true)
    public List<Message> notices(Collection<Long> channelIds) {
        if (channelIds.isEmpty()) {
            return List.of();
        }
        return messageRepository.findByTypeInChannels(MessageType.NOTICE, channelIds);
    }

    /**
     * Removes a message if the user's role allows it, and returns the channel name so the page can go back.
     * Removing someone else's message is moderation, so it is written to audit_log.
     */
    @Transactional
    public String delete(User actor, Long messageId) {
        Message message = messageRepository.findWithChannel(messageId)
                .orElseThrow(() -> new NotAllowedException("That message was already removed."));
        Channel channel = message.getChannel();
        Role authorRole = message.getAuthorRole() != null ? message.getAuthorRole()
                : message.getAuthor() == null ? null : message.getAuthor().getRole();
        if (!Permissions.canDeleteMessage(actor.getRole(), actor.getId(), message.getAuthorId(), authorRole,
                channel.getCreatedById())) {
            throw new NotAllowedException(authorRole == Role.ADMIN
                    ? "Only an admin can remove an admin's message."
                    : "You can only remove your own messages here.");
        }
        if (!Objects.equals(actor.getId(), message.getAuthorId())) {
            auditLogRepository.save(new AuditLog(actor, "DELETE_MESSAGE",
                    "#" + channel.getName() + ": message by " + message.getAuthorName()));
        }
        // A tombstone, not a real delete: sync carries the removal to the other laptops
        message.markDeleted(actor.getFullName(), nodeIdentity.getNodeId(), lamportClock.tick());
        messageRepository.save(message);
        return channel.getName();
    }

    @Transactional(readOnly = true)
    public long count() {
        return messageRepository.count();
    }

    /**
     * Demo data: a fixed ID and Lamport time, the same on every laptop, so after sync
     * each demo message appears once instead of once per laptop.
     */
    @Transactional
    public Message seed(User author, Channel channel, MessageType type, String content, int number) {
        Message message = build(author, channel, type, content);
        message.setMessageUuid(UUID.nameUUIDFromBytes(("bondhunet-seed-" + number)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString());
        message.setOriginNodeId(com.error404.bondhunet.sync.SyncIds.SEED_ORIGIN);
        message.setLamportClock(number);
        lamportClock.observe(number);
        return messageRepository.save(message);
    }

    /** Messages of a channel removed recently (for the live feed). */
    @Transactional(readOnly = true)
    public List<Long> removedSince(Long channelId, java.time.LocalDateTime since) {
        return messageRepository.removedSince(channelId, since);
    }

    private Message save(User author, Channel channel, MessageType type, String content) {
        Message message = build(author, channel, type, content);
        message.setMessageUuid(UUID.randomUUID().toString());
        message.setOriginNodeId(nodeIdentity.getNodeId());
        message.setLamportClock(lamportClock.tick());
        return messageRepository.save(message);
    }

    private static Message build(User author, Channel channel, MessageType type, String content) {
        Message message = new Message();
        message.setChannel(channel);
        message.setAuthor(author);
        message.setAuthorName(author.getFullName());
        message.setAuthorBatch(author.getBatch());
        message.setAuthorUuid(author.getUserUuid());
        message.setAuthorRole(author.getRole());
        message.setType(type);
        message.setContent(content.trim());
        message.setVerified(false);
        return message;
    }
}
