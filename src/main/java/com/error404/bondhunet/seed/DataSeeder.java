package com.error404.bondhunet.seed;

import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.MessageType;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.ChannelService;
import com.error404.bondhunet.service.MessageService;
import com.error404.bondhunet.service.UserService;
import com.error404.bondhunet.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Makes sure an admin account exists, then fills an empty database with demo channels and two demo accounts.
 * Demo data is added only when the channels table is empty, so it never overwrites real data.
 * Passwords go through UserService, so they are stored as BCrypt hashes.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    public static final String DEMO_JOIN_CODE = "404404";

    /* "010" is not a real operator prefix in Bangladesh, so a demo code is never texted to a real person. */
    private static final String DEMO_PHONE_TEACHER = "+8801000000001";
    private static final String DEMO_PHONE_CR = "+8801000000002";
    private static final String DEMO_PHONE_ADMIN = "+8801000000003";

    private final ChannelService channelService;
    private final UserService userService;
    private final UserRepository userRepository;
    private final MessageService messageService;
    private final SchemaUpgrade schemaUpgrade;
    private final com.error404.bondhunet.service.LoginCodeService loginCodes;
    private final String adminEmail;
    private final String adminPassword;

    public DataSeeder(ChannelService channelService, UserService userService,
                      UserRepository userRepository, MessageService messageService,
                      SchemaUpgrade schemaUpgrade, com.error404.bondhunet.service.LoginCodeService loginCodes,
                      @Value("${bondhunet.admin.email:admin@uiu.ac.bd}") String adminEmail,
                      @Value("${bondhunet.admin.password:admin12345}") String adminPassword) {
        this.channelService = channelService;
        this.loginCodes = loginCodes;
        this.userService = userService;
        this.userRepository = userRepository;
        this.messageService = messageService;
        this.schemaUpgrade = schemaUpgrade;
        this.adminEmail = UserService.normalizeEmail(adminEmail);
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(String... args) {
        schemaUpgrade.run(List.of(adminEmail, "teacher.demo@uiu.ac.bd", "cr.demo@uiu.ac.bd"));
        ensureAdmin();
        loginCodes.seedDefaults();
        if (channelService.count() > 0) {
            return;
        }

        User teacher = userRepository.findByStudentId("T1001").orElseGet(() ->
                userService.create("T1001", "teacher.demo@uiu.ac.bd", DEMO_PHONE_TEACHER, "Demo Teacher",
                        "CSE", Role.TEACHER, "teacher123"));
        User cr = userRepository.findByStudentId("011221001").orElseGet(() ->
                userService.create("011221001", "cr.demo@uiu.ac.bd", DEMO_PHONE_CR, "Demo CR",
                        "CSE", Role.CR, "cr123456"));

        // Seeded with fixed versions and IDs, identical on every laptop, so sync doesn't duplicate them
        Channel general = channelService.seed("general",
                "Everyone on this campus mesh", false, null, teacher);
        Channel notices = channelService.seed("cse-notice",
                "Class updates for CSE", false, null, teacher);
        Channel batch = channelService.seed("batch-chat",
                "Private chat for batch 221", true, DEMO_JOIN_CODE, cr);

        channelService.addMember(cr.getId(), batch.getId());
        channelService.addMember(teacher.getId(), batch.getId());

        messageService.seed(teacher, general, MessageType.CHAT,
                "Welcome to BondhuNet! Messages are saved in each laptop's MySQL and shared by sync.", 2);
        messageService.seed(teacher, notices, MessageType.NOTICE,
                "Class test 1 is on Sunday at 10:00 in room 402. Topics: threads and socket programming.", 3);
        messageService.seed(cr, notices, MessageType.CHAT,
                "Noted, sir. I'll share it with the batch.", 4);
        messageService.seed(cr, batch, MessageType.CHAT,
                "Welcome to the private batch chat. You got in with the join code.", 5);

        log.info("Demo data created. Logins: teacher.demo@uiu.ac.bd / teacher123 (teacher), "
                + "cr.demo@uiu.ac.bd / cr123456 (CR). Their login codes appear in this console "
                + "while SMS is in dev mode. Private channel join code: {}", DEMO_JOIN_CODE);
    }

    /** BondhuNet always needs one admin. Nobody can sign up as admin, so the first one is made here. */
    private void ensureAdmin() {
        if (userRepository.countByRole(Role.ADMIN) > 0) {
            return;
        }
        User admin = userRepository.findByEmail(adminEmail).orElse(null);
        if (admin != null) {
            admin.setRole(Role.ADMIN);
            admin.setRequestedRole(null);
            admin.setBlocked(false);
            userRepository.save(admin);
        } else {
            userService.create("A0001", adminEmail, DEMO_PHONE_ADMIN, "BondhuNet Admin",
                    "Admin", Role.ADMIN, adminPassword);
        }
        log.info("Admin account ready: {} (password from bondhunet.admin.password). "
                + "Its login code appears in this console while SMS is in dev mode.", adminEmail);
    }
}
