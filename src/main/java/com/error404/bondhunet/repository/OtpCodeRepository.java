package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.OtpCode;
import com.error404.bondhunet.entity.OtpPurpose;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OtpCodeRepository extends JpaRepository<OtpCode, Long> {

    /** The newest code for this email and purpose (used for the resend cooldown). */
    Optional<OtpCode> findFirstByEmailAndPurposeOrderByIdDesc(String email, OtpPurpose purpose);

    /**
     * Unused codes, newest first, locked with SELECT ... FOR UPDATE.
     * The lock stops two requests that arrive at the same moment from both using one code.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select o from OtpCode o
            where o.email = :email and o.purpose = :purpose and o.consumed = false
            order by o.id desc
            """)
    List<OtpCode> findActiveForUpdate(@Param("email") String email, @Param("purpose") OtpPurpose purpose);

    /** Retires every older code when a new one is sent, so only the newest code works. */
    @Modifying
    @Query("update OtpCode o set o.consumed = true where o.email = :email and o.purpose = :purpose and o.consumed = false")
    int retireAll(@Param("email") String email, @Param("purpose") OtpPurpose purpose);

    @Modifying
    @Query("delete from OtpCode o where o.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff);
}
