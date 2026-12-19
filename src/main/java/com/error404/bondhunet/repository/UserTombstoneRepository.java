package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.UserTombstone;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserTombstoneRepository extends JpaRepository<UserTombstone, String> {
}
