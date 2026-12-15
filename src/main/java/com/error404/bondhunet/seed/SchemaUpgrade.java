package com.error404.bondhunet.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Small fixes that Hibernate's ddl-auto=update can't do by itself.
 * Hibernate adds new columns and tables, but never changes an existing MySQL ENUM column,
 * so a database made in Phase 1 doesn't know the new ADMIN role. This adds it once.
 */
@Component
public class SchemaUpgrade {

    private static final Logger log = LoggerFactory.getLogger(SchemaUpgrade.class);

    private final JdbcTemplate jdbc;

    public SchemaUpgrade(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void run() {
        try {
            List<String> types = jdbc.queryForList("""
                    SELECT COLUMN_TYPE FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'role'
                    """, String.class);
            if (types.isEmpty() || !types.get(0).toLowerCase().startsWith("enum(") || types.get(0).contains("'ADMIN'")) {
                return;
            }
            jdbc.execute("ALTER TABLE users MODIFY role ENUM('STUDENT','CR','TEACHER','ADMIN') NOT NULL");
            log.info("Database upgraded: users.role now accepts ADMIN.");
        } catch (RuntimeException e) {
            log.warn("Couldn't add ADMIN to users.role ({}). Drop the bondhunet database once, "
                    + "or see README section 1.", e.getMessage());
        }
    }
}
