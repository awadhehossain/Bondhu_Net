package com.error404.bondhunet.service;

import com.error404.bondhunet.dto.RegisterForm;
import com.error404.bondhunet.entity.Theme;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.repository.UserRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public Optional<User> findById(Long id) {
        return userRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public boolean studentIdTaken(String studentId) {
        return userRepository.existsByStudentId(studentId.trim());
    }

    /** Saves a new user. The password is stored only as a BCrypt hash. */
    @Transactional
    public User register(RegisterForm form, Theme theme) {
        User user = new User();
        user.setStudentId(form.getStudentId().trim());
        user.setFullName(form.getFullName().trim());
        user.setDepartment(form.getDepartment());
        user.setBatch(form.getBatch().trim());
        user.setRole(form.getRole());
        user.setPasswordHash(passwordEncoder.encode(form.getPassword()));
        user.setTheme(theme);
        return userRepository.save(user);
    }

    /** Creates a user directly (used by the demo data seeder). */
    @Transactional
    public User create(String studentId, String fullName, String department, String batch,
                       com.error404.bondhunet.entity.Role role, String rawPassword) {
        User user = new User();
        user.setStudentId(studentId);
        user.setFullName(fullName);
        user.setDepartment(department);
        user.setBatch(batch);
        user.setRole(role);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        return userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public Optional<User> authenticate(String studentId, String rawPassword) {
        if (studentId == null || rawPassword == null) {
            return Optional.empty();
        }
        return userRepository.findByStudentId(studentId.trim())
                .filter(user -> passwordEncoder.matches(rawPassword, user.getPasswordHash()));
    }

    @Transactional
    public void updateTheme(Long userId, Theme theme) {
        userRepository.findById(userId).ifPresent(user -> user.setTheme(theme));
    }
}
