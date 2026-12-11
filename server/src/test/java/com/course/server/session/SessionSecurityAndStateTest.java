package com.course.server.session;

import com.course.common.model.Role;
import com.course.common.protocol.Action;
import com.course.common.protocol.ErrorCode;
import com.course.common.protocol.Request;
import com.course.common.protocol.Response;
import com.course.server.network.ProtocolHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.Socket;

import static org.junit.jupiter.api.Assertions.*;

class SessionSecurityAndStateTest {

    private SessionManager sessionManager;

    @BeforeEach
    void setUp() {
        sessionManager = SessionManager.getInstance();
        sessionManager.clearAll();
    }

    @Test
    @DisplayName("After LOGOUT, ProtocolHandler must reject subsequent requests with NOT_AUTHENTICATED")
    void testLogoutClearsRoleAndBlocksSubsequentActions() {
        Socket socket = new Socket();
        ClientSession session = new ClientSession("SESS-SEC-1", socket, new PrintWriter(new StringWriter()));
        sessionManager.addSession(session);
        assertTrue(sessionManager.bindUser("SV001", "sv01", "sv01@ptit.edu.vn", "Student 1", Role.STUDENT, "SESS-SEC-1"));

        Response logoutResp = ProtocolHandler.getInstance().handle(session, Request.of(Action.LOGOUT, null));
        assertTrue(logoutResp.isSuccess());
        assertNull(session.getRole(), "Role must be cleared on logout");
        assertEquals("LOGOUT", session.getStatus());

        Response afterLogout = ProtocolHandler.getInstance().handle(session, Request.of(Action.GET_COURSES, null));
        assertFalse(afterLogout.isSuccess());
        assertEquals(ErrorCode.NOT_AUTHENTICATED, afterLogout.getErrorCode());
    }

    @Test
    @DisplayName("Terminal statuses KICKED and LOGOUT must not be overwritten by DISCONNECTED on socket cleanup")
    void testTerminalStatusPreservedOnCleanup() {
        Socket socket1 = new Socket();
        ClientSession kickedSession = new ClientSession("SESS-KICK", socket1, new PrintWriter(new StringWriter()));
        sessionManager.addSession(kickedSession);
        sessionManager.bindUser("SV001", "sv01", "sv01@ptit.edu.vn", "Student 1", Role.STUDENT, "SESS-KICK");

        assertTrue(sessionManager.kickSession("SESS-KICK", "Kicked by admin"));
        assertEquals("KICKED", kickedSession.getStatus());

        // Simulate ClientHandler.finally cleanup calling removeSession -> DISCONNECTED
        sessionManager.removeSession("SESS-KICK");
        assertEquals("KICKED", kickedSession.getStatus(), "KICKED status must be preserved");

        Socket socket2 = new Socket();
        ClientSession logoutSession = new ClientSession("SESS-OUT", socket2, new PrintWriter(new StringWriter()));
        sessionManager.addSession(logoutSession);
        sessionManager.bindUser("SV002", "sv02", "sv02@ptit.edu.vn", "Student 2", Role.STUDENT, "SESS-OUT");

        sessionManager.unbindUser("SESS-OUT");
        assertEquals("LOGOUT", logoutSession.getStatus());

        sessionManager.removeSession("SESS-OUT");
        assertEquals("LOGOUT", logoutSession.getStatus(), "LOGOUT status must be preserved");
    }
}
