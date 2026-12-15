package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.AuditLog;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.repository.AuditLogRepository;
import com.error404.bondhunet.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Everything only an admin may do to user accounts.
 * Each method checks the rules itself (not just the page), and every change is written to audit_log.
 */
@Service
public class AdminService {

    public record UserCounts(long admins, long pending, long blocked) {
    }

    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;

    public AdminService(UserRepository userRepository, AuditLogRepository auditLogRepository) {
        this.userRepository = userRepository;
        this.auditLogRepository = auditLogRepository;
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

    @Transactional
    public String approve(User admin, Long userId) {
        User user = find(userId);
        Role requested = user.getRequestedRole();
        if (requested == null) {
            throw new AdminException(user.getFullName() + " has no request waiting.");
        }
        user.setRole(requested);
        user.setRequestedRole(null);
        log(admin, "APPROVE_ROLE", user.getFullName() + " is now " + requested.getLabel());
        return user.getFullName() + " is now a " + requested.getLabel() + ".";
    }

    @Transactional
    public String reject(User admin, Long userId) {
        User user = find(userId);
        Role requested = user.getRequestedRole();
        if (requested == null) {
            throw new AdminException(user.getFullName() + " has no request waiting.");
        }
        user.setRequestedRole(null);
        log(admin, "REJECT_ROLE", user.getFullName() + " asked for " + requested.getLabel());
        return "Request rejected. " + user.getFullName() + " stays a " + user.getRole().getLabel() + ".";
    }

    @Transactional
    public String changeRole(User admin, Long userId, Role newRole) {
        if (newRole == null) {
            throw new AdminException("Choose a role.");
        }
        User user = find(userId);
        if (user.getId().equals(admin.getId())) {
            throw new AdminException("You can't change your own role.");
        }
        if (user.getRole() == Role.ADMIN && newRole != Role.ADMIN
                && userRepository.countByRole(Role.ADMIN) <= 1) {
            throw new AdminException("BondhuNet needs at least one admin.");
        }
        Role old = user.getRole();
        user.setRole(newRole);
        user.setRequestedRole(null);
        log(admin, "CHANGE_ROLE", user.getFullName() + ": " + old.getLabel() + " -> " + newRole.getLabel());
        return user.getFullName() + " is now a " + newRole.getLabel() + ".";
    }

    @Transactional
    public String setBlocked(User admin, Long userId, boolean blocked) {
        User user = find(userId);
        if (user.getId().equals(admin.getId())) {
            throw new AdminException("You can't block yourself.");
        }
        if (blocked && user.getRole() == Role.ADMIN) {
            throw new AdminException("Admins can't be blocked. Change their role first.");
        }
        user.setBlocked(blocked);
        log(admin, blocked ? "BLOCK_USER" : "UNBLOCK_USER", user.getFullName() + " (" + user.getEmail() + ")");
        return user.getFullName() + (blocked ? " is blocked and can't log in." : " can log in again.");
    }

    /** Writes one line to audit_log. Other services call this for admin actions on channels and messages. */
    @Transactional
    public void log(User admin, String action, String details) {
        auditLogRepository.save(new AuditLog(admin, action, details));
    }

    private User find(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new AdminException("That user doesn't exist any more."));
    }
}
