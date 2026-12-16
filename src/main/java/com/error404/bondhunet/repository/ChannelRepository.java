package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.Channel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ChannelRepository extends JpaRepository<Channel, Long> {

    Optional<Channel> findByName(String name);

    Optional<Channel> findByJoinCodeAndPrivateChannelTrue(String joinCode);

    boolean existsByJoinCode(String joinCode);

    long countByCreatedById(Long userId);

    List<Channel> findByCreatedByIdOrderByNameAsc(Long userId);

    @org.springframework.data.jpa.repository.Modifying
    @Query(value = "UPDATE channels SET created_by = NULL WHERE created_by = :userId", nativeQuery = true)
    int detachCreator(@org.springframework.data.repository.query.Param("userId") Long userId);

    /** A channel by name, also a deleted one (hidden from normal queries), so its name can be reused. */
    @Query(value = "SELECT * FROM channels WHERE name = :name", nativeQuery = true)
    Optional<Channel> findAnyByName(@org.springframework.data.repository.query.Param("name") String name);

    /** Admin channel list with the creator loaded, so the page can show who made each channel. */
    @Query("select c from Channel c left join fetch c.createdBy order by c.name")
    List<Channel> findAllWithCreator();

    /** Every channel, public first, for the admin's channel list. */
    List<Channel> findAllByOrderByPrivateChannelAscNameAsc();

    /** Public channels plus the private channels this user has joined. */
    @Query("""
            select c from Channel c
            where c.privateChannel = false
               or c.id in (select m.channelId from ChannelMember m where m.userId = :userId)
            order by c.privateChannel asc, c.name asc
            """)
    List<Channel> findVisibleTo(@Param("userId") Long userId);
}
