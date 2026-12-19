package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.AuditLog;
import com.error404.bondhunet.entity.BlockReason;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.repository.AuditLogRepository;
import com.error404.bondhunet.repository.ChannelMemberRepository;
import com.error404.bondhunet.repository.ChannelRepository;
import com.error404.bondhunet.repository.MessageRepository;
import com.error404.bondhunet.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Everything only an admin may do: user accounts and every channel.
 * Each method checks the rules itself (not just the page), and every change is written to audit_log.
 */
@Service
public class AdminService {

    public record UserCounts(long admins, long pending, long blocked) {
    }

    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final ChannelRepository channelRepository;
    private final ChannelMemberRepository memberRepository;
    private final MessageRepository messageRepository;
    private final ChannelService channelService;
    private final SmsService smsService;
    private final UserService userService;
    private final com.error404.bondhunet.repository.UserTombstoneRepository tombstones;
    private final ResumeTokenService resumeTokens;

    public AdminService(UserRepository userRepository, AuditLogRepository auditLogRepository,
                        ChannelRepository channelRepository, ChannelMemberRepository memberRepository,
                        MessageRepository messageRepository, ChannelService channelService,
                        SmsService smsService, UserService userService,
                        com.error404.bondhunet.repository.UserTombstoneRepository tombstones,
                        ResumeTokenService resumeTokens) {
        this.userService = userService;
        this.tombstones = tombstones;
        this.resumeTokens = resumeTokens;
        this.userRepository = userRepository;
        this.auditLogRepository = auditLogRepository;
        this.channelRepository = channelRepository;
        this.memberRepository = memberRepository;
        this.messageRepository = messageRepository;
        this.channelService = channelService;
        this.smsService = smsService;
    }

    @Transactional(readOnly = true)
    public UserCounts counts() {
        return new UserCounts(
                userRepository.countByRole(Role.ADMIN),
                userRepository.countByRequestedRoleIsNotNull(),
                userRepository.countByBlockedTrue());
    }

    @Transactional(readOnly = true)
    public List<User> pendingApprovals() {
        return userRepository.findByRequestedRoleIsNotNullOrderByCreatedAtAsc();
    }

    @Transactional(readOnly = true)
    public List<AuditLog> recentActions() {
        return auditLogRepository.findTop10ByOrderByIdDesc();
    }

    /** The Teacher / CR request is accepted: the account gets its role and can log in. */
    @Transactional
    public String approve(User admin, Long userId) {
        User user = find(userId);
        Role requested = user.getRequestedRole();
        if (requested == null) {
            throw new NotAllowedException(user.getFullName() + " has no request waiting.");
        }
        user.setRole(requested);
        user.setRequestedRole(null);
        log(admin, "APPROVE_ROLE", user.getFullName() + " is now " + requested.getLabel());
        smsService.sendText(user.getPhone(), "BondhuNet: your " + requested.getLabel()
                + " account is approved. You can log in now.");
        return user.getFullName() + " is now a " + requested.getLabel() + " and can log in.";
    }

    /**
     * The request is turned down: the account is removed, so its email, phone and ID are free
     * and the person can sign up again with the right role.
     */
    @Transactional
    public String reject(User admin, Long userId) {
        User user = find(userId);
        Role requested = user.getRequestedRole();
        if (requested == null) {
            throw new NotAllowedException(user.getFullName() + " has no request waiting.");
        }
        messageRepository.detachAuthor(user.getId());
        memberRepository.deleteAllOfUser(user.getId());
        channelRepository.detachCreator(user.getId());
        resumeTokens.revokeAll(user.getUserUuid());
        if (user.getUserUuid() != null) {
            // Account sync: the other laptops delete it too, and it never comes back
            tombstones.save(new com.error404.bondhunet.entity.UserTombstone(user.getUserUuid(),
                    com.error404.bondhunet.sync.SyncStamps.nodeId(), com.error404.bondhunet.sync.SyncStamps.tick()));
        }
        userRepository.delete(user);
        log(admin, "REJECT_ROLE", user.getFullName() + " (" + user.getEmail() + ") asked for "
                + requested.getLabel() + "; account removed");
        return "Request rejected. " + user.getFullName() + "'s account was removed, so they can sign up again.";
    }

    @Transactional
    public String changeRole(User admin, Long userId, Role newRole) {
        if (newRole == null) {
            throw new NotAllowedException("Choose a role.");
        }
        User user = find(userId);
        if (user.getId().equals(admin.getId())) {
            throw new NotAllowedException("You can't change your own role.");
        }
        if (user.isPendingApproval()) {
            throw new NotAllowedException("Approve or reject " + user.getFullName() + "'s request first.");
        }
        if (user.getRole() == Role.ADMIN && newRole != Role.ADMIN
                && userRepository.countByRole(Role.ADMIN) <= 1) {
            throw new NotAllowedException("BondhuNet needs at least one admin.");
        }
        Role old = user.getRole();
        user.setRole(newRole);
        user.setRequestedRole(null);
        log(admin, "CHANGE_ROLE", user.getFullName() + ": " + old.getLabel() + " -> " + newRole.getLabel());
        return user.getFullName() + " is now a " + newRole.getLabel() + ".";
    }

    /** Blocks an account. A reason is required; the user sees it when they try to log in. */
    @Transactional
    public String block(User admin, Long userId, BlockReason reason, String note) {
        User user = find(userId);
        checkCanChangeBlock(admin, user);
        if (user.getRole() == Role.ADMIN) {
            throw new NotAllowedException("Admins can't be blocked. Change their role first.");
        }
        String text;
        try {
            text = BlockReason.describe(reason, note);
        } catch (IllegalArgumentException e) {
            throw new NotAllowedException(e.getMessage());
        }
        user.setBlocked(true);
        resumeTokens.revokeAll(user.getUserUuid()); // no moving to another laptop with an old token
        user.setBlockReason(text);
        log(admin, "BLOCK_USER", user.getFullName() + " (" + user.getEmail() + "). Reason: " + text);
        return user.getFullName() + " is blocked and can't log in. Reason shown to them: " + text;
    }

    @Transactional
    public String unblock(User admin, Long userId) {
        User user = find(userId);
        checkCanChangeBlock(admin, user);
        user.setBlocked(false);
        user.setBlockReason(null);
        log(admin, "UNBLOCK_USER", user.getFullName() + " (" + user.getEmail() + ")");
        return user.getFullName() + " can log in again.";
    }

    /**
     * Forgot password without SMS: the admin gives the user a temporary password (shown once, here),
     * and the user must choose a new one when they log in with it.
     */
    @Transactional
    public String resetPassword(User admin, Long userId) {
        User user = find(userId);
        if (user.getId().equals(admin.getId())) {
            throw new NotAllowedException("Change your own password from your profile.");
        }
        if (user.isPendingApproval()) {
            throw new NotAllowedException("Approve or reject " + user.getFullName() + "'s request first.");
        }
        String temporary = TemporaryPasswords.generate();
        userService.setTemporaryPassword(user.getId(), temporary);
        resumeTokens.revokeAll(user.getUserUuid());
        smsService.sendText(user.getPhone(), "BondhuNet: the admin reset your password. Ask them for the "
                + "temporary one; you'll choose a new password when you log in.");
        log(admin, "RESET_PASSWORD", user.getFullName() + " (" + user.getEmail() + ")");
        return "Temporary password for " + user.getFullName() + ": " + temporary
                + " . Give it to them yourself. When they log in with it, they must choose a new password.";
    }

    private static void checkCanChangeBlock(User admin, User user) {
        if (user.getId().equals(admin.getId())) {
            throw new NotAllowedException("You can't block yourself.");
        }
        if (user.isPendingApproval()) {
            throw new NotAllowedException("Approve or reject " + user.getFullName() + "'s request first.");
        }
    }

    // ---------- Channels ----------

    @Transactional(readOnly = true)
    public List<Channel> channels() {
        return channelRepository.findAllWithCreator();
    }

    /**
     * Deletes a channel with its messages and members. The channel and its messages stay as hidden
     * tombstones with one Lamport time, so the other laptops delete them too.
     */
    @Transactional
    public String deleteChannel(User admin, Long channelId) {
        Channel channel = findChannel(channelId);
        long lamport = channelService.stamp(channel);
        int messages = messageRepository.tombstoneChannel(channelId, lamport, channel.getOriginNodeId(),
                admin.getFullName());
        memberRepository.deleteAllInChannel(channelId);
        channel.setDeleted(true);
        channel.setClearedLamport(lamport);
        channel.setJoinCode(null);
        log(admin, "DELETE_CHANNEL", channel.getName() + " (" + messages + " messages)");
        return "Channel " + channel.getName() + " and its " + messages + " messages were deleted.";
    }

    /**
     * Makes a channel private (new join code; the admin and the creator stay in)
     * or public (the join code is removed and everyone can read it).
     */
    @Transactional
    public String setPrivate(User admin, Long channelId, boolean makePrivate) {
        Channel channel = findChannel(channelId);
        if (channel.isPrivateChannel() == makePrivate) {
            return channel.getName() + " is already " + (makePrivate ? "private." : "public.");
        }
        channel.setPrivateChannel(makePrivate);
        channelService.stamp(channel);
        if (makePrivate) {
            channel.setJoinCode(channelService.newJoinCode());
            channelService.addMember(admin.getId(), channelId);
            if (channel.getCreatedById() != null) {
                channelService.addMember(channel.getCreatedById(), channelId);
            }
        } else {
            channel.setJoinCode(null);
        }
        log(admin, makePrivate ? "MAKE_PRIVATE" : "MAKE_PUBLIC", channel.getName());
        return makePrivate
                ? channel.getName() + " is private now. Join code: " + channel.getJoinCode() + "."
                : channel.getName() + " is public now. Everyone can read it.";
    }

    /** Gives a private channel a new join code, so an old code that leaked stops working. */
    @Transactional
    public String resetJoinCode(User admin, Long channelId) {
        Channel channel = findChannel(channelId);
        if (!channel.isPrivateChannel()) {
            throw new NotAllowedException(channel.getName() + " is public, so it has no join code.");
        }
        channel.setJoinCode(channelService.newJoinCode());
        channelService.stamp(channel);
        log(admin, "RESET_JOIN_CODE", channel.getName());
        return "New join code for " + channel.getName() + ": " + channel.getJoinCode() + ".";
    }

    /** Writes one line to audit_log. Other services call this for admin actions on channels and messages. */
    @Transactional
    public void log(User admin, String action, String details) {
        auditLogRepository.save(new AuditLog(admin, action, details));
    }

    private Channel findChannel(Long channelId) {
        return channelRepository.findById(channelId)
                .orElseThrow(() -> new NotAllowedException("That channel doesn't exist any more."));
    }

    private User find(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new NotAllowedException("That user doesn't exist any more."));
    }
}
