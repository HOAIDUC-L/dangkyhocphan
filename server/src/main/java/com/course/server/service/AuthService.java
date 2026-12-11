package com.course.server.service;

import com.course.common.dto.ChangePasswordRequestDto;
import com.course.common.dto.LoginRequestDto;
import com.course.common.dto.LoginResponseDto;
import com.course.common.model.User;
import com.course.common.protocol.Action;
import com.course.common.protocol.ErrorCode;
import com.course.common.protocol.Response;
import com.course.server.network.ProtocolHandler;
import com.course.server.repository.SessionLogRepository;
import com.course.server.repository.UserRepository;
import com.course.server.rmi.ClusterPeerClient;
import com.course.server.session.ClientSession;
import com.course.server.session.SessionManager;
import org.mindrot.jbcrypt.BCrypt;

import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Service managing user authentication, BCrypt verification, password changes,
 * and cluster-wide single-session binding.
 */
public class AuthService implements ProtocolHandler.AuthDelegate {
    private static final Logger LOGGER = Logger.getLogger(AuthService.class.getName());

    private final UserRepository userRepository;
    private final SessionLogRepository sessionLogRepository;
    private final SessionManager sessionManager;

    public AuthService() {
        this.userRepository = new UserRepository();
        this.sessionLogRepository = new SessionLogRepository();
        this.sessionManager = SessionManager.getInstance();

        // Hook disconnect listener to log logout/disconnect/kick in DB
        this.sessionManager.setOnDisconnectListener(session -> {
            if (session.getLogId() != null) {
                sessionLogRepository.updateStatus(session.getLogId(), session.getStatus());
            }
        });
    }

    public AuthService(UserRepository userRepository, SessionLogRepository sessionLogRepository, SessionManager sessionManager) {
        this.userRepository = userRepository;
        this.sessionLogRepository = sessionLogRepository;
        this.sessionManager = sessionManager;
    }

    @Override
    public Response login(LoginRequestDto req, ClientSession session, String requestId) {
        if (req == null || req.getUsername() == null || req.getPassword() == null) {
            return Response.error(Action.LOGIN_RESPONSE, requestId, ErrorCode.INVALID_REQUEST, "Tên đăng nhập và mật khẩu không được để trống.");
        }

        String username = req.getUsername().trim();
        String plainPassword = req.getPassword();

        try {
            Optional<User> userOpt = userRepository.findByUsername(username);
            if (userOpt.isEmpty()) {
                LOGGER.info("Login failed: Unknown username " + username);
                return Response.error(Action.LOGIN_RESPONSE, requestId, ErrorCode.AUTH_FAILED, "Tài khoản hoặc mật khẩu không chính xác.");
            }

            User user = userOpt.get();

            if (!BCrypt.checkpw(plainPassword, user.getPassword())) {
                LOGGER.info("Login failed: Invalid password for user " + username);
                return Response.error(Action.LOGIN_RESPONSE, requestId, ErrorCode.AUTH_FAILED, "Tài khoản hoặc mật khẩu không chính xác.");
            }

            if (!user.isActive()) {
                LOGGER.warning("Login failed: Account disabled for user " + username);
                return Response.error(Action.LOGIN_RESPONSE, requestId, ErrorCode.ACCOUNT_DISABLED, "Tài khoản của bạn đã bị vô hiệu hóa hoặc bị khóa bởi quản trị viên.");
            }

            // Cross-node single-session check via Java RMI before local bind
            if (ClusterPeerClient.getInstance().isStudentOnlineOnAnyPeer(user.getStudentId())) {
                LOGGER.warning("Cross-node login rejected: Account " + user.getStudentId() + " already active on another node.");
                return Response.error(Action.LOGIN_RESPONSE, requestId, ErrorCode.ALREADY_LOGGED_IN,
                        "Tài khoản này hiện đang được đăng nhập trên một Server Node khác trong cụm.");
            }

            // Enforce local single-session policy
            boolean bound = sessionManager.bindUser(
                    user.getStudentId(),
                    user.getUsername(),
                    user.getEmail(),
                    user.getFullName(),
                    user.getRole(),
                    session.getSessionId()
            );

            if (!bound) {
                LOGGER.warning("Login rejected: Account " + user.getStudentId() + " already active in another session.");
                return Response.error(Action.LOGIN_RESPONSE, requestId, ErrorCode.ALREADY_LOGGED_IN, "Tài khoản này hiện đang được đăng nhập ở một thiết bị khác.");
            }

            if (req.getClientVersion() != null && !req.getClientVersion().isBlank()) {
                session.setClientVersion(req.getClientVersion());
            }

            Long logId = sessionLogRepository.createLog(user.getStudentId(), session.getClientIp(), session.getClientPort());
            session.setLogId(logId);

            LOGGER.info(String.format("Login successful: %s (%s, Role: %s)", user.getUsername(), user.getStudentId(), user.getRole()));

            LoginResponseDto responseDto = new LoginResponseDto(
                    user.getStudentId(),
                    user.getUsername(),
                    user.getFullName(),
                    user.getEmail(),
                    user.getClassName(),
                    user.getRole()
            );

            return Response.success(Action.LOGIN_RESPONSE, requestId, "Đăng nhập thành công.", responseDto);

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Unexpected error during login for user " + username, e);
            return Response.error(Action.LOGIN_RESPONSE, requestId, ErrorCode.SERVER_ERROR, "Lỗi máy chủ trong quá trình đăng nhập.");
        }
    }

    @Override
    public Response changePassword(String studentId, ChangePasswordRequestDto req, String requestId) {
        if (studentId == null || req == null || req.getOldPassword() == null || req.getNewPassword() == null) {
            return Response.error(Action.CHANGE_PASSWORD_RESPONSE, requestId, ErrorCode.INVALID_REQUEST, "Thiếu thông tin mật khẩu.");
        }
        String newPassword = req.getNewPassword();
        if (newPassword.length() < 6) {
            return Response.error(Action.CHANGE_PASSWORD_RESPONSE, requestId, ErrorCode.INVALID_PASSWORD,
                    "Mật khẩu mới phải có ít nhất 6 ký tự.");
        }

        try {
            Optional<User> userOpt = userRepository.findByStudentId(studentId);
            if (userOpt.isEmpty()) {
                return Response.error(Action.CHANGE_PASSWORD_RESPONSE, requestId, ErrorCode.AUTH_FAILED, "Không tìm thấy tài khoản.");
            }
            User user = userOpt.get();
            if (!BCrypt.checkpw(req.getOldPassword(), user.getPassword())) {
                return Response.error(Action.CHANGE_PASSWORD_RESPONSE, requestId, ErrorCode.INVALID_PASSWORD,
                        "Mật khẩu hiện tại không chính xác.");
            }

            String newHash = BCrypt.hashpw(newPassword, BCrypt.gensalt(12));
            boolean updated = userRepository.updatePassword(studentId, newHash);
            if (!updated) {
                return Response.error(Action.CHANGE_PASSWORD_RESPONSE, requestId, ErrorCode.DATABASE_ERROR,
                        "Không thể cập nhật mật khẩu mới.");
            }
            LOGGER.info("Password changed successfully for user " + studentId);
            return Response.success(Action.CHANGE_PASSWORD_RESPONSE, requestId, "Đổi mật khẩu thành công.");
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Error changing password for user " + studentId, e);
            return Response.error(Action.CHANGE_PASSWORD_RESPONSE, requestId, ErrorCode.SERVER_ERROR,
                    "Lỗi hệ thống khi đổi mật khẩu.");
        }
    }
}
