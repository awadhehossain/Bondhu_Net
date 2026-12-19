package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByStudentId(String studentId);

    boolean existsByStudentId(String studentId);

    Optional<User> findByEmail(String email);

    /** The same person on every laptop (account sync). */
    Optional<User> findByUserUuid(String userUuid);

    boolean existsByEmail(String email);

    boolean existsByPhone(String phone);

    /**
     * How many users have each role, in one query:
     * SELECT role, COUNT(*) FROM users GROUP BY role
     * Each row is [Role, Long].
     */
    /** Role counts for the home page. Teacher/CR requests waiting for the admin aren't counted. */
    @Query("select u.role, count(u) from User u where u.requestedRole is null group by u.role")
    List<Object[]> countGroupedByRole();

    long countByRole(com.error404.bondhunet.entity.Role role);

    /** Members of a private channel, by name. */
    @Query("""
            select u from User u
            where u.id in (select m.userId from ChannelMember m where m.channelId = :channelId)
            order by u.fullName
            """)
    List<User> findMembersOfChannel(@org.springframework.data.repository.query.Param("channelId") Long channelId);

    /** Teacher and CR sign-ups waiting for an admin, oldest first. */
    List<User> findByRequestedRoleIsNotNullOrderByCreatedAtAsc();

    long countByRequestedRoleIsNotNull();

    long countByBlockedTrue();

    /** Admin user list: matches name, email or student ID; an empty query lists everyone. */
    @Query("""
            select u from User u
            where :q = ''
               or lower(u.fullName) like lower(concat('%', :q, '%'))
               or lower(u.email) like lower(concat('%', :q, '%'))
               or u.studentId like concat('%', :q, '%')
            order by u.createdAt desc
            """)
    List<User> search(@org.springframework.data.repository.query.Param("q") String q);

    /**
     * People directory: approved, unblocked accounts matching the search (name, ID or department)
     * and the role filter (null = every role), sorted by name.
     */
    @Query("""
            select u from User u
            where u.requestedRole is null and u.blocked = false
              and (:role is null or u.role = :role)
              and (:q = ''
                   or lower(u.fullName) like lower(concat('%', :q, '%'))
                   or lower(u.studentId) like lower(concat('%', :q, '%'))
                   or lower(u.department) like lower(concat('%', :q, '%')))
            order by u.fullName
            """)
    List<User> people(@org.springframework.data.repository.query.Param("q") String q,
                      @org.springframework.data.repository.query.Param("role") com.error404.bondhunet.entity.Role role);
}
