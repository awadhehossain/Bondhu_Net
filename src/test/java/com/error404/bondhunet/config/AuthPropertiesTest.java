package com.error404.bondhunet.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Only university addresses may create an account. */
class AuthPropertiesTest {

    private final AuthProperties auth = new AuthProperties("uiu.ac.bd", 300, 30, 5, "campus", "246810");

    @Test
    void acceptsUniversityAndDepartmentAddresses() {
        assertTrue(auth.isUniversityEmail("teacher@uiu.ac.bd"));
        assertTrue(auth.isUniversityEmail("student@bscse.uiu.ac.bd"));
        assertTrue(auth.isUniversityEmail("  Student@BSCSE.UIU.AC.BD  "));
    }

    @Test
    void rejectsLookAlikeAndOutsideAddresses() {
        assertFalse(auth.isUniversityEmail("someone@gmail.com"));
        assertFalse(auth.isUniversityEmail("someone@fakeuiu.ac.bd"));
        assertFalse(auth.isUniversityEmail("someone@uiu.ac.bd.evil.com"));
        assertFalse(auth.isUniversityEmail("@uiu.ac.bd"));
        assertFalse(auth.isUniversityEmail("student@"));
        assertFalse(auth.isUniversityEmail(null));
    }
}
