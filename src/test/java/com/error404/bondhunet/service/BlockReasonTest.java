package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.BlockReason;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The reason text a blocked user sees at login. */
class BlockReasonTest {

    @Test
    void reasonAloneOrWithANote() {
        assertEquals("Spam or advertising", BlockReason.describe(BlockReason.SPAM, null));
        assertEquals("Spam or advertising", BlockReason.describe(BlockReason.SPAM, "   "));
        assertEquals("Spam or advertising: posted ads in #general",
                BlockReason.describe(BlockReason.SPAM, "  posted ads   in #general "));
    }

    @Test
    void otherNeedsANoteAndShowsOnlyTheNote() {
        assertEquals("Sold exam questions", BlockReason.describe(BlockReason.OTHER, "Sold exam questions"));
        assertTrue(fails(BlockReason.OTHER, ""));
    }

    @Test
    void aReasonMustBeChosenAndNotesStayShort() {
        assertTrue(fails(null, "anything"));
        assertTrue(fails(BlockReason.SPAM, "x".repeat(BlockReason.MAX_NOTE + 1)));
    }

    private static boolean fails(BlockReason reason, String note) {
        try {
            BlockReason.describe(reason, note);
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }
}
