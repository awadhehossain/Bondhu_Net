package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.Message;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MessageRepository extends JpaRepository<Message, Long> {

    /** Feed order: Lamport clock first (works across laptops), then node ID as a tie-breaker. */
    @Query("""
            select m from Message m
            where m.channel.id = :channelId
            order by m.lamportClock asc, m.originNodeId asc, m.id asc
            """)
    List<Message> findFeed(@Param("channelId") Long channelId);

    @Query("""
            select m from Message m
            where m.channel.id = :channelId and m.id > :afterId
            order by m.lamportClock asc, m.originNodeId asc, m.id asc
            """)
    List<Message> findFeedAfter(@Param("channelId") Long channelId, @Param("afterId") Long afterId);

    long countByChannelId(Long channelId);

    @Query("select coalesce(max(m.lamportClock), 0) from Message m")
    long findMaxLamportClock();
}
