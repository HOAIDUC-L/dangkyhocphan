package com.course.server.rmi;

import com.course.common.dto.AnnouncementDto;
import com.course.common.dto.ClientSessionDto;
import com.course.common.dto.OperationResultDto;
import com.course.common.dto.ServerStatusDto;
import com.course.common.model.Course;
import com.course.common.model.Role;
import com.course.common.model.SessionLog;
import com.course.common.model.User;
import com.course.common.protocol.ErrorCode;
import com.course.common.protocol.Response;
import com.course.common.rmi.AdminRemoteService;
import com.course.server.repository.UserRepository;
import com.course.server.service.AdminService;
import org.mindrot.jbcrypt.BCrypt;

import java.rmi.RemoteException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * RMI implementation for Remote Administration (PA1 Hybrid Architecture).
 * All privileged operations require a valid admin token obtained from authenticateAdmin().
 */
public class AdminRemoteServiceImpl implements AdminRemoteService {
    private static final Logger LOGGER = Logger.getLogger(AdminRemoteServiceImpl.class.getName());
    private static final long TOKEN_TTL_MS = 2 * 60 * 60 * 1000L; // 2 hours

    private final AdminService adminService;
    private final UserRepository userRepository;
    private final Map<String, TokenEntry> activeTokens = new ConcurrentHashMap<>();

    public AdminRemoteServiceImpl(AdminService adminService, UserRepository userRepository) {
        this.adminService = adminService;
        this.userRepository = userRepository;
    }

    @Override
    public String authenticateAdmin(String username, String password) throws RemoteException {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new RemoteException("Thiếu tên đăng nhập hoặc mật khẩu quản trị.");
        }
        Optional<User> userOpt = userRepository.findByUsername(username.trim());
        if (userOpt.isEmpty()) {
            throw new RemoteException("Tài khoản quản trị không tồn tại hoặc sai mật khẩu.");
        }
        User user = userOpt.get();
        if (!BCrypt.checkpw(password, user.getPassword())) {
            throw new RemoteException("Tài khoản quản trị không tồn tại hoặc sai mật khẩu.");
        }
        if (!user.isActive()) {
            throw new RemoteException("Tài khoản quản trị đã bị vô hiệu hóa.");
        }
        if (user.getRole() != Role.ADMIN) {
            throw new RemoteException("Từ chối truy cập: Tài khoản không có quyền ADMIN.");
        }

        String token = UUID.randomUUID().toString();
        activeTokens.put(token, new TokenEntry(user.getStudentId(), user.getUsername(), Instant.now().plusMillis(TOKEN_TTL_MS)));
        LOGGER.info("Admin RMI session authenticated: " + user.getUsername());
        return token;
    }

    @Override
    public void logoutAdmin(String token) throws RemoteException {
        if (token != null) {
            activeTokens.remove(token);
        }
    }

    private void requireValidToken(String token) throws RemoteException {
        if (token == null || token.isBlank()) {
            throw new RemoteException("UNAUTHORIZED: Thiếu token xác thực RMI.");
        }
        TokenEntry entry = activeTokens.get(token);
        if (entry == null || Instant.now().isAfter(entry.expiresAt)) {
            activeTokens.remove(token);
            throw new RemoteException("UNAUTHORIZED: Phiên quản trị RMI không hợp lệ hoặc đã hết hạn.");
        }
    }

    @Override
    public ServerStatusDto getNodeStatus(String token) throws RemoteException {
        requireValidToken(token);
        return adminService.buildLocalServerStatus();
    }

    @Override
    public List<ServerStatusDto> getClusterStatuses(String token) throws RemoteException {
        requireValidToken(token);
        List<ServerStatusDto> list = new ArrayList<>();
        list.add(adminService.buildLocalServerStatus());
        list.addAll(ClusterPeerClient.getInstance().fetchPeerStatuses());
        return list;
    }

    @Override
    public List<ClientSessionDto> getClusterSessions(String token) throws RemoteException {
        requireValidToken(token);
        return adminService.getClusterSessions();
    }

    @Override
    public OperationResultDto kickClientAcrossCluster(String token, String sessionOrStudentId, String reason) throws RemoteException {
        requireValidToken(token);
        boolean kicked = adminService.kickClientAcrossCluster(sessionOrStudentId, reason);
        if (kicked) {
            return OperationResultDto.ok("Đã ngắt kết nối client trên cụm thành công.");
        }
        return OperationResultDto.fail(ErrorCode.INVALID_REQUEST, "Client không trực tuyến trên node nào trong cụm.");
    }

    @Override
    public OperationResultDto blockOrUnblockUser(String token, String identifier, boolean blocked) throws RemoteException {
        requireValidToken(token);
        Response res = adminService.blockUser(new com.course.common.dto.BlockUserRequestDto(identifier, blocked), null);
        return new OperationResultDto(res.isSuccess(), res.getMessage(), res.getErrorCode());
    }

    @Override
    public List<User> getAllUsers(String token) throws RemoteException {
        requireValidToken(token);
        return adminService.getAllUsersList();
    }

    @Override
    public List<Course> getAllCourses(String token) throws RemoteException {
        requireValidToken(token);
        return adminService.getAllCoursesList();
    }

    @Override
    public OperationResultDto createCourse(String token, Course course) throws RemoteException {
        requireValidToken(token);
        return adminService.createCourseResult(course);
    }

    @Override
    public OperationResultDto updateCourse(String token, Course course) throws RemoteException {
        requireValidToken(token);
        return adminService.updateCourseResult(course);
    }

    @Override
    public OperationResultDto deleteCourse(String token, String courseId) throws RemoteException {
        requireValidToken(token);
        return adminService.deleteCourseResult(courseId);
    }

    @Override
    public List<User> getEnrolledStudents(String token, String courseId) throws RemoteException {
        requireValidToken(token);
        return adminService.getEnrolledStudentsList(courseId);
    }

    @Override
    public OperationResultDto broadcastAnnouncement(String token, AnnouncementDto announcement) throws RemoteException {
        requireValidToken(token);
        Response res = adminService.broadcastAnnouncement(announcement, null);
        return new OperationResultDto(res.isSuccess(), res.getMessage(), res.getErrorCode());
    }

    @Override
    public boolean isRegistrationOpen(String token) throws RemoteException {
        requireValidToken(token);
        return adminService.isRegistrationOpen();
    }

    @Override
    public OperationResultDto setRegistrationOpen(String token, boolean open) throws RemoteException {
        requireValidToken(token);
        return adminService.setRegistrationOpenResult(open);
    }

    @Override
    public List<SessionLog> getRecentSessionLogs(String token, int limit) throws RemoteException {
        requireValidToken(token);
        return adminService.getRecentSessionLogs(limit);
    }

    private record TokenEntry(String adminId, String username, Instant expiresAt) {
    }
}
