package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.ChannelMember;
import com.error404.bondhunet.entity.ChannelMemberId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChannelMemberRepository extends JpaRepository<ChannelMember, ChannelMemberId> {

    boolean existsByUserIdAndChannelId(Long userId, Long channelId);
}
