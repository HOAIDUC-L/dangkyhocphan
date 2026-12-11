package com.course.server.repository;

import com.course.common.model.Role;
import com.course.common.model.User;
import com.course.server.database.DatabaseManager;
import com.course.server.exception.DatabaseException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Repository for User persistence operations using JDBC PreparedStatement.
 */
public class UserRepository {
    private static final Logger LOGGER = Logger.getLogger(UserRepository.class.getName());
    private final DatabaseManager dbManager;

    public UserRepository() {
        this.dbManager = DatabaseManager.getInstance();
    }

    public UserRepository(DatabaseManager dbManager) {
        this.dbManager = dbManager;
    }

    public Optional<User> findByUsername(String username) {
        String sql = "SELECT student_id, email, username, password, full_name, class_name, role, is_active, created_at " +
                     "FROM users WHERE username = ?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRowToUser(rs));
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Error finding user by username: " + username, e);
            throw new DatabaseException("Lỗi truy vấn người dùng theo tên đăng nhập", e);
        }
        return Optional.empty();
    }

    public Optional<User> findByStudentId(String studentId) {
        String sql = "SELECT student_id, email, username, password, full_name, class_name, role, is_active, created_at " +
                     "FROM users WHERE student_id = ?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRowToUser(rs));
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Error finding user by studentId: " + studentId, e);
            throw new DatabaseException("Lỗi truy vấn người dùng theo MSSV", e);
        }
        return Optional.empty();
    }

    /**
     * Locks and loads the user row within an existing transaction connection.
     * Serializes concurrent registration/cancellation calls from the same student.
     */
    public Optional<User> findByStudentIdForUpdate(Connection conn, String studentId) throws SQLException {
        String sql = "SELECT student_id, email, username, password, full_name, class_name, role, is_active, created_at " +
                     "FROM users WHERE student_id = ? FOR UPDATE";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRowToUser(rs));
                }
            }
        }
        return Optional.empty();
    }

    public Optional<User> findByIdentifier(String identifier) {
        String sql = "SELECT student_id, email, username, password, full_name, class_name, role, is_active, created_at " +
                     "FROM users WHERE student_id = ? OR username = ? OR email = ?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, identifier);
            ps.setString(2, identifier);
            ps.setString(3, identifier);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRowToUser(rs));
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Error finding user by identifier: " + identifier, e);
            throw new DatabaseException("Lỗi tìm kiếm người dùng theo định danh", e);
        }
        return Optional.empty();
    }

    public List<User> findAll() {
        String sql = "SELECT student_id, email, username, full_name, class_name, role, is_active, created_at " +
                     "FROM users ORDER BY role ASC, student_id ASC";
        List<User> list = new ArrayList<>();
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Timestamp ts = rs.getTimestamp("created_at");
                list.add(new User(
                        rs.getString("student_id"),
                        rs.getString("email"),
                        rs.getString("username"),
                        null,
                        rs.getString("full_name"),
                        rs.getString("class_name"),
                        Role.fromString(rs.getString("role")),
                        rs.getBoolean("is_active"),
                        ts != null ? ts.toLocalDateTime() : null
                ));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Error listing all users", e);
            throw new DatabaseException("Lỗi truy vấn danh sách người dùng", e);
        }
        return list;
    }

    public boolean updateIsActive(String studentId, boolean isActive) {
        String sql = "UPDATE users SET is_active = ? WHERE student_id = ?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBoolean(1, isActive);
            ps.setString(2, studentId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            // Backward compatibility if existing PostgreSQL table uses SMALLINT for is_active
            if ("42804".equals(e.getSQLState())) {
                try (Connection conn = dbManager.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setInt(1, isActive ? 1 : 0);
                    ps.setString(2, studentId);
                    return ps.executeUpdate() > 0;
                } catch (SQLException ex2) {
                    LOGGER.log(Level.SEVERE, "Error updating user active status (smallint fallback): " + studentId, ex2);
                    throw new DatabaseException("Lỗi cập nhật trạng thái tài khoản", ex2);
                }
            }
            LOGGER.log(Level.SEVERE, "Error updating user active status: " + studentId, e);
            throw new DatabaseException("Lỗi cập nhật trạng thái tài khoản", e);
        }
    }

    public boolean updatePassword(String studentId, String hashedPassword) {
        String sql = "UPDATE users SET password = ? WHERE student_id = ?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, hashedPassword);
            ps.setString(2, studentId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Error updating password for user: " + studentId, e);
            throw new DatabaseException("Lỗi cập nhật mật khẩu người dùng", e);
        }
    }

    private User mapRowToUser(ResultSet rs) throws SQLException {
        Timestamp ts = rs.getTimestamp("created_at");
        return new User(
                rs.getString("student_id"),
                rs.getString("email"),
                rs.getString("username"),
                rs.getString("password"),
                rs.getString("full_name"),
                rs.getString("class_name"),
                Role.fromString(rs.getString("role")),
                rs.getBoolean("is_active"),
                ts != null ? ts.toLocalDateTime() : null
        );
    }
}
