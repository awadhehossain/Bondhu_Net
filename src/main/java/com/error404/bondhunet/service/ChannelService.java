package com.error404.bondhunet.service;

import com.error404.bondhunet.concurrency.LamportClock;
import com.error404.bondhunet.dto.ChannelForm;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.ChannelMember;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.network.NodeIdentity;
import com.error404.bondhunet.repository.ChannelMemberRepository;
import com.error404.bondhunet.repository.ChannelRepository;
import com.error404.bondhunet.repository.MessageRepository;
import com.error404.bondhunet.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ChannelService {

    public enum JoinResult { JOINED, ALREADY_MEMBER, INVALID }

    public record JoinOutcome(JoinResult result, Channel channel) {
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ChannelRepository channelRepository;
    private final ChannelMemberRepository memberRepository;
    private final MessageRepository messageRepository;
    private final UserRepository userRepository;
    private final LamportClock lamportClock;
    private final NodeIdentity nodeIdentity;

    public ChannelService(ChannelRepository channelRepository,
                          ChannelMemberRepository memberRepository,
                          MessageRepository messageRepository,
                          UserRepository userRepository,
                          LamportClock lamportClock,
                          NodeIdentity nodeIdentity) {
        this.channelRepository = channelRepository;
        this.memberRepository = memberRepository;
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
        this.lamportClock = lamportClock;
        this.nodeIdentity = nodeIdentity;
    }

    /** Every change to a channel made on this laptop gets a new Lamport time, so it can travel by sync. */
    public long stamp(Channel channel) {
        long lamport = lamportClock.tick();
        channel.stamp(nodeIdentity.getNodeId(), lamport);
        return lamport;
    }

    /**
     * Channels shown in this user's list: public ones plus the private ones they joined.
     * An admin sees every channel, public and private, without a join code.
     */
    @Transactional(readOnly = true)
    public List<Channel> visibleTo(Long userId) {
        if (isAdmin(userId)) {
            return channelRepository.findAllByOrderByPrivateChannelAscNameAsc();
        }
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

    /** May this user read and post here? Public: everyone. Private: members, and every admin. */
    @Transactional(readOnly = true)
    public boolean canAccess(Long userId, Channel channel) {
        return !channel.isPrivateChannel()
                || memberRepository.existsByUserIdAndChannelId(userId, channel.getId())
                || isAdmin(userId);
    }

    /** True when this user may open the private channel only because they are an admin. */
    @Transactional(readOnly = true)
    public boolean isAdminView(Long userId, Channel channel) {
        return channel.isPrivateChannel()
                && !memberRepository.existsByUserIdAndChannelId(userId, channel.getId())
                && isAdmin(userId);
    }

    private boolean isAdmin(Long userId) {
        return userId != null && userRepository.findById(userId).map(User::isAdmin).orElse(false);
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

    /** Member count per channel id (private channels; public ones are open to everyone). */
    @Transactional(readOnly = true)
    public Map<Long, Long> memberCounts(List<Channel> channels) {
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (Channel channel : channels) {
            counts.put(channel.getId(), memberRepository.countByChannelId(channel.getId()));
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

    /**
     * A Teacher, CR or Admin creates a channel from the "New channel" form.
     * CRs can only make private channels, so the box is ignored for them.
     * A private channel gets a fresh 6-digit join code, and its creator joins it.
     */
    @Transactional
    public Channel createFor(User creator, ChannelForm form) {
        if (!Permissions.canCreateChannel(creator.getRole())) {
            throw new NotAllowedException("Your role can't create channels.");
        }
        if (channelRepository.findByName(form.getName()).isPresent()) {
            throw new NotAllowedException("A channel called " + form.getName() + " already exists.");
        }
        boolean isPrivate = form.isPrivateChannel() || !Permissions.canCreatePublicChannel(creator.getRole());
        String description = form.getDescription() == null ? "" : form.getDescription().trim();

        Channel channel = create(form.getName(), description, isPrivate, isPrivate ? newJoinCode() : null, creator);
        if (isPrivate) {
            addMember(creator.getId(), channel.getId());
        }
        return channel;
    }

    /**
     * Creates a channel. If a deleted channel had this name, its row is brought back (its old
     * messages stay removed), because names are the same on every laptop.
     */
    @Transactional
    public Channel create(String name, String description, boolean isPrivate, String joinCode, User createdBy) {
        Channel channel = channelRepository.findAnyByName(name).orElseGet(Channel::new);
        channel.setName(name);
        channel.setDescription(description);
        channel.setPrivateChannel(isPrivate);
        channel.setJoinCode(isPrivate ? joinCode : null);
        channel.setCreatedBy(createdBy);
        channel.setDeleted(false);
        stamp(channel);
        return channelRepository.save(channel);
    }

    /** Demo channels: the same version on every laptop, so sync sees nothing to change. */
    @Transactional
    public Channel seed(String name, String description, boolean isPrivate, String joinCode, User createdBy) {
        Channel channel = new Channel();
        channel.setName(name);
        channel.setDescription(description);
        channel.setPrivateChannel(isPrivate);
        channel.setJoinCode(isPrivate ? joinCode : null);
        channel.setCreatedBy(createdBy);
        channel.stamp(com.error404.bondhunet.sync.SyncIds.SEED_ORIGIN, 1);
        lamportClock.observe(1);
        return channelRepository.save(channel);
    }

    @Transactional
    public void addMember(Long userId, Long channelId) {
        if (!memberRepository.existsByUserIdAndChannelId(userId, channelId)) {
            memberRepository.save(new ChannelMember(userId, channelId));
        }
    }

    /** People in a private channel, sorted by name. */
    @Transactional(readOnly = true)
    public List<User> members(Channel channel) {
        return userRepository.findMembersOfChannel(channel.getId());
    }

    /** A random 6-digit code that no other channel uses. */
    @Transactional(readOnly = true)
    public String newJoinCode() {
        String code;
        do {
            code = String.format("%06d", RANDOM.nextInt(1_000_000));
        } while (channelRepository.existsByJoinCode(code));
        return code;
    }

    @Transactional(readOnly = true)
    public long count() {
        return channelRepository.count();
    }
}
