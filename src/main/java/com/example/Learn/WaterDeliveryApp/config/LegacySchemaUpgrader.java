package com.example.Learn.WaterDeliveryApp.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;
import java.util.Locale;

/**
 * Relaxes v1 database constraints (PostgreSQL CHECK constraints on enum columns, MySQL ENUM
 * columns, NOT NULL on users.email) idempotently so v2 roles (ADMIN, DRIVER), statuses
 * (OUT_FOR_DELIVERY) and phone-only customers work on existing databases without losing data.
 */
@Component
public class LegacySchemaUpgrader {

    private static final Logger log = LoggerFactory.getLogger(LegacySchemaUpgrader.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    public LegacySchemaUpgrader(DataSource dataSource, JdbcTemplate jdbc) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(1)
    public void upgrade() {
        String product = detectProduct();
        try {
            if (product.contains("postgresql")) {
                upgradePostgres();
            } else if (product.contains("mysql") || product.contains("mariadb")) {
                upgradeMysql();
            }
        } catch (Exception e) {
            log.warn("Legacy schema relaxation skipped ({}): {}", product, e.getMessage());
        }
    }

    private void upgradePostgres() {
        execQuiet("ALTER TABLE users ALTER COLUMN email DROP NOT NULL");
        // Drop legacy Hibernate-generated CHECK constraints on role / order_status so new enum values are accepted
        List<String> constraints = jdbc.queryForList("""
                SELECT conname || '|' || conrelid::regclass::text
                FROM pg_constraint
                WHERE contype = 'c'
                  AND conrelid::regclass::text IN ('users', 'orders')
                  AND (pg_get_constraintdef(oid) LIKE '%role%' OR pg_get_constraintdef(oid) LIKE '%order_status%')
                """, String.class);
        for (String c : constraints) {
            String[] parts = c.split("\\|");
            execQuiet("ALTER TABLE " + parts[1] + " DROP CONSTRAINT IF EXISTS " + parts[0]);
        }
    }

    private void upgradeMysql() {
        execQuiet("ALTER TABLE users MODIFY COLUMN email VARCHAR(255) NULL");
        execQuiet("ALTER TABLE users MODIFY COLUMN role VARCHAR(32) NOT NULL");
        execQuiet("ALTER TABLE orders MODIFY COLUMN order_status VARCHAR(32) NOT NULL");
    }

    private void execQuiet(String sql) {
        try {
            jdbc.execute(sql);
        } catch (Exception e) {
            log.debug("Schema step skipped ({}): {}", sql, e.getMessage());
        }
    }

    private String detectProduct() {
        try (Connection c = dataSource.getConnection()) {
            return c.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return "";
        }
    }
}
