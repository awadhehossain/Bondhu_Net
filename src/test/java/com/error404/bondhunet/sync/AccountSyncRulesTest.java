package com.error404.bondhunet.sync;

import com.error404.bondhunet.service.ResumeTokenService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountSyncRulesTest {

    private static final String U = "0b6f1c2e-3d4a-4b5c-8d9e-0f1a2b3c4d5e";

    private static SyncUser user(String email, String role) {
        return new SyncUser(U, "011221077", email, "+8801712345678", "Rafi Ahmed", "CSE", "221", role, null,
                "$2a$10$abcdefghijklmnopqrstuuMZ0lqQ7G4r0w5P2b8D8b8n6mV6x6n6", null, false, null, false, "DARK",
                1_000L, "a-node", 5, false);
    }

    @Test
    void demoAccountsGetTheSameIdOnEveryLaptop() {
        assertEquals(SyncIds.seedUserUuid("admin@uiu.ac.bd"), SyncIds.seedUserUuid(" Admin@UIU.ac.bd "));
        assertFalse(SyncIds.seedUserUuid("admin@uiu.ac.bd").equals(SyncIds.seedUserUuid("cr.demo@uiu.ac.bd")));
    }

    @Test
    void onlyCompleteAccountsWithKnownRolesAreAccepted() {
        assertTrue(AccountSync.valid(user("rafi@uiu.ac.bd", "STUDENT")));
        assertFalse(AccountSync.valid(user("rafi@uiu.ac.bd", "SUPERUSER")));
        assertFalse(AccountSync.valid(user(null, "STUDENT")));
        assertFalse(AccountSync.valid(user("x".repeat(151), "STUDENT")));
    }

    @Test
    void theNewerOfTwoClashingAccountsGetsAPlaceholderAndIsBlocked() {
        SyncUser dupEmail = AccountSync.duplicate(user("rafi@uiu.ac.bd", "STUDENT"), "email");
        assertEquals("dup-" + U + "@conflict.invalid", dupEmail.email());
        assertTrue(dupEmail.blocked());
        assertEquals(AccountSync.DUPLICATE_REASON, dupEmail.blockReason());

        SyncUser dupPhone = AccountSync.duplicate(user("rafi@uiu.ac.bd", "STUDENT"), "phone");
        assertEquals("dup-0b6f1c2e3d4a", dupPhone.phone());
        assertFalse(dupPhone.blocked(), "a phone clash only frees the number");
        assertTrue(dupPhone.phone().length() <= 20 && AccountSync.dupShort(U).length() <= 20);
    }

    @Test
    void accountsTravelAsJsonAndOlderBatchesStillRead() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        SyncBatch batch = new SyncBatch(java.util.List.of(), java.util.List.of(), java.util.List.of(),
                java.util.List.of(user("rafi@uiu.ac.bd", "STUDENT"), SyncUser.tombstone(U, "b-node", 9, 2_000L)),
                java.util.List.of(new SyncMember("batch-chat", U, 3_000L, "a-node", 6)),
                java.util.List.of(new SyncToken("a".repeat(64), U, 1L, 2L, false, "a-node", 7)));
        SyncBatch back = mapper.readValue(mapper.writeValueAsBytes(batch), SyncBatch.class);
        assertEquals(2, back.users().size());
        assertTrue(back.users().get(1).deleted());
        assertEquals("batch-chat", back.members().get(0).channel());
        assertEquals(4, back.size());

        SyncBatch old = mapper.readValue("{\"channels\":[],\"messages\":[],\"settings\":[]}", SyncBatch.class);
        assertTrue(old.users().isEmpty() && old.members().isEmpty() && old.tokens().isEmpty());
    }

    @Test
    void onlyTheTokensHashIsKept() {
        String hash = ResumeTokenService.hash("raw-token-value-1234567890");
        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"));
        assertEquals(hash, ResumeTokenService.hash("raw-token-value-1234567890"));
    }
}
