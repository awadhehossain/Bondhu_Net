package com.error404.bondhunet.service;

import com.error404.bondhunet.dto.ProfileForm;
import com.error404.bondhunet.entity.AuditLog;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.repository.AuditLogRepository;
import com.error404.bondhunet.repository.ChannelRepository;
import com.error404.bondhunet.repository.MessageRepository;
import com.error404.bondhunet.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Profiles: the People list, viewing a profile and editing it. */
@Service
public class ProfileService {

    public record Activity(long messages, long channelsCreated) {
    }

    private final UserRepository userRepository;
    private final MessageRepository messageRepository;
    private final ChannelRepository channelRepository;
    private final AuditLogRepository auditLogRepository;
    private final UserService userService;
    private final SmsService smsService;

    public ProfileService(UserRepository userRepository, MessageRepository messageRepository,
                          ChannelRepository channelRepository, AuditLogRepository auditLogRepository,
                          UserService userService, SmsService smsService) {
        this.userRepository = userRepository;
        this.messageRepository = messageRepository;
        this.channelRepository = channelRepository;
        this.auditLogRepository = auditLogRepository;
        this.userService = userService;
        this.smsService = smsService;
    }

    /** Approved, unblocked people, filtered by a search and an optional role. */
    @Transactional(readOnly = true)
    public List<User> people(String query, Role role) {
        return userRepository.people(query == null ? "" : query.trim(), role);
    }

    /**
     * A profile the viewer may open. Everyone sees approved, unblocked accounts;
     * requests waiting for approval and blocked accounts are visible to admins only.
     */
    @Transactional(readOnly = true)
    public Optional<User> visibleProfile(User viewer, Long profileId) {
        return userRepository.findById(profileId)
                .filter(u -> viewer.isAdmin() || u.getId().equals(viewer.getId())
                        || (!u.isPendingApproval() && !u.isBlocked()));
    }

    @Transactional(readOnly = true)
    public Activity activity(Long userId) {
        return new Activity(messageRepository.countByAuthorId(userId), channelRepository.countByCreatedById(userId));
    }

    /** Saves name, department, batch and bio. Admin edits of someone else are written to audit_log. */
    @Transactional
    public User update(User actor, Long profileId, ProfileForm form) {
        if (!Permissions.canEditProfile(actor.getRole(), actor.getId(), profileId)) {
            throw new NotAllowedException("You can only edit your own profile.");
        }
        User user = userRepository.findById(profileId)
                .orElseThrow(() -> new NotAllowedException("That profile doesn't exist any more."));
        if (!Departments.isAllowed(form.getDepartment(), user.getDepartment())) {
            throw new NotAllowedException("Please choose a department from the list.");
        }
        user.setFullName(form.getFullName().trim());
        user.setDepartment(form.getDepartment());
        user.setBatch(form.getBatch().trim());
        String bio = form.getBio() == null ? "" : form.getBio().trim();
        user.setBio(bio.isEmpty() ? null : bio);
        if (!actor.getId().equals(profileId)) {
            auditLogRepository.save(new AuditLog(actor, "EDIT_PROFILE", user.getFullName() + " (" + user.getEmail() + ")"));
        }
        return user;
    }

    /** Change password while logged in. The phone gets an SMS, so a stranger's change doesn't go unnoticed. */
    @Transactional
    public void changePassword(User me, String currentPassword, String newPassword) {
        if (!userService.passwordMatches(me, currentPassword)) {
            throw new NotAllowedException("Your current password isn't right.");
        }
        userService.changePassword(me.getId(), newPassword);
        notifyPasswordChanged(me);
    }

    /** Forgot password, last step. */
    @Transactional
    public void resetPassword(Long userId, String newPassword) {
        User user = userService.changePassword(userId, newPassword);
        notifyPasswordChanged(user);
    }

    private void notifyPasswordChanged(User user) {
        smsService.sendText(user.getPhone(), "BondhuNet: your password was just changed. "
                + "If this wasn't you, tell the admin right away.");
    }
}
