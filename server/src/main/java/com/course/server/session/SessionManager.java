package com.course.server.session;

import com.course.common.dto.ClientSessionDto;
import com.course.common.model.Role;
import com.course.common.protocol.Response;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thread-safe manager for all active client sessions on this Server Node.
 */
public class SessionManager {
    private static final Logger LOGGER = Logger.getLogger(SessionManager.class.getName());
    private static final SessionManager INSTANCE = new SessionManager();

    // Map of sessionId -> ClientSession
    private final Map<String, ClientSession> sessions = new ConcurrentHashMap<>();

    // Map of studentId -> sessionId for single-session enforcement
    private final Map<String, String> studentToSessionMap = new ConcurrentHashMap<>();

    // Disconnect listener callback
    private Consumer<ClientSession> onDisconnectListener;

    private SessionManager() {
    }

    public static SessionManager getInstance() {
        return INSTANCE;
    }

    public void setOnDisconnectListener(Consumer<ClientSession> listener) {
        this.onDisconnectListener = listener;
    }

    /**
     * Registers a newly connected client session (before authentication).
     */
    public void addSession(ClientSession session) {
        if (session != null) {
            sessions.put(session.getSessionId(), session);
            LOGGER.info(String.format("Session connected: %s from %s:%d (Total: %d)",
                    session.getSessionId(), session.getClientIp(), session.getClientPort(), sessions.size()));
        }
    }

    /**
     * Binds an authenticated student to their session.
     * Enforces single-session policy.
     *
     * @return true if successfully bound, false if account is already logged in.
     */
    public synchronized boolean bindUser(String studentId, String username, String email, String fullName, Role role, String sessionId) {
        if (studentId == null || sessionId == null) {
            return false;
        }

        // Single-session check: if student already has an active session
        String existingSessionId = studentToSessionMap.get(studentId);
        if (existingSessionId != null && !existingSessionId.equals(sessionId)) {
            ClientSession existingSession = sessions.get(existingSessionId);
            if (existingSession != null && existingSession.isOnline() && !existingSession.getSocket().isClosed()) {
                LOGGER.warning("Single-session violation: " + studentId + " is already logged in on session " + existingSessionId);
                return false;
            } else {
                studentToSessionMap.remove(studentId);
            }
        }

        ClientSession currentSession = sessions.get(sessionId);
        if (currentSession != null) {
            currentSession.setStudentId(studentId);
            currentSession.setUsername(username);
            currentSession.setEmail(email);
            currentSession.setFullName(fullName);
            currentSession.setRole(role);
            currentSession.setStatus("ONLINE");
            currentSession.setLogoutTime(null);
            currentSession.resetDisconnectNotifiedForLogin();
            studentToSessionMap.put(studentId, sessionId);
            LOGGER.info(String.format("Session %s authenticated as %s (%s, %s)", sessionId, studentId, username, role));
            return true;
        }
        return false;
    }

    /**
     * Unbinds user on explicit LOGOUT without closing socket.
     * Clears Role so subsequent requests on the same socket require re-authentication.
     */
    public synchronized void unbindUser(String sessionId) {
        ClientSession session = sessions.get(sessionId);
        if (session != null && session.getStudentId() != null) {
            String studentId = session.getStudentId();
            studentToSessionMap.remove(studentId, sessionId);
            LOGGER.info(String.format("Session %s logged out student %s", sessionId, studentId));
            session.setRole(null);
            session.setStatus("LOGOUT");
            session.setLogoutTime(LocalDateTime.now());
            notifyDisconnectListenerOnce(session);
        }
    }

    /**
     * Handles client disconnect/exit. Retains session in the session list
     * with status updated (e.g. DISCONNECTED) without overwriting terminal states like KICKED or LOGOUT.
     */
    public void removeSession(String sessionId) {
        disconnectSession(sessionId, "DISCONNECTED");
    }

    public synchronized void disconnectSession(String sessionId, String status) {
        if (sessionId == null) {
            return;
        }
        ClientSession session = sessions.get(sessionId);
        if (session != null) {
            String targetStatus = status != null ? status : "DISCONNECTED";
            String currentStatus = session.getStatus();

            // Preserve terminal status (KICKED / LOGOUT) if cleanup calls DISCONNECTED later
            boolean isCurrentlyOnline = "ONLINE".equalsIgnoreCase(currentStatus);
            boolean isSpecificTerminal = "KICKED".equalsIgnoreCase(targetStatus) || "LOGOUT".equalsIgnoreCase(targetStatus);
            if (isCurrentlyOnline || isSpecificTerminal) {
                session.setStatus(targetStatus);
                if (session.getLogoutTime() == null) {
                    session.setLogoutTime(LocalDateTime.now());
                }
            }

            if (session.getStudentId() != null) {
                studentToSessionMap.remove(session.getStudentId(), sessionId);
            }
            session.setRole(null);
            session.close();

            notifyDisconnectListenerOnce(session);

            LOGGER.info(String.format("Session %s disconnected (Status: %s, Total sessions: %d, Online: %d)",
                    sessionId, session.getStatus(), sessions.size(), getOnlineCount()));
        }
    }

    private void notifyDisconnectListenerOnce(ClientSession session) {
        if (onDisconnectListener != null && session.markDisconnectNotified()) {
            try {
                onDisconnectListener.accept(session);
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Error in disconnect listener callback", e);
            }
        }
    }

    public boolean deleteSession(String sessionId) {
        if (sessionId == null) {
            return false;
        }
        ClientSession removed = sessions.remove(sessionId);
        if (removed != null && removed.getStudentId() != null) {
            studentToSessionMap.remove(removed.getStudentId(), sessionId);
        }
        return removed != null;
    }

    public void removeDisconnectedSessions() {
        sessions.entrySet().removeIf(entry -> !entry.getValue().isOnline());
    }

    public ClientSession getSession(String sessionId) {
        return sessionId != null ? sessions.get(sessionId) : null;
    }

    public ClientSession getSessionByStudentId(String studentId) {
        if (studentId == null) {
            return null;
        }
        String sessionId = studentToSessionMap.get(studentId);
        return sessionId != null ? sessions.get(sessionId) : null;
    }

    public boolean isStudentOnline(String studentId) {
        if (studentId == null) {
            return false;
        }
        String sessionId = studentToSessionMap.get(studentId);
        if (sessionId == null) {
            return false;
        }
        ClientSession session = sessions.get(sessionId);
        return session != null && session.isOnline();
    }

    public List<ClientSession> getAllSessions() {
        return new ArrayList<>(sessions.values());
    }

    public List<ClientSession> getActiveSessions() {
        List<ClientSession> active = new ArrayList<>();
        for (ClientSession session : sessions.values()) {
            if (session.isOnline()) {
                active.add(session);
            }
        }
        return active;
    }

    public List<ClientSessionDto> getAllSessionDtos() {
        List<ClientSessionDto> list = new ArrayList<>();
        for (ClientSession session : sessions.values()) {
            list.add(session.toDto());
        }
        return list;
    }

    public int getOnlineCount() {
        int count = 0;
        for (ClientSession session : sessions.values()) {
            if (session.isOnline()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Kicks a student by studentId or sessionId with FORCE_LOGOUT notification.
     * Marks status as KICKED before closing the socket so cleanup preserves KICKED status.
     */
    public boolean kickSession(String identifier, String reason) {
        if (identifier == null || identifier.isBlank()) {
            return false;
        }
        ClientSession target = null;
        if (sessions.containsKey(identifier)) {
            target = sessions.get(identifier);
        } else if (studentToSessionMap.containsKey(identifier)) {
            target = sessions.get(studentToSessionMap.get(identifier));
        }

        if (target != null && target.isOnline()) {
            String message = (reason != null && !reason.isBlank()) ? reason : "Bạn đã bị quản trị viên ngắt kết nối khỏi hệ thống.";
            LOGGER.info("Admin kicking session " + target.getSessionId() + " (User: " + target.getStudentId() + ")");
            target.sendResponse(Response.forceLogout(message));
            disconnectSession(target.getSessionId(), "KICKED");
            return true;
        }
        return false;
    }

    /**
     * Broadcasts a response to all online clients.
     */
    public void broadcast(Response response) {
        if (response == null) {
            return;
        }
        for (ClientSession session : sessions.values()) {
            if (session.isOnline()) {
                session.sendResponse(response);
            }
        }
    }

    /**
     * Broadcasts a response to all online clients except the specified sessionId.
     */
    public void broadcastExcept(String exceptSessionId, Response response) {
        if (response == null) {
            return;
        }
        for (ClientSession session : sessions.values()) {
            if (session.isOnline() && !session.getSessionId().equals(exceptSessionId)) {
                session.sendResponse(response);
            }
        }
    }

    /**
     * Broadcasts a response only to clients with a specific role.
     */
    public void broadcastToRole(Role role, Response response) {
        if (response == null || role == null) {
            return;
        }
        for (ClientSession session : sessions.values()) {
            if (session.isOnline() && role.equals(session.getRole())) {
                session.sendResponse(response);
            }
        }
    }

    /**
     * Disconnects all clients gracefully (e.g. during server shutdown).
     */
    public void closeAllSessions() {
        LOGGER.info("Closing all client sessions for server shutdown...");
        Response shutdownMsg = Response.forceLogout("Máy chủ đang dừng hoạt động để bảo trì.");
        for (ClientSession session : sessions.values()) {
            if (session.isOnline()) {
                session.sendResponse(shutdownMsg);
                session.setStatus("DISCONNECTED");
                session.setLogoutTime(LocalDateTime.now());
                session.setRole(null);
                session.close();
            }
        }
        studentToSessionMap.clear();
    }

    public void clearAll() {
        closeAllSessions();
        sessions.clear();
    }
}
