package com.error404.bondhunet.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    public SchemaUpgrade(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void run() {
        widenEnum("users", "role", "'STUDENT','CR','TEACHER','ADMIN'");
        widenEnum("otp_codes", "purpose", "'REGISTER','LOGIN','RESET_PASSWORD','CHANGE_PHONE'");
        batchesFromIds();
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
