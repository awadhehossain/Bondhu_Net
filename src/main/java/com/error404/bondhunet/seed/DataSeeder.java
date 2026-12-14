package com.error404.bondhunet.seed;

import com.error404.bondhunet.entity.Channel;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.ChannelService;
import com.error404.bondhunet.service.MessageService;
import com.error404.bondhunet.service.UserService;
import com.error404.bondhunet.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/**
 * Fills an empty database with demo channels and two demo accounts.
 * Runs only when the channels table is empty, so it never overwrites real data.
 * Passwords go through UserService, so they are stored as BCrypt hashes.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    public static final String DEMO_JOIN_CODE = "404404";

    /* "010" is not a real operator prefix in Bangladesh, so a demo code is never texted to a real person. */
    private static final String DEMO_PHONE_TEACHER = "+8801000000001";
    private static final String DEMO_PHONE_CR = "+8801000000002";

    private final ChannelService channelService;
    private final UserService userService;
    private final UserRepository userRepository;
    private final MessageService messageService;

    public DataSeeder(ChannelService channelService, UserService userService,
                      UserRepository userRepository, MessageService messageService) {
        this.channelService = channelService;
        this.userService = userService;
        this.userRepository = userRepository;
        this.messageService = messageService;
    }

    @Override
    public void run(String... args) {
        if (channelService.count() > 0) {
            return;
        }

        User teacher = userRepository.findByStudentId("T1001").orElseGet(() ->
                userService.create("T1001", "teacher.demo@uiu.ac.bd", DEMO_PHONE_TEACHER, "Demo Teacher",
                        "CSE", "00", Role.TEACHER, "teacher123"));
        User cr = userRepository.findByStudentId("011221001").orElseGet(() ->
                userService.create("011221001", "cr.demo@uiu.ac.bd", DEMO_PHONE_CR, "Demo CR",
                        "CSE", "221", Role.CR, "cr123456"));

        Channel general = channelService.create("general",
                "Everyone on this campus mesh", false, null, teacher);
        Channel notices = channelService.create("cse-notice",
                "Class updates for CSE", false, null, teacher);
        Channel batch = channelService.create("batch-chat",
                "Private chat for batch 221", true, DEMO_JOIN_CODE, cr);

        channelService.addMember(cr.getId(), batch.getId());
        channelService.addMember(teacher.getId(), batch.getId());

        messageService.post(teacher, general.getId(),
                "Welcome to BondhuNet! Messages here are saved in this laptop's MySQL database.");
        messageService.post(cr, notices.getId(),
                "Use this channel for class updates. Official signed notices arrive in Phase 4.");
        messageService.post(cr, batch.getId(),
                "Welcome to the private batch chat. You got in with the join code.");

        log.info("Demo data created. Logins: teacher.demo@uiu.ac.bd / teacher123 (teacher), "
                + "cr.demo@uiu.ac.bd / cr123456 (CR). Their login codes appear in this console "
                + "while SMS is in dev mode. Private channel join code: {}", DEMO_JOIN_CODE);
    }
}
