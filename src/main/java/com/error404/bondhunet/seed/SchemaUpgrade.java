package com.error404.bondhunet.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.error404.bondhunet.network.NodeIdentity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Small fixes that Hibernate's ddl-auto=update can't do by itself.
 * Hibernate adds new columns and tables, but never changes an existing MySQL ENUM column,
 * so an older database doesn't know new enum values (the ADMIN role, the password-reset
 * and phone-change code purposes). This adds them once.
 */
@Component
public class SchemaUpgrade {

    private static final Logger log = LoggerFactory.getLogger(SchemaUpgrade.class);

    private final JdbcTemplate jdbc;
    private final NodeIdentity self;

    private final com.error404.bondhunet.concurrency.LamportClock clock;

    public SchemaUpgrade(JdbcTemplate jdbc, NodeIdentity self, com.error404.bondhunet.concurrency.LamportClock clock) {
        this.jdbc = jdbc;
        this.self = self;
        this.clock = clock;
    }

    public void run() {
        run(List.of());
    }

    /** seedEmails: the admin and demo accounts, which get the same account ID on every laptop. */
    public void run(List<String> seedEmails) {
        widenEnum("users", "role", "'STUDENT','CR','TEACHER','ADMIN'");
        widenEnum("otp_codes", "purpose", "'REGISTER','LOGIN','RESET_PASSWORD','CHANGE_PHONE'");
        batchesFromIds();
        phase3Backfill();
        accountSyncBackfill(seedEmails);
    }

    /**
     * Account sync: accounts and memberships made before it existed get an account ID and a version
     * (this laptop, a new Lamport time) so they travel to the other laptops; messages get their
     * author's account ID. The admin and demo accounts get fixed IDs, the same on every laptop.
     */
    private void accountSyncBackfill(List<String> seedEmails) {
        try {
            int seeds = 0;
            for (String email : seedEmails) {
                seeds += jdbc.update("UPDATE users SET user_uuid = ?, origin_node_id = ?, lamport_clock = 1 "
                                + "WHERE email = ? AND user_uuid IS NULL",
                        com.error404.bondhunet.sync.SyncIds.seedUserUuid(email),
                        com.error404.bondhunet.sync.SyncIds.SEED_ORIGIN, email.trim().toLowerCase(java.util.Locale.ROOT));
            }
            int users = 0;
            for (Long id : jdbc.queryForList("SELECT id FROM users WHERE user_uuid IS NULL OR origin_node_id IS NULL",
                    Long.class)) {
                users += jdbc.update("UPDATE users SET user_uuid = COALESCE(user_uuid, ?), origin_node_id = ?, "
                                + "lamport_clock = ? WHERE id = ?",
                        java.util.UUID.randomUUID().toString(), self.getNodeId(), clock.tick(), id);
            }
            int members = 0;
            for (java.util.Map<String, Object> row : jdbc.queryForList(
                    "SELECT user_id, channel_id FROM channel_members WHERE origin_node_id IS NULL")) {
                members += jdbc.update("UPDATE channel_members SET origin_node_id = ?, lamport_clock = ? "
                                + "WHERE user_id = ? AND channel_id = ?",
                        self.getNodeId(), clock.tick(), row.get("user_id"), row.get("channel_id"));
            }
            int messages = jdbc.update("""
                    UPDATE messages m JOIN users u ON u.id = m.author_id
                    SET m.author_uuid = u.user_uuid
                    WHERE m.author_uuid IS NULL AND u.user_uuid IS NOT NULL
                    """);
            if (seeds + users + members + messages > 0) {
                log.info("Database upgraded for account sync: {} demo/admin account(s), {} other account(s), "
                        + "{} membership(s), {} message author link(s).", seeds, users, members, messages);
            }
        } catch (RuntimeException e) {
            log.warn("Couldn't prepare older accounts for account sync ({}).", e.getMessage());
        }
    }

    /**
     * Phase 3 (sync): older messages get the author's batch and role copied in, and channels made
     * before sync existed get a version (this laptop, Lamport time 1) so they can travel too.
     */
    private void phase3Backfill() {
        try {
            int messages = jdbc.update("""
                    UPDATE messages m JOIN users u ON u.id = m.author_id
                    SET m.author_batch = u.batch, m.author_role = u.role
                    WHERE m.author_role IS NULL
                    """);
            int channels = jdbc.update(
                    "UPDATE channels SET origin_node_id = ?, lamport_clock = 1 WHERE origin_node_id IS NULL",
                    self.getNodeId());
            if (messages + channels > 0) {
                log.info("Database upgraded for sync: {} message(s) got author details, {} channel(s) got a version.",
                        messages, channels);
            }
        } catch (RuntimeException e) {
            log.warn("Couldn't prepare older rows for sync ({}).", e.getMessage());
        }
    }

    /** The batch is digits 4 to 6 of the student ID; older rows had it typed by hand. Staff IDs get none. */
    private void batchesFromIds() {
        String fromId = "CASE WHEN student_id REGEXP '^[0-9]{6,}$' THEN SUBSTRING(student_id, 4, 3) ELSE NULL END";
        try {
            int fixed = jdbc.update("UPDATE users SET batch = " + fromId + " WHERE NOT (batch <=> " + fromId + ")");
            if (fixed > 0) {
                log.info("Database upgraded: batch of {} user(s) now comes from their ID.", fixed);
            }
        } catch (RuntimeException e) {
            log.warn("Couldn't set batches from IDs ({}).", e.getMessage());
        }
    }

    /** If the MySQL ENUM column misses any of the values, redefine it with all of them. */
    private void widenEnum(String table, String column, String values) {
        try {
            List<String> types = jdbc.queryForList("""
                    SELECT COLUMN_TYPE FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?
                    """, String.class, table, column);
            if (types.isEmpty() || !types.get(0).toLowerCase().startsWith("enum(")) {
                return;
            }
            String current = types.get(0);
            boolean missing = false;
            for (String value : values.split(",")) {
                if (!current.contains(value)) {
                    missing = true;
                }
            }
            if (!missing) {
                return;
            }
            jdbc.execute("ALTER TABLE " + table + " MODIFY " + column + " ENUM(" + values + ") NOT NULL");
            log.info("Database upgraded: {}.{} now accepts {}.", table, column, values);
        } catch (RuntimeException e) {
            log.warn("Couldn't upgrade {}.{} ({}). Drop the bondhunet database once, or see README "
                    + "Troubleshooting.", table, column, e.getMessage());
        }
    }
}
