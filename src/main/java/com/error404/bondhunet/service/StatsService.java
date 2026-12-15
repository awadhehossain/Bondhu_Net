package com.error404.bondhunet.service;

import com.error404.bondhunet.dto.ApiDtos.StatsResponse;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.repository.ChannelRepository;
import com.error404.bondhunet.repository.MessageRepository;
import com.error404.bondhunet.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.Map;

/** Live numbers for the landing page, read straight from MySQL. */
@Service
public class StatsService {

    private final UserRepository userRepository;
    private final MessageRepository messageRepository;
    private final ChannelRepository channelRepository;
    private final PeerService peerService;

    public StatsService(UserRepository userRepository, MessageRepository messageRepository,
                        ChannelRepository channelRepository, PeerService peerService) {
        this.userRepository = userRepository;
        this.messageRepository = messageRepository;
        this.channelRepository = channelRepository;
        this.peerService = peerService;
    }

    @Transactional(readOnly = true)
    public StatsResponse current() {
        // SELECT role, COUNT(*) FROM users GROUP BY role  ->  e.g. STUDENT=2, TEACHER=1, CR=1
        Map<Role, Long> byRole = new EnumMap<>(Role.class);
        for (Object[] row : userRepository.countGroupedByRole()) {
            byRole.put((Role) row[0], (Long) row[1]);
        }
        long students = byRole.getOrDefault(Role.STUDENT, 0L);
        long teachers = byRole.getOrDefault(Role.TEACHER, 0L);
        long classReps = byRole.getOrDefault(Role.CR, 0L);

        return new StatsResponse(
                students + teachers + classReps,
                students,
                teachers,
                classReps,
                messageRepository.count(),
                channelRepository.count(),
                peerService.onlineCount());
    }
}
