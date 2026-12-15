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

    boolean existsByEmail(String email);

    boolean existsByPhone(String phone);

    /**
     * How many users have each role, in one query:
     * SELECT role, COUNT(*) FROM users GROUP BY role
     * Each row is [Role, Long].
     */
    @Query("select u.role, count(u) from User u group by u.role")
    List<Object[]> countGroupedByRole();
}
