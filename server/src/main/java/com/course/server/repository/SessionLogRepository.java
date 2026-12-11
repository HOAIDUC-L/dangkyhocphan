package com.course.server.repository;

import com.course.common.model.SessionLog;
import com.course.server.config.ServerConfig;
import com.course.server.database.DatabaseManager;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Repository for session audit logging, compatible with both modern and legacy session_logs schemas.
 */
public class SessionLogRepository {
    private static final Logger LOGGER = Logger.getLogger(SessionLogRepository.class.getName());
    private final DatabaseManager dbManager;
    private volatile Boolean hasModernSchema;

    public SessionLogRepository() {
        this.dbManager = DatabaseManager.getInstance();
    }

    public SessionLogRepository(DatabaseManager dbManager) {
        this.dbManager = dbManager;
    }

    public Long createLog(String studentId, String clientIp, int clientPort) {
        if (isModernSchema()) {
            String sqlWithNode = "INSERT INTO session_logs (student_id, node_name, client_ip, client_port, login_time, status) " +
                                 "VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, 'ONLINE')";
            try (Connection conn = dbManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sqlWithNode, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, studentId);
                ps.setString(2, ServerConfig.getInstance().getNodeName());
                ps.setString(3, clientIp);
                ps.setInt(4, clientPort);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        return rs.getLong(1);
                    }
                }
                return null;
            } catch (SQLException e) {
                // Retry without node_name if schema lacks node_name column
                String sqlWithoutNode = "INSERT INTO session_logs (student_id, client_ip, client_port, login_time, status) " +
                                        "VALUES (?, ?, ?, CURRENT_TIMESTAMP, 'ONLINE')";
                try (Connection conn = dbManager.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sqlWithoutNode, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, studentId);
                    ps.setString(2, clientIp);
                    ps.setInt(3, clientPort);
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        if (rs.next()) {
                            return rs.getLong(1);
                        }
                    }
                } catch (SQLException ex2) {
                    LOGGER.log(Level.WARNING, "Error creating modern session log for student: " + studentId, ex2);
                }
            }
        } else {
            String legacySql = "INSERT INTO session_logs (student_id, action, details, ip_address) VALUES (?, 'ONLINE', ?, ?)";
            try (Connection conn = dbManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(legacySql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, studentId);
                ps.setString(2, ServerConfig.getInstance().getNodeName() + ":" + clientPort);
                ps.setString(3, clientIp);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        return rs.getLong(1);
                    }
                }
            } catch (SQLException e) {
                LOGGER.log(Level.WARNING, "Error creating legacy session log for student: " + studentId, e);
            }
        }
        return null;
    }

    public void updateStatus(Long logId, String status) {
        if (logId == null) {
            return;
        }
        if (isModernSchema()) {
            String sql = "UPDATE session_logs SET logout_time = CURRENT_TIMESTAMP, status = ? WHERE session_id = ?";
            try (Connection conn = dbManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, status);
                ps.setLong(2, logId);
                ps.executeUpdate();
            } catch (SQLException e) {
                LOGGER.log(Level.WARNING, "Error updating session log status: " + logId, e);
            }
        } else {
            String legacySql = "UPDATE session_logs SET action = ? WHERE log_id = ?";
            try (Connection conn = dbManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(legacySql)) {
                ps.setString(1, status);
                ps.setLong(2, logId);
                ps.executeUpdate();
            } catch (SQLException e) {
                LOGGER.log(Level.WARNING, "Error updating legacy session log status: " + logId, e);
            }
        }
    }

    public List<SessionLog> findRecent(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        List<SessionLog> list = new ArrayList<>();
        if (isModernSchema()) {
            String sql = "SELECT session_id, student_id, client_ip, client_port, login_time, logout_time, status " +
                         "FROM session_logs ORDER BY login_time DESC LIMIT ?";
            try (Connection conn = dbManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, safeLimit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Timestamp loginTs = rs.getTimestamp("login_time");
                        Timestamp logoutTs = rs.getTimestamp("logout_time");
                        list.add(new SessionLog(
                                rs.getLong("session_id"),
                                rs.getString("student_id"),
                                rs.getString("client_ip"),
                                rs.getObject("client_port") != null ? rs.getInt("client_port") : null,
                                loginTs != null ? loginTs.toLocalDateTime() : null,
                                logoutTs != null ? logoutTs.toLocalDateTime() : null,
                                rs.getString("status")
                        ));
                    }
                }
            } catch (SQLException e) {
                LOGGER.log(Level.WARNING, "Error querying recent modern session logs", e);
            }
        } else {
            String sql = "SELECT log_id, student_id, action, ip_address, created_at " +
                         "FROM session_logs ORDER BY created_at DESC LIMIT ?";
            try (Connection conn = dbManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, safeLimit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Timestamp createdTs = rs.getTimestamp("created_at");
                        list.add(new SessionLog(
                                rs.getLong("log_id"),
                                rs.getString("student_id"),
                                rs.getString("ip_address"),
                                null,
                                createdTs != null ? createdTs.toLocalDateTime() : null,
                                null,
                                rs.getString("action")
                        ));
                    }
                }
            } catch (SQLException e) {
                LOGGER.log(Level.WARNING, "Error querying recent legacy session logs", e);
            }
        }
        return list;
    }

    private boolean isModernSchema() {
        if (hasModernSchema != null) {
            return hasModernSchema;
        }
        String checkSql = "SELECT 1 FROM information_schema.columns " +
                          "WHERE table_schema = 'public' AND table_name = 'session_logs' AND column_name = 'session_id'";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(checkSql);
             ResultSet rs = ps.executeQuery()) {
            hasModernSchema = rs.next();
        } catch (SQLException e) {
            hasModernSchema = true;
        }
        return hasModernSchema;
    }
}
