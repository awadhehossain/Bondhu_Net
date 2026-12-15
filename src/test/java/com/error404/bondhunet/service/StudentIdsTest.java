package com.error404.bondhunet.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The batch shown next to a name is digits 4 to 6 of the student ID. */
class StudentIdsTest {

    @Test
    void batchIsDigitsFourToSix() {
        assertEquals("221", StudentIds.batchOf("011221077"));
        assertEquals("223", StudentIds.batchOf("021223104"));
        assertEquals("221", StudentIds.batchOf(" 011221077 "));
        assertEquals("231", StudentIds.batchOf("011231"));
    }

    @Test
    void staffAndShortIdsHaveNoBatch() {
        assertNull(StudentIds.batchOf("T1001"));
        assertNull(StudentIds.batchOf("A0001"));
        assertNull(StudentIds.batchOf("01122"));
        assertNull(StudentIds.batchOf("011-221-077"));
        assertNull(StudentIds.batchOf(null));
    }
}
