package com.course.server.service;

import com.course.common.dto.*;
import com.course.common.model.Course;
import com.course.common.model.SessionLog;
import com.course.common.model.User;
import com.course.common.protocol.Action;
import com.course.common.protocol.ErrorCode;
import com.course.common.protocol.Response;
import com.course.common.util.JsonUtil;
import com.course.server.config.ServerConfig;
import com.course.server.database.DatabaseManager;
import com.course.server.network.PostgresNotificationListener;
import com.course.server.network.ProtocolHandler;
import com.course.server.network.TcpServer;
import com.course.server.repository.CourseRepository;
import com.course.server.repository.EnrollmentRepository;
import com.course.server.repository.SessionLogRepository;
import com.course.server.repository.SettingsRepository;
import com.course.server.repository.UserRepository;
import com.course.server.rmi.ClusterPeerClient;
import com.course.server.rmi.RmiServerManager;
import com.course.server.session.SessionManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Service providing administrative functions across the node and cluster
 * (account locking, cross-node kick, course CRUD, registration window control, telemetry).
 */
public class AdminService implements ProtocolHandler.AdminDelegate {
    private static final Logger LOGGER = Logger.getLogger(AdminService.class.getName());

    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final SessionLogRepository sessionLogRepository;
    private final SettingsRepository settingsRepository;
    private final SessionManager sessionManager;
    private TcpServer tcpServer;

    public AdminService() {
        this.userRepository = new UserRepository();
        this.courseRepository = new CourseRepository();
        this.enrollmentRepository = new EnrollmentRepository();
        this.sessionLogRepository = new SessionLogRepository();
        this.settingsRepository = new SettingsRepository();
        this.sessionManager = SessionManager.getInstance();
    }

    public AdminService(UserRepository userRepository, SessionManager sessionManager) {
        this.userRepository = userRepository;
        this.courseRepository = new CourseRepository();
        this.enrollmentRepository = new EnrollmentRepository();
        this.sessionLogRepository = new SessionLogRepository();
        this.settingsRepository = new SettingsRepository();
        this.sessionManager = sessionManager;
    }

    public void setTcpServer(TcpServer tcpServer) {
        this.tcpServer = tcpServer;
    }

    @Override
    public Response blockUser(BlockUserRequestDto req, String requestId) {
        String identifier = req.getIdentifier();
        boolean block = req.isBlocked();

        try {
            Optional<User> userOpt = userRepository.findByIdentifier(identifier);
            if (userOpt.isEmpty()) {
                return Response.error(Action.BLOCK_USER_RESPONSE, requestId, ErrorCode.INVALID_REQUEST,
                        "Không tìm thấy người dùng với định danh: " + identifier);
            }

            User user = userOpt.get();
            boolean newActiveState = !block;
            boolean updated = userRepository.updateIsActive(user.getStudentId(), newActiveState);

            if (!updated) {
                return Response.error(Action.BLOCK_USER_RESPONSE, requestId, ErrorCode.DATABASE_ERROR,
                        "Không thể cập nhật trạng thái tài khoản người dùng.");
            }

            // If blocking user, kick locally AND across peer nodes (RMI + PG NOTIFY)
            if (block) {
                String kickMsg = "Tài khoản của bạn đã bị khóa bởi quản trị viên hệ thống.";
                if (sessionManager.isStudentOnline(user.getStudentId())) {
                    LOGGER.info("User " + user.getStudentId() + " is online locally. Forcing logout due to account block.");
                    sessionManager.kickSession(user.getStudentId(), kickMsg);
                }
                ClusterPeerClient.getInstance().kickOnPeers(user.getStudentId(), kickMsg);
                publishSessionControlEvent("BLOCK", user.getStudentId(), kickMsg, true);
            }

            String actionText = block ? "Khóa tài khoản" : "Mở khóa tài khoản";
            LOGGER.info(String.format("Admin executed %s for student %s (%s)", actionText, user.getStudentId(), user.getUsername()));
            return Response.success(Action.BLOCK_USER_RESPONSE, requestId, actionText + " thành công cho " + user.getFullName());

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to block/unblock user: " + identifier, e);
            return Response.error(Action.BLOCK_USER_RESPONSE, requestId, ErrorCode.SERVER_ERROR, "Lỗi máy chủ khi thay đổi trạng thái tài khoản.");
        }
    }

    @Override
    public Response getServerStatus(String requestId) {
        try {
            ServerStatusDto dto = buildLocalServerStatus();
            return Response.success(Action.SERVER_STATUS_RESPONSE, requestId, "Trạng thái máy chủ", dto);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to get server status", e);
            return Response.error(Action.SERVER_STATUS_RESPONSE, requestId, ErrorCode.SERVER_ERROR, "Không thể lấy trạng thái máy chủ.");
        }
    }

    public ServerStatusDto buildLocalServerStatus() {
        ServerConfig config = ServerConfig.getInstance();
        boolean running = tcpServer != null && tcpServer.isRunning();
        int port = tcpServer != null ? tcpServer.getPort() : config.getServerPort();
        int online = sessionManager.getOnlineCount();
        int max = config.getServerMaxClients();
        LocalDateTime started = tcpServer != null ? tcpServer.getStartedAt() : LocalDateTime.now();
        boolean rmiRunning = RmiServerManager.getInstance().isRunning();
        int rmiPort = RmiServerManager.getInstance().isRunning() ? RmiServerManager.getInstance().getRunningPort() : config.getRmiPort();
        boolean pgSync = PostgresNotificationListener.getInstance().isListening();
        boolean regOpen = settingsRepository.isRegistrationOpen();
        return new ServerStatusDto(running, port, online, max, started,
                config.getNodeName(), rmiPort, rmiRunning, pgSync, regOpen);
    }

    @Override
    public Response broadcastAnnouncement(AnnouncementDto dto, String requestId) {
        if (dto == null || dto.getTitle() == null || dto.getTitle().isBlank()) {
            return Response.error(Action.ADMIN_BROADCAST_ANNOUNCEMENT_RESPONSE, requestId,
                    ErrorCode.INVALID_REQUEST, "Tiêu đề thông báo không được để trống.");
        }

        try {
            String payload = JsonUtil.toJson(dto);
            try (Connection conn = DatabaseManager.getInstance().getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT pg_notify('announcement_channel', ?)")) {
                ps.setString(1, payload);
                ps.execute();
            }

            if (!PostgresNotificationListener.getInstance().isListening()) {
                BroadcastService.getInstance().notifyAnnouncementLocal(dto);
            }

            LOGGER.info(String.format("Admin successfully broadcasted announcement: [%s] %s", dto.getLevel(), dto.getTitle()));
            return Response.success(Action.ADMIN_BROADCAST_ANNOUNCEMENT_RESPONSE, requestId, "Phát thông báo toàn trường thành công.");
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error executing pg_notify for announcement, falling back to local broadcast", e);
            BroadcastService.getInstance().notifyAnnouncementLocal(dto);
            return Response.success(Action.ADMIN_BROADCAST_ANNOUNCEMENT_RESPONSE, requestId, "Đã phát thông báo trên máy chủ hiện tại.");
        }
    }

    @Override
    public Response kickClient(KickClientRequestDto req, String requestId) {
        String targetId = req.getStudentId() != null ? req.getStudentId() : req.getSessionId();
        boolean kicked = kickClientAcrossCluster(targetId, req.getReason());
        if (kicked) {
            return Response.success(Action.KICK_CLIENT_RESPONSE, requestId, "Đã ngắt kết nối client thành công.");
        }
        return Response.error(Action.KICK_CLIENT_RESPONSE, requestId, ErrorCode.INVALID_REQUEST, "Client không còn trực tuyến hoặc không tồn tại.");
    }

    public boolean kickClientAcrossCluster(String identifier, String reason) {
        if (identifier == null || identifier.isBlank()) {
            return false;
        }
        String effectiveReason = (reason != null && !reason.isBlank())
                ? reason
                : "Bạn đã bị quản trị viên ngắt kết nối khỏi hệ thống.";
        boolean kickedLocal = sessionManager.kickSession(identifier, effectiveReason);
        boolean kickedPeer = ClusterPeerClient.getInstance().kickOnPeers(identifier, effectiveReason);
        if (!kickedLocal && !kickedPeer) {
            publishSessionControlEvent("KICK", identifier, effectiveReason, true);
        }
        return kickedLocal || kickedPeer;
    }

    @Override
    public Response getOnlineClients(String requestId) {
        List<ClientSessionDto> all = getClusterSessions();
        return Response.success(Action.GET_ONLINE_CLIENTS_RESPONSE, requestId, "Danh sách phiên toàn cụm", all);
    }

    public List<ClientSessionDto> getClusterSessions() {
        List<ClientSessionDto> combined = new ArrayList<>(sessionManager.getAllSessionDtos());
        combined.addAll(ClusterPeerClient.getInstance().fetchPeerSessions());
        return combined;
    }

    @Override
    public Response getAllUsers(String requestId) {
        try {
            List<User> users = getAllUsersList();
            return Response.success(Action.ADMIN_GET_USERS_RESPONSE, requestId, "Danh sách tài khoản", users);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to get all users", e);
            return Response.error(Action.ADMIN_GET_USERS_RESPONSE, requestId, ErrorCode.DATABASE_ERROR, "Lỗi truy vấn danh sách tài khoản.");
        }
    }

    public List<User> getAllUsersList() {
        List<User> users = userRepository.findAll();
        for (User u : users) {
            u.setPassword(null);
        }
        return users;
    }

    @Override
    public Response createCourse(Course course, String requestId) {
        OperationResultDto res = createCourseResult(course);
        if (res.isSuccess()) {
            return Response.success(Action.ADMIN_CREATE_COURSE_RESPONSE, requestId, res.getMessage(), course);
        }
        return Response.error(Action.ADMIN_CREATE_COURSE_RESPONSE, requestId, res.getErrorCode(), res.getMessage());
    }

    public OperationResultDto createCourseResult(Course course) {
        String validationError = validateCourse(course, true);
        if (validationError != null) {
            return OperationResultDto.fail(ErrorCode.INVALID_REQUEST, validationError);
        }
        try {
            if (courseRepository.findById(course.getCourseId().trim()).isPresent()) {
                return OperationResultDto.fail(ErrorCode.INVALID_REQUEST, "Mã lớp học phần đã tồn tại: " + course.getCourseId());
            }
            course.setCourseId(course.getCourseId().trim());
            course.setSubjectCode(course.getSubjectCode().trim().toUpperCase());
            if (course.getRemainingSlots() <= 0 || course.getRemainingSlots() > course.getMaxSlots()) {
                course.setRemainingSlots(course.getMaxSlots());
            }
            boolean ok = courseRepository.insert(course);
            if (!ok) {
                return OperationResultDto.fail(ErrorCode.DATABASE_ERROR, "Không thể thêm lớp học phần.");
            }
            notifyCourseChannel(course.getCourseId(), course.getRemainingSlots());
            return OperationResultDto.ok("Thêm lớp học phần thành công: " + course.getCourseId());
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Error creating course", e);
            return OperationResultDto.fail(ErrorCode.DATABASE_ERROR, "Lỗi khi thêm lớp học phần: " + e.getMessage());
        }
    }

    @Override
    public Response updateCourse(Course course, String requestId) {
        OperationResultDto res = updateCourseResult(course);
        if (res.isSuccess()) {
            return Response.success(Action.ADMIN_UPDATE_COURSE_RESPONSE, requestId, res.getMessage(), course);
        }
        return Response.error(Action.ADMIN_UPDATE_COURSE_RESPONSE, requestId, res.getErrorCode(), res.getMessage());
    }

    public OperationResultDto updateCourseResult(Course course) {
        String validationError = validateCourse(course, false);
        if (validationError != null) {
            return OperationResultDto.fail(ErrorCode.INVALID_REQUEST, validationError);
        }
        try {
            Optional<Course> existingOpt = courseRepository.findById(course.getCourseId().trim());
            if (existingOpt.isEmpty()) {
                return OperationResultDto.fail(ErrorCode.COURSE_NOT_FOUND, "Không tìm thấy lớp học phần: " + course.getCourseId());
            }
            course.setCourseId(course.getCourseId().trim());
            course.setSubjectCode(course.getSubjectCode().trim().toUpperCase());
            if (course.getRemainingSlots() > course.getMaxSlots()) {
                course.setRemainingSlots(course.getMaxSlots());
            }
            boolean ok = courseRepository.update(course);
            if (!ok) {
                return OperationResultDto.fail(ErrorCode.DATABASE_ERROR, "Không thể cập nhật lớp học phần.");
            }
            notifyCourseChannel(course.getCourseId(), course.getRemainingSlots());
            return OperationResultDto.ok("Cập nhật lớp học phần thành công: " + course.getCourseId());
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Error updating course", e);
            return OperationResultDto.fail(ErrorCode.DATABASE_ERROR, "Lỗi khi cập nhật lớp học phần: " + e.getMessage());
        }
    }

    @Override
    public Response deleteCourse(String courseId, String requestId) {
        OperationResultDto res = deleteCourseResult(courseId);
        if (res.isSuccess()) {
            return Response.success(Action.ADMIN_DELETE_COURSE_RESPONSE, requestId, res.getMessage());
        }
        return Response.error(Action.ADMIN_DELETE_COURSE_RESPONSE, requestId, res.getErrorCode(), res.getMessage());
    }

    public OperationResultDto deleteCourseResult(String courseId) {
        if (courseId == null || courseId.isBlank()) {
            return OperationResultDto.fail(ErrorCode.INVALID_REQUEST, "Mã lớp học phần không được để trống.");
        }
        try (Connection conn = DatabaseManager.getInstance().getConnection()) {
            int enrolledCount = enrollmentRepository.countByCourseId(conn, courseId.trim());
            if (enrolledCount > 0) {
                return OperationResultDto.fail(ErrorCode.COURSE_HAS_ENROLLMENTS,
                        "Không thể xóa lớp " + courseId + " vì đang có " + enrolledCount + " sinh viên đăng ký.");
            }
            boolean ok = courseRepository.delete(courseId.trim());
            if (!ok) {
                return OperationResultDto.fail(ErrorCode.COURSE_NOT_FOUND, "Không tìm thấy lớp học phần: " + courseId);
            }
            return OperationResultDto.ok("Đã xóa lớp học phần: " + courseId);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Error deleting course: " + courseId, e);
            return OperationResultDto.fail(ErrorCode.DATABASE_ERROR, "Lỗi khi xóa lớp học phần: " + e.getMessage());
        }
    }

    @Override
    public Response getCourseStudents(String courseId, String requestId) {
        try {
            List<User> students = getEnrolledStudentsList(courseId);
            return Response.success(Action.ADMIN_GET_COURSE_STUDENTS_RESPONSE, requestId,
                    "Danh sách sinh viên lớp " + courseId, students);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Error getting enrolled students for " + courseId, e);
            return Response.error(Action.ADMIN_GET_COURSE_STUDENTS_RESPONSE, requestId, ErrorCode.DATABASE_ERROR,
                    "Lỗi truy vấn danh sách sinh viên của lớp.");
        }
    }

    public List<User> getEnrolledStudentsList(String courseId) {
        List<User> list = courseRepository.findEnrolledStudents(courseId);
        for (User u : list) {
            u.setPassword(null);
        }
        return list;
    }

    @Override
    public Response getRegistrationStatus(String requestId) {
        boolean open = isRegistrationOpen();
        String msg = open ? "Hệ thống đang mở đợt đăng ký học phần." : "Hệ thống hiện đang đóng đợt đăng ký học phần.";
        return Response.success(Action.GET_REGISTRATION_STATUS_RESPONSE, requestId, msg, new RegistrationStatusDto(open, msg));
    }

    @Override
    public Response setRegistrationStatus(boolean open, String requestId) {
        OperationResultDto res = setRegistrationOpenResult(open);
        if (res.isSuccess()) {
            return Response.success(Action.ADMIN_SET_REGISTRATION_STATUS_RESPONSE, requestId, res.getMessage(),
                    new RegistrationStatusDto(open, res.getMessage()));
        }
        return Response.error(Action.ADMIN_SET_REGISTRATION_STATUS_RESPONSE, requestId, res.getErrorCode(), res.getMessage());
    }

    public boolean isRegistrationOpen() {
        return settingsRepository.isRegistrationOpen();
    }

    public OperationResultDto setRegistrationOpenResult(boolean open) {
        boolean saved = settingsRepository.setRegistrationOpen(open);
        if (!saved) {
            return OperationResultDto.fail(ErrorCode.DATABASE_ERROR, "Không thể lưu trạng thái đợt đăng ký vào CSDL.");
        }
        String msg = open ? "Quản trị viên đã MỞ đợt đăng ký học phần." : "Quản trị viên đã ĐÓNG đợt đăng ký học phần.";
        publishSessionControlEvent("REGISTRATION_STATUS", null, msg, open);
        if (!PostgresNotificationListener.getInstance().isListening()) {
            BroadcastService.getInstance().notifyRegistrationStatusLocal(open, msg);
        }
        LOGGER.info(msg);
        return OperationResultDto.ok(msg);
    }

    public List<Course> getAllCoursesList() {
        return courseRepository.findAll();
    }

    public List<SessionLog> getRecentSessionLogs(int limit) {
        return sessionLogRepository.findRecent(limit);
    }

    private String validateCourse(Course c, boolean isCreate) {
        if (c == null || c.getCourseId() == null || c.getCourseId().isBlank()) {
            return "Mã lớp học phần không được để trống.";
        }
        if (c.getSubjectCode() == null || c.getSubjectCode().isBlank()) {
            return "Mã môn học không được để trống.";
        }
        if (c.getCourseName() == null || c.getCourseName().isBlank()) {
            return "Tên học phần không được để trống.";
        }
        if (c.getLecturerName() == null || c.getLecturerName().isBlank()) {
            return "Tên giảng viên không được để trống.";
        }
        if (c.getDayOfWeek() < 2 || c.getDayOfWeek() > 8) {
            return "Thứ trong tuần phải từ 2 đến 8 (Chủ Nhật).";
        }
        if (c.getStartPeriod() < 1 || c.getStartPeriod() > 10 || c.getEndPeriod() < c.getStartPeriod() || c.getEndPeriod() > 10) {
            return "Tiết học không hợp lệ (1 đến 10, tiết BĐ <= tiết KT).";
        }
        if (c.getMaxSlots() <= 0) {
            return "Tổng số slot tối đa phải > 0.";
        }
        if (!isCreate && (c.getRemainingSlots() < 0 || c.getRemainingSlots() > c.getMaxSlots())) {
            return "Số slot còn lại phải từ 0 đến " + c.getMaxSlots();
        }
        if (c.getCredits() < 1 || c.getCredits() > 10) {
            return "Số tín chỉ phải từ 1 đến 10.";
        }
        return null;
    }

    private void notifyCourseChannel(String courseId, int remainingSlots) {
        try {
            String payload = JsonUtil.toJson(new CourseUpdatedPushDto(courseId, remainingSlots));
            try (Connection conn = DatabaseManager.getInstance().getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT pg_notify('course_channel', ?)")) {
                ps.setString(1, payload);
                ps.execute();
            }
            if (!PostgresNotificationListener.getInstance().isListening()) {
                BroadcastService.getInstance().notifyCourseUpdatedLocal(courseId, remainingSlots);
            }
        } catch (Exception e) {
            BroadcastService.getInstance().notifyCourseUpdatedLocal(courseId, remainingSlots);
        }
    }

    private void publishSessionControlEvent(String eventType, String targetId, String reason, boolean flagValue) {
        try {
            SessionControlEventDto event = new SessionControlEventDto(
                    eventType, targetId, reason, flagValue, ServerConfig.getInstance().getNodeName());
            String payload = JsonUtil.toJson(event);
            try (Connection conn = DatabaseManager.getInstance().getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT pg_notify('session_control_channel', ?)")) {
                ps.setString(1, payload);
                ps.execute();
            }
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Could not publish session_control_channel event: " + e.getMessage());
        }
    }
}
