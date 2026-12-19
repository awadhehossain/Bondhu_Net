package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.ResumeToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ResumeTokenRepository extends JpaRepository<ResumeToken, String> {

    List<ResumeToken> findByUserUuidAndRevokedFalse(String userUuid);
}
