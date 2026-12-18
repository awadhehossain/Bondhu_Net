package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.VerificationMode;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemporaryPasswordsTest {

    @Test
    void temporaryPasswordsAreEasyToReadAndDifferent() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String p = TemporaryPasswords.generate();
            assertTrue(p.matches("[a-hjkmnp-z2-9]{4}-[a-hjkmnp-z2-9]{4}"), p);
            seen.add(p);
        }
        assertTrue(seen.size() > 190, "too many repeats");
    }

    @Test
    void campusCodesMustBeSixDigits() {
        assertTrue(LoginCodeService.isValidCode("246810"));
        assertTrue(!LoginCodeService.isValidCode("24681"));
        assertTrue(!LoginCodeService.isValidCode("24681a"));
        assertTrue(!LoginCodeService.isValidCode(null));
    }

    @Test
    void verificationModeFromProperties() {
        assertEquals(VerificationMode.CAMPUS_CODE, VerificationMode.parse("campus"));
        assertEquals(VerificationMode.SMS, VerificationMode.parse("sms"));
        assertEquals(VerificationMode.SMS, VerificationMode.parse("SMS"));
        assertEquals(VerificationMode.CAMPUS_CODE, VerificationMode.parse(null));
    }
}
