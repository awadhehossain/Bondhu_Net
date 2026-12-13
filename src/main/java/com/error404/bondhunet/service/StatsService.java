package com.error404.bondhunet.service;

import com.error404.bondhunet.dto.ApiDtos.StatsResponse;
import com.error404.bondhunet.repository.ChannelRepository;
import com.error404.bondhunet.repository.MessageRepository;
import com.error404.bondhunet.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        return new StatsResponse(
                userRepository.count(),
                messageRepository.count(),
                channelRepository.count(),
                peerService.onlineCount());
    }
}
