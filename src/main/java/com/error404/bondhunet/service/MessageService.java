package com.error404.bondhunet.service;

import com.error404.bondhunet.concurrency.LamportClock;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.Message;
import com.error404.bondhunet.entity.MessageType;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.repository.ChannelRepository;
import com.error404.bondhunet.repository.MessageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class MessageService {

    private final MessageRepository messageRepository;
    private final ChannelRepository channelRepository;
    private final LamportClock lamportClock;
    private final NodeIdentity nodeIdentity;

    public MessageService(MessageRepository messageRepository, ChannelRepository channelRepository,
                          LamportClock lamportClock, NodeIdentity nodeIdentity) {
        this.messageRepository = messageRepository;
        this.channelRepository = channelRepository;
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

    /** Saves a message written on this laptop. It gets a global UUID and the next Lamport time. */
    @Transactional
    public Message post(User author, Long channelId, String content) {
        Channel channel = channelRepository.getReferenceById(channelId);
        Message message = new Message();
        message.setMessageUuid(UUID.randomUUID().toString());
        message.setChannel(channel);
        message.setAuthor(author);
        message.setAuthorName(author.getFullName());
        message.setOriginNodeId(nodeIdentity.getNodeId());
        message.setType(MessageType.CHAT);
        message.setContent(content.trim());
        message.setLamportClock(lamportClock.tick());
        message.setVerified(false);
        return messageRepository.save(message);
    }

    @Transactional(readOnly = true)
    public long count() {
        return messageRepository.count();
    }
}
