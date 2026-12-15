package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.ChannelMember;
import com.error404.bondhunet.entity.ChannelMemberId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChannelMemberRepository extends JpaRepository<ChannelMember, ChannelMemberId> {

    boolean existsByUserIdAndChannelId(Long userId, Long channelId);

    long countByChannelId(Long channelId);

    @Modifying
    @Query("delete from ChannelMember m where m.userId = :userId")
    int deleteAllOfUser(@Param("userId") Long userId);

    @Modifying
    @Query("delete from ChannelMember m where m.channelId = :channelId")
    int deleteAllInChannel(@Param("channelId") Long channelId);
}
