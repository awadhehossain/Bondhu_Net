package com.error404.bondhunet.service;

import com.error404.bondhunet.config.AuthProperties;
import com.error404.bondhunet.entity.OtpCode;
import com.error404.bondhunet.entity.OtpPurpose;
import com.error404.bondhunet.repository.OtpCodeRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Creates, sends (by SMS) and checks the 6-digit codes (two-step verification).
 * Codes are tracked per account email; the SMS goes to the account's phone.
 * Rules: a code works for 5 minutes, a new one can be requested after 30 seconds,
 * only the newest code works, and 5 wrong tries lock it.
 */
@Service
public class OtpService {

    public enum Result { VERIFIED, INVALID, EXPIRED, LOCKED }

    /** sent = a new code went out; otherwise wait retryInSeconds before asking again. */
    public record IssueResult(boolean sent, long retryInSeconds) {
    }

    private final OtpCodeRepository repository;
    private final SmsService smsService;
    private final AuthProperties props;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();

    public OtpService(OtpCodeRepository repository, SmsService smsService, AuthProperties props) {
        this.repository = repository;
        this.smsService = smsService;
        this.props = props;
    }

    @Transactional
    public IssueResult issue(String email, String phone, OtpPurpose purpose) {
        long wait = secondsUntilResend(email, purpose);
        if (wait > 0) {
            return new IssueResult(false, wait);
        }
        LocalDateTime now = LocalDateTime.now();
        repository.retireAll(email, purpose);
        repository.deleteExpiredBefore(now.minusHours(1));

        String code = String.format("%06d", random.nextInt(1_000_000));
        OtpCode otp = new OtpCode();
        otp.setEmail(email);
        otp.setPurpose(purpose);
        otp.setCodeHash(encoder.encode(code));
        otp.setExpiresAt(now.plusSeconds(props.otpTtlSeconds()));
        otp.setCreatedAt(now);
        repository.save(otp);

        smsService.sendCode(phone, code, purpose, Math.max(1, props.otpTtlSeconds() / 60));
        return new IssueResult(true, props.resendCooldownSeconds());
    }

    @Transactional(readOnly = true)
    public long secondsUntilResend(String email, OtpPurpose purpose) {
        Optional<OtpCode> last = repository.findFirstByEmailAndPurposeOrderByIdDesc(email, purpose);
        if (last.isEmpty()) {
            return 0;
        }
        long since = Duration.between(last.get().getCreatedAt(), LocalDateTime.now()).toSeconds();
        return Math.max(0, props.resendCooldownSeconds() - since);
    }

    /** Checks a code. The row is locked (SELECT ... FOR UPDATE) so one code can't be used twice. */
    @Transactional
    public Result verify(String email, OtpPurpose purpose, String code) {
        if (code == null || !code.matches("\\d{6}")) {
            return Result.INVALID;
        }
        List<OtpCode> active = repository.findActiveForUpdate(email, purpose);
        if (active.isEmpty()) {
            return Result.EXPIRED;
        }
        OtpCode otp = active.get(0);
        if (otp.getExpiresAt().isBefore(LocalDateTime.now())) {
            return Result.EXPIRED;
        }
        if (otp.getAttempts() >= props.maxAttempts()) {
            return Result.LOCKED;
        }
        if (encoder.matches(code, otp.getCodeHash())) {
            otp.setConsumed(true);
            return Result.VERIFIED;
        }
        otp.setAttempts(otp.getAttempts() + 1);
        return otp.getAttempts() >= props.maxAttempts() ? Result.LOCKED : Result.INVALID;
    }
}
