package com.error404.bondhunet.service;

import com.error404.bondhunet.dto.PendingAuth;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.Theme;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.repository.UserRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Emails are stored trimmed and in lower case, so "Name@UIU.ac.bd" and "name@uiu.ac.bd" match. */
    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional(readOnly = true)
    public Optional<User> findById(Long id) {
        return userRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public boolean studentIdTaken(String studentId) {
        return userRepository.existsByStudentId(studentId.trim());
    }

    @Transactional(readOnly = true)
    public boolean emailTaken(String email) {
        return userRepository.existsByEmail(normalizeEmail(email));
    }

    /** phone must already be normalized (+8801XXXXXXXXX). */
    @Transactional(readOnly = true)
    public boolean phoneTaken(String phone) {
        return phone != null && userRepository.existsByPhone(phone);
    }

    public String hashPassword(String rawPassword) {
        return passwordEncoder.encode(rawPassword);
    }

    /**
     * Step 2 of sign-up: the code was right, so the account is finally saved.
     * A Teacher or CR sign-up starts as a Student with a pending request that an admin approves.
     */
    @Transactional
    public User createVerified(PendingAuth pending) {
        User user = new User();
        user.setStudentId(pending.studentId());
        user.setEmail(pending.email());
        user.setPhone(pending.phone());
        user.setFullName(pending.fullName());
        user.setDepartment(pending.department());
        user.setBatch(StudentIds.batchOf(pending.studentId()));
        Role chosen = pending.role() == null ? Role.STUDENT : pending.role();
        if (chosen.needsApproval()) {
            // A request for the admin. The account can't log in while requested_role is set;
            // role stays STUDENT only as a safe placeholder until the admin approves.
            user.setRole(Role.STUDENT);
            user.setRequestedRole(chosen);
        } else {
            user.setRole(chosen);
            user.setRequestedRole(null);
        }
        user.setPasswordHash(pending.passwordHash());
        user.setTheme(pending.theme() == null ? Theme.DARK : pending.theme());
        return userRepository.save(user);
    }

    /**
     * Demo and admin accounts (used by the data seeder). The batch comes from the ID, like for everyone
     * else; the account ID comes from the email, so it's the same person on every laptop.
     */
    @Transactional
    public User create(String studentId, String email, String phone, String fullName, String department,
                       Role role, String rawPassword) {
        User user = new User();
        user.setStudentId(studentId);
        user.setEmail(normalizeEmail(email));
        user.setPhone(phone);
        user.setFullName(fullName);
        user.setDepartment(department);
        user.setBatch(StudentIds.batchOf(studentId));
        user.setRole(role);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.seedStamp(com.error404.bondhunet.sync.SyncIds.seedUserUuid(user.getEmail()));
        return userRepository.save(user);
    }

    /** Step 1 of login: email and password. A code is still needed before the session starts. */
    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {
        return email == null ? Optional.empty() : userRepository.findByEmail(normalizeEmail(email));
    }

    @Transactional(readOnly = true)
    public Optional<User> authenticate(String email, String rawPassword) {
        if (email == null || rawPassword == null) {
            return Optional.empty();
        }
        return userRepository.findByEmail(normalizeEmail(email))
                .filter(user -> passwordEncoder.matches(rawPassword, user.getPasswordHash()));
    }

    @Transactional(readOnly = true)
    public java.util.List<User> search(String query) {
        return userRepository.search(query == null ? "" : query.trim());
    }

    /** True when the typed password matches the account's BCrypt hash. */
    public boolean passwordMatches(User user, String rawPassword) {
        return rawPassword != null && passwordEncoder.matches(rawPassword, user.getPasswordHash());
    }

    /** Saves a new password (BCrypt hash only). */
    @Transactional
    public User changePassword(Long userId, String rawPassword) {
        User user = userRepository.findById(userId).orElseThrow();
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setMustChangePassword(false);
        return user;
    }

    /** Admin reset: a temporary password that works for one login, then the user must choose their own. */
    @Transactional
    public User setTemporaryPassword(Long userId, String rawPassword) {
        User user = userRepository.findById(userId).orElseThrow();
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setMustChangePassword(true);
        return user;
    }

    /** Saves a new mobile number (after its SMS code was verified, or directly in campus-code mode). */
    @Transactional
    public User changePhone(Long userId, String phone) {
        User user = userRepository.findById(userId).orElseThrow();
        user.setPhone(phone);
        return user;
    }

    @Transactional
    public void updateTheme(Long userId, Theme theme) {
        userRepository.findById(userId).ifPresent(user -> user.setTheme(theme));
    }
}
