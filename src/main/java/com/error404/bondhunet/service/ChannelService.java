package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.ChannelMember;
import com.error404.bondhunet.repository.ChannelMemberRepository;
import com.error404.bondhunet.repository.ChannelRepository;
import com.error404.bondhunet.repository.MessageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ChannelService {

    public enum JoinResult { JOINED, ALREADY_MEMBER, INVALID }

    public record JoinOutcome(JoinResult result, Channel channel) {
    }

    private final ChannelRepository channelRepository;
    private final ChannelMemberRepository memberRepository;
    private final MessageRepository messageRepository;

    public ChannelService(ChannelRepository channelRepository,
                          ChannelMemberRepository memberRepository,
                          MessageRepository messageRepository) {
        this.channelRepository = channelRepository;
        this.memberRepository = memberRepository;
        this.messageRepository = messageRepository;
    }

    @Transactional(readOnly = true)
    public List<Channel> visibleTo(Long userId) {
        return channelRepository.findVisibleTo(userId);
    }

    @Transactional(readOnly = true)
    public Optional<Channel> findByName(String name) {
        return channelRepository.findByName(name);
    }

    @Transactional(readOnly = true)
    public Optional<Channel> findById(Long id) {
        return channelRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public boolean canAccess(Long userId, Channel channel) {
        return !channel.isPrivateChannel() || memberRepository.existsByUserIdAndChannelId(userId, channel.getId());
    }

    /** Message count per channel id, for the badges in the channel list. */
    @Transactional(readOnly = true)
    public Map<Long, Long> messageCounts(List<Channel> channels) {
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (Channel channel : channels) {
            counts.put(channel.getId(), messageRepository.countByChannelId(channel.getId()));
        }
        return counts;
    }

    /** Joins a private channel when the 6-digit code matches one in MySQL. */
    @Transactional
    public JoinOutcome joinWithCode(Long userId, String code) {
        if (code == null || !code.matches("\\d{6}")) {
            return new JoinOutcome(JoinResult.INVALID, null);
        }
        Optional<Channel> found = channelRepository.findByJoinCodeAndPrivateChannelTrue(code);
        if (found.isEmpty()) {
            return new JoinOutcome(JoinResult.INVALID, null);
        }
        Channel channel = found.get();
        if (memberRepository.existsByUserIdAndChannelId(userId, channel.getId())) {
            return new JoinOutcome(JoinResult.ALREADY_MEMBER, channel);
        }
        memberRepository.save(new ChannelMember(userId, channel.getId()));
        return new JoinOutcome(JoinResult.JOINED, channel);
    }

    @Transactional
    public Channel create(String name, String description, boolean isPrivate, String joinCode,
                          com.error404.bondhunet.entity.User createdBy) {
        Channel channel = new Channel();
        channel.setName(name);
        channel.setDescription(description);
        channel.setPrivateChannel(isPrivate);
        channel.setJoinCode(isPrivate ? joinCode : null);
        channel.setCreatedBy(createdBy);
        return channelRepository.save(channel);
    }

    @Transactional
    public void addMember(Long userId, Long channelId) {
        if (!memberRepository.existsByUserIdAndChannelId(userId, channelId)) {
            memberRepository.save(new ChannelMember(userId, channelId));
        }
    }

    @Transactional(readOnly = true)
    public long count() {
        return channelRepository.count();
    }
}
