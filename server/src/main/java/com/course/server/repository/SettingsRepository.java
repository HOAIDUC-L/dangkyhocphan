package com.course.server.repository;

import com.course.server.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Repository for cluster-wide system settings (e.g. registration window open/closed).
 * Lazily ensures the system_settings table exists so existing databases upgrade seamlessly.
 */
public class SettingsRepository {
    private static final Logger LOGGER = Logger.getLogger(SettingsRepository.class.getName());
    public static final String KEY_REGISTRATION_OPEN = "registration_open";

    private final DatabaseManager dbManager;
    private volatile boolean tableEnsured = false;

    public SettingsRepository() {
        this.dbManager = DatabaseManager.getInstance();
    }

    public SettingsRepository(DatabaseManager dbManager) {
        this.dbManager = dbManager;
    }

    private synchronized void ensureTable() {
        if (tableEnsured) {
            return;
        }
        String ddl = "CREATE TABLE IF NOT EXISTS system_settings (" +
                     "setting_key VARCHAR(64) PRIMARY KEY, " +
                     "setting_value VARCHAR(255) NOT NULL, " +
                     "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)";
        try (Connection conn = dbManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute(ddl);
            tableEnsured = true;
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Could not ensure system_settings table: " + e.getMessage());
        }
    }

    public boolean isRegistrationOpen() {
        ensureTable();
        String sql = "SELECT setting_value FROM system_settings WHERE setting_key = ?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, KEY_REGISTRATION_OPEN);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Boolean.parseBoolean(rs.getString("setting_value"));
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query registration_open setting, defaulting to true", e);
        }
        return true;
    }

    public boolean setRegistrationOpen(boolean open) {
        ensureTable();
        String sql = "INSERT INTO system_settings (setting_key, setting_value, updated_at) " +
                     "VALUES (?, ?, CURRENT_TIMESTAMP) " +
                     "ON CONFLICT (setting_key) DO UPDATE SET setting_value = EXCLUDED.setting_value, updated_at = CURRENT_TIMESTAMP";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, KEY_REGISTRATION_OPEN);
            ps.setString(2, String.valueOf(open));
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Failed to update registration_open setting", e);
            return false;
        }
    }
}
