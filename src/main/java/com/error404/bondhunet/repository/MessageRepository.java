package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.Message;
import com.error404.bondhunet.entity.MessageType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MessageRepository extends JpaRepository<Message, Long> {

    /** Feed order: Lamport clock first (works across laptops), then node ID as a tie-breaker. */
    @Query("""
            select m from Message m left join fetch m.author
            where m.channel.id = :channelId
            order by m.lamportClock asc, m.originNodeId asc, m.id asc
            """)
    List<Message> findFeed(@Param("channelId") Long channelId);

    @Query("""
            select m from Message m left join fetch m.author
            where m.channel.id = :channelId and m.id > :afterId
            order by m.lamportClock asc, m.originNodeId asc, m.id asc
            """)
    List<Message> findFeedAfter(@Param("channelId") Long channelId, @Param("afterId") Long afterId);

    long countByChannelId(Long channelId);

    long countByAuthorId(Long authorId);

    /** People who have written in a channel (a public channel has no member list). */
    @Query("select distinct u from Message m join m.author u where m.channel.id = :channelId")
    List<com.error404.bondhunet.entity.User> findPostersInChannel(@Param("channelId") Long channelId);

    @Query("select coalesce(max(m.lamportClock), 0) from Message m")
    long findMaxLamportClock();

    /** Notices in the given channels, newest first, with the channel loaded for its name. */
    @Query("""
            select m from Message m join fetch m.channel
            where m.type = :type and m.channel.id in :channelIds
            order by m.createdAt desc
            """)
    List<Message> findByTypeInChannels(@Param("type") MessageType type,
                                       @Param("channelIds") Collection<Long> channelIds);

    /** One message with its channel, for permission checks before deleting. */
    @Query("select m from Message m join fetch m.channel left join fetch m.author where m.id = :id")
    Optional<Message> findWithChannel(@Param("id") Long id);

    /** Keeps a removed user's old messages (author name is copied) but drops the link to the account. */
    @Modifying
    @Query("update Message m set m.author = null where m.author.id = :userId")
    int detachAuthor(@Param("userId") Long userId);

    @Modifying
    @Query("delete from Message m where m.channel.id = :channelId")
    int deleteAllInChannel(@Param("channelId") Long channelId);
}
