package com.error404.bondhunet.service;

import com.error404.bondhunet.dto.ProfileForm;
import com.error404.bondhunet.entity.AuditLog;
import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.repository.AuditLogRepository;
import com.error404.bondhunet.repository.ChannelRepository;
import com.error404.bondhunet.repository.MessageRepository;
import com.error404.bondhunet.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Profiles: the People list, viewing a profile and editing it. */
@Service
public class ProfileService {

    public record Activity(long messages, long channelsCreated) {
    }

    /** One channel a Teacher created, with its people (members if private, people who wrote if public). */
    public record ChannelPeople(Channel channel, List<User> people) {
        public int count() {
            return people.size();
        }
    }

    /** One person in the Teacher's channels, and which of those channels they are in. */
    public record PersonRow(User user, List<String> channels) {
    }

    public record TeacherPeople(List<ChannelPeople> channels, List<PersonRow> people) {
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

    /**
     * The Teacher's view of People: only channels they created, how many people are in each,
     * and a searchable list of those people (name, ID or department) with an optional channel filter.
     */
    @Transactional(readOnly = true)
    public TeacherPeople channelPeople(User teacher, String query, Long channelFilter) {
        List<ChannelPeople> channels = new ArrayList<>();
        for (Channel channel : channelRepository.findByCreatedByIdOrderByNameAsc(teacher.getId())) {
            List<User> people = new ArrayList<>(channel.isPrivateChannel()
                    ? userRepository.findMembersOfChannel(channel.getId())
                    : messageRepository.findPostersInChannel(channel.getId()));
            people.removeIf(u -> u.getId().equals(teacher.getId()));
            channels.add(new ChannelPeople(channel, people));
        }

        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Map<Long, PersonRow> rows = new LinkedHashMap<>();
        for (ChannelPeople cp : channels) {
            if (channelFilter != null && !channelFilter.equals(cp.channel().getId())) {
                continue;
            }
            for (User u : cp.people()) {
                if (!q.isEmpty() && !matches(u, q)) {
                    continue;
                }
                rows.computeIfAbsent(u.getId(), id -> new PersonRow(u, new ArrayList<>()))
                        .channels().add(cp.channel().getName());
            }
        }
        List<PersonRow> people = new ArrayList<>(rows.values());
        people.sort(Comparator.comparing(r -> r.user().getFullName(), String.CASE_INSENSITIVE_ORDER));
        return new TeacherPeople(channels, people);
    }

    private static boolean matches(User u, String q) {
        return contains(u.getFullName(), q) || contains(u.getStudentId(), q) || contains(u.getDepartment(), q);
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(q);
    }

    @Transactional(readOnly = true)
    public Activity activity(Long userId) {
        return new Activity(messageRepository.countByAuthorId(userId), channelRepository.countByCreatedById(userId));
    }

    /** Saves name, department and bio. Admin edits of someone else are written to audit_log. */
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
