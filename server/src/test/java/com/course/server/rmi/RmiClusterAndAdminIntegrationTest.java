package com.course.server.rmi;

import com.course.common.constants.AppConstants;
import com.course.common.dto.ClientSessionDto;
import com.course.common.dto.ServerStatusDto;
import com.course.common.model.Role;
import com.course.common.model.User;
import com.course.common.rmi.AdminRemoteService;
import com.course.common.rmi.ClusterNodeRemoteService;
import com.course.server.repository.UserRepository;
import com.course.server.service.AdminService;
import com.course.server.session.ClientSession;
import com.course.server.session.SessionManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class RmiClusterAndAdminIntegrationTest {

    private int findFreePort() throws Exception {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    @Test
    @DisplayName("Two Java RMI nodes communicate cluster sessions/kicks and enforce admin token security")
    void testRmiClusterAndAdminRemoteServices() throws Exception {
        int rmiPort1 = findFreePort();
        int rmiPort2 = findFreePort();

        SessionManager sessionManager = SessionManager.getInstance();
        sessionManager.clearAll();

        String adminHash = BCrypt.hashpw("admin123", BCrypt.gensalt(4));
        String studentHash = BCrypt.hashpw("123456", BCrypt.gensalt(4));
        UserRepository stubUserRepo = new UserRepository(null) {
            @Override
            public Optional<User> findByUsername(String username) {
                if ("admin".equals(username)) {
                    return Optional.of(new User("ADMIN01", "admin@test.local", "admin", adminHash,
                            "Admin Test", null, Role.ADMIN, true, LocalDateTime.now()));
                }
                if ("sv01".equals(username)) {
                    return Optional.of(new User("SV001", "sv01@test.local", "sv01", studentHash,
                            "Student Test", "D21", Role.STUDENT, true, LocalDateTime.now()));
                }
                return Optional.empty();
            }
        };

        AdminService adminService = new AdminService(stubUserRepo, sessionManager);

        RmiServerManager node1 = new RmiServerManager();
        RmiServerManager node2 = new RmiServerManager();

        try {
            node1.start(rmiPort1, "127.0.0.1",
                    new ClusterNodeRemoteServiceImpl(() -> "TEST_NODE_1",
                            () -> new ServerStatusDto(true, 9991, sessionManager.getOnlineCount(), 100,
                                    LocalDateTime.now(), "TEST_NODE_1", rmiPort1, true, false, true),
                            sessionManager),
                    new AdminRemoteServiceImpl(adminService, stubUserRepo));

            node2.start(rmiPort2, "127.0.0.1",
                    new ClusterNodeRemoteServiceImpl(() -> "TEST_NODE_2",
                            () -> new ServerStatusDto(true, 9992, 0, 100,
                                    LocalDateTime.now(), "TEST_NODE_2", rmiPort2, true, false, true),
                            sessionManager),
                    new AdminRemoteServiceImpl(adminService, stubUserRepo));

            assertTrue(node1.isRunning());
            assertTrue(node2.isRunning());

            // Bind a session to verify ClusterNodeRemoteService over real RMI
            ClientSession session = new ClientSession("SESS-RMI-1", new Socket(), new PrintWriter(new StringWriter()));
            sessionManager.addSession(session);
            sessionManager.bindUser("SV001", "sv01", "sv01@test.local", "Student Test", Role.STUDENT, "SESS-RMI-1");

            Registry reg1 = LocateRegistry.getRegistry("127.0.0.1", rmiPort1);
            Registry reg2 = LocateRegistry.getRegistry("127.0.0.1", rmiPort2);

            ClusterNodeRemoteService cluster1 = (ClusterNodeRemoteService) reg1.lookup(AppConstants.RMI_CLUSTER_SERVICE_NAME);
            ClusterNodeRemoteService cluster2 = (ClusterNodeRemoteService) reg2.lookup(AppConstants.RMI_CLUSTER_SERVICE_NAME);

            assertTrue(cluster1.pingNode());
            assertTrue(cluster2.pingNode());
            assertEquals("TEST_NODE_1", cluster1.getNodeName());
            assertEquals("TEST_NODE_2", cluster2.getNodeName());
            assertTrue(cluster1.isStudentOnlineLocally("SV001"));
            List<ClientSessionDto> localSessions = cluster1.getLocalSessions();
            assertEquals(1, localSessions.size());

            // AdminRemoteService authentication checks
            AdminRemoteService adminStub = (AdminRemoteService) reg1.lookup(AppConstants.RMI_ADMIN_SERVICE_NAME);

            assertThrows(RemoteException.class, () -> adminStub.authenticateAdmin("sv01", "123456"),
                    "Student role must be rejected by AdminRemoteService");
            assertThrows(RemoteException.class, () -> adminStub.authenticateAdmin("admin", "wrongpass"),
                    "Wrong password must be rejected");
            assertThrows(RemoteException.class, () -> adminStub.getNodeStatus("invalid-token"),
                    "Invalid token must be rejected");

            String token = adminStub.authenticateAdmin("admin", "admin123");
            assertNotNull(token);

            ServerStatusDto status = adminStub.getNodeStatus(token);
            assertNotNull(status);
            assertTrue(adminStub.getClusterSessions(token).stream().anyMatch(s -> "SV001".equals(s.getStudentId())));

            // Kick via ClusterNodeRemoteService over RMI
            assertTrue(cluster1.kickLocalSession("SV001", "RMI kick test"));
            assertFalse(cluster1.isStudentOnlineLocally("SV001"));

            adminStub.logoutAdmin(token);
            assertThrows(RemoteException.class, () -> adminStub.getNodeStatus(token),
                    "Logged-out token must be rejected");
        } finally {
            node1.stop();
            node2.stop();
            sessionManager.clearAll();
        }
    }

    @Test
    @DisplayName("ClusterPeerClient fails fast when a configured peer drops packets (non-routable IP)")
    void testUnreachablePeerFailsFastWithoutStallingLogin() {
        com.course.server.config.ServerConfig cfg = com.course.server.config.ServerConfig.getInstance();
        java.util.List<String> origPeers = cfg.getClusterPeers();
        String origPeersArg = String.join(",", origPeers);
        try {
            // TEST-NET-1 (192.0.2.1) silently drops packets instead of fast ECONNREFUSED
            cfg.applyCliArgs(new String[]{"--peers=192.0.2.1:1100"});
            long startMs = System.currentTimeMillis();
            boolean online = ClusterPeerClient.getInstance().isStudentOnlineOnAnyPeer("SV001");
            long elapsedMs = System.currentTimeMillis() - startMs;

            assertFalse(online);
            assertTrue(elapsedMs < 3000, "Unreachable peer check must fail fast (<3s), took " + elapsedMs + "ms");
        } finally {
            cfg.applyCliArgs(new String[]{"--peers=" + origPeersArg});
        }
    }
}
