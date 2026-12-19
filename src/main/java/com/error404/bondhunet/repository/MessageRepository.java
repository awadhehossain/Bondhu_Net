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

    /** Highest Lamport time stored anywhere (messages, removals, channels, settings), including tombstones. */
    @Query(value = """
            SELECT GREATEST(
                COALESCE((SELECT MAX(lamport_clock) FROM messages), 0),
                COALESCE((SELECT MAX(deleted_lamport) FROM messages), 0),
                COALESCE((SELECT MAX(lamport_clock) FROM channels), 0),
                COALESCE((SELECT MAX(lamport_clock) FROM app_settings), 0),
                COALESCE((SELECT MAX(lamport_clock) FROM users), 0),
                COALESCE((SELECT MAX(lamport_clock) FROM user_tombstones), 0),
                COALESCE((SELECT MAX(lamport_clock) FROM channel_members), 0),
                COALESCE((SELECT MAX(lamport_clock) FROM resume_tokens), 0))
            """, nativeQuery = true)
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
    @Query(value = "UPDATE messages SET author_id = NULL WHERE author_id = :userId", nativeQuery = true)
    int detachAuthor(@Param("userId") Long userId);

    /**
     * Removes every message of a deleted channel as tombstones (same Lamport time as the channel deletion),
     * so other laptops remove them too.
     */
    @Modifying
    @Query(value = """
            UPDATE messages SET deleted = 1, content = '', deleted_at = NOW(), deleted_by_name = :byName,
                   deleted_origin_node_id = :origin, deleted_lamport = :lamport
            WHERE channel_id = :channelId AND deleted = 0 AND lamport_clock <= :lamport
            """, nativeQuery = true)
    int tombstoneChannel(@Param("channelId") Long channelId, @Param("lamport") long lamport,
                         @Param("origin") String origin, @Param("byName") String byName);

    /** Messages of a channel removed in the last few minutes, so open pages can take them away. */
    @Query(value = """
            SELECT id FROM messages
            WHERE channel_id = :channelId AND deleted = 1 AND deleted_at > :since
            """, nativeQuery = true)
    List<Long> removedSince(@Param("channelId") Long channelId, @Param("since") java.time.LocalDateTime since);
}
