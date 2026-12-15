package com.error404.bondhunet.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every way a student may type a Bangladeshi number is stored the same way. */
class PhoneNumbersTest {

    @Test
    void normalizesEveryCommonFormat() {
        assertEquals("+8801712345678", PhoneNumbers.normalize("01712345678"));
        assertEquals("+8801712345678", PhoneNumbers.normalize("01712-345678"));
        assertEquals("+8801712345678", PhoneNumbers.normalize("8801712345678"));
        assertEquals("+8801712345678", PhoneNumbers.normalize("+880 1712 345678"));
    }

    @Test
    void rejectsNumbersThatAreNotBangladeshiMobiles() {
        assertNull(PhoneNumbers.normalize(null));
        assertNull(PhoneNumbers.normalize("0171234567"));     // 10 digits
        assertNull(PhoneNumbers.normalize("01212345678"));    // 012 is not a mobile prefix
        assertNull(PhoneNumbers.normalize("+447712345678"));  // UK
        assertFalse(PhoneNumbers.isValid("hello"));
        assertTrue(PhoneNumbers.isValid("01912345678"));
    }

    @Test
    void masksTheMiddleDigits() {
        assertEquals("017•••••678", PhoneNumbers.mask("+8801712345678"));
    }
}
