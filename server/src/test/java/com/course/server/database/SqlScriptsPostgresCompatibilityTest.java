package com.course.server.database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqlScriptsPostgresCompatibilityTest {

    @Test
    @DisplayName("Database SQL scripts use pure PostgreSQL syntax without MySQL-only constructs")
    void testSqlScriptsContainNoMySqlSyntax() throws Exception {
        List<String> files = List.of("database/schema.sql", "database/seed.sql", "database/test-data.sql");
        Path repoRoot = Files.exists(Path.of("database/schema.sql")) ? Path.of(".") : Path.of("..");

        for (String rel : files) {
            Path p = repoRoot.resolve(rel);
            assertTrue(Files.exists(p), "Expected SQL file to exist: " + p.toAbsolutePath());
            String content = Files.readString(p);
            String upper = content.toUpperCase();

            assertFalse(upper.contains("FOREIGN_KEY_CHECKS"), rel + " must not contain MySQL FOREIGN_KEY_CHECKS");
            assertFalse(upper.contains("AUTO_INCREMENT"), rel + " must not contain MySQL AUTO_INCREMENT");
            assertFalse(upper.contains("ENGINE=INNODB"), rel + " must not contain MySQL ENGINE=InnoDB");
            assertFalse(upper.contains("ON DUPLICATE KEY"), rel + " must not contain MySQL ON DUPLICATE KEY");
            assertFalse(upper.contains("TINYINT"), rel + " must not contain MySQL TINYINT");
        }
    }
}
