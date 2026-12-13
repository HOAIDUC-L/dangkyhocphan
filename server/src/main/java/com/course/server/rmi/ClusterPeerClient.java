package com.course.server.rmi;

import com.course.common.constants.AppConstants;
import com.course.common.dto.ClientSessionDto;
import com.course.common.dto.ServerStatusDto;
import com.course.common.rmi.ClusterNodeRemoteService;
import com.course.server.config.ServerConfig;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.RMIClientSocketFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Client helper for inter-node Java RMI RPC calls between cluster nodes (e.g., Node 1 <-> Node 2).
 * Enforces strict TCP connect timeouts, async RPC timeouts, and brief dead-peer cooldowns
 * so unreachable or firewalled peer nodes never stall client login or dashboard refreshes.
 */
public class ClusterPeerClient {
    private static final Logger LOGGER = Logger.getLogger(ClusterPeerClient.class.getName());
    private static final ClusterPeerClient INSTANCE = new ClusterPeerClient();

    private static final int CONNECT_TIMEOUT_MS = 1000;
    private static final int CALL_TIMEOUT_MS = 2000;
    private static final long UNREACHABLE_COOLDOWN_MS = 5000;

    static {
        System.setProperty("sun.rmi.transport.tcp.connectTimeout", "2000");
        System.setProperty("sun.rmi.transport.tcp.responseTimeout", "2000");
        System.setProperty("sun.rmi.transport.tcp.handshakeTimeout", "2000");
    }

    private final ExecutorService rpcExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "RmiPeerRpcWorker");
        t.setDaemon(true);
        return t;
    });

    private final Map<String, Long> unreachableUntil = new ConcurrentHashMap<>();

    private static final RMIClientSocketFactory TIMEOUT_CLIENT_SOCKET_FACTORY = (host, port) -> {
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        socket.setSoTimeout(CALL_TIMEOUT_MS);
        return socket;
    };

    private ClusterPeerClient() {
    }

    public static ClusterPeerClient getInstance() {
        return INSTANCE;
    }

    public boolean isStudentOnlineOnAnyPeer(String studentId) {
        if (studentId == null || studentId.isBlank() || !ServerConfig.getInstance().isRmiEnabled()) {
            return false;
        }
        for (PeerEndpoint peer : parsePeers()) {
            Boolean online = callPeerWithTimeout(peer, stub -> stub.isStudentOnlineLocally(studentId));
            if (Boolean.TRUE.equals(online)) {
                LOGGER.info(String.format("Cross-node check via RMI: %s is already ONLINE on peer %s:%d",
                        studentId, peer.host, peer.port));
                return true;
            }
        }
        return false;
    }

    public boolean kickOnPeers(String sessionOrStudentId, String reason) {
        if (sessionOrStudentId == null || sessionOrStudentId.isBlank() || !ServerConfig.getInstance().isRmiEnabled()) {
            return false;
        }
        boolean anyKicked = false;
        for (PeerEndpoint peer : parsePeers()) {
            Boolean kicked = callPeerWithTimeout(peer, stub -> stub.kickLocalSession(sessionOrStudentId, reason));
            if (Boolean.TRUE.equals(kicked)) {
                LOGGER.info(String.format("Cross-node kick via RMI succeeded on peer %s:%d for %s",
                        peer.host, peer.port, sessionOrStudentId));
                anyKicked = true;
            }
        }
        return anyKicked;
    }

    public List<ClientSessionDto> fetchPeerSessions() {
        List<ClientSessionDto> all = new ArrayList<>();
        if (!ServerConfig.getInstance().isRmiEnabled()) {
            return all;
        }
        for (PeerEndpoint peer : parsePeers()) {
            List<ClientSessionDto> peerSessions = callPeerWithTimeout(peer, ClusterNodeRemoteService::getLocalSessions);
            if (peerSessions != null) {
                all.addAll(peerSessions);
            }
        }
        return all;
    }

    public List<ServerStatusDto> fetchPeerStatuses() {
        List<ServerStatusDto> list = new ArrayList<>();
        if (!ServerConfig.getInstance().isRmiEnabled()) {
            return list;
        }
        for (PeerEndpoint peer : parsePeers()) {
            ServerStatusDto status = callPeerWithTimeout(peer, ClusterNodeRemoteService::getLocalStatus);
            if (status != null) {
                list.add(status);
            }
        }
        return list;
    }

    private <T> T callPeerWithTimeout(PeerEndpoint peer, PeerCallable<T> callable) {
        String key = peer.toString();
        Long blockedUntil = unreachableUntil.get(key);
        long now = System.currentTimeMillis();
        if (blockedUntil != null && now < blockedUntil) {
            return null;
        }

        if (!isTcpReachable(peer.host, peer.port, CONNECT_TIMEOUT_MS)) {
            markUnreachable(key);
            return null;
        }

        Future<T> future = rpcExecutor.submit(() -> {
            ClusterNodeRemoteService stub = lookupPeer(peer);
            return stub != null ? callable.call(stub) : null;
        });

        try {
            T result = future.get(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            unreachableUntil.remove(key);
            return result;
        } catch (TimeoutException e) {
            future.cancel(true);
            markUnreachable(key);
            LOGGER.log(Level.FINE, "Peer " + key + " RMI call timed out after " + CALL_TIMEOUT_MS + "ms");
            return null;
        } catch (Exception e) {
            markUnreachable(key);
            LOGGER.log(Level.FINE, "Peer " + key + " unreachable: " + e.getMessage());
            return null;
        }
    }

    private void markUnreachable(String key) {
        unreachableUntil.put(key, System.currentTimeMillis() + UNREACHABLE_COOLDOWN_MS);
    }

    private static boolean isTcpReachable(String host, int port, int timeoutMs) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private ClusterNodeRemoteService lookupPeer(PeerEndpoint peer) throws Exception {
        Registry registry = LocateRegistry.getRegistry(peer.host, peer.port, TIMEOUT_CLIENT_SOCKET_FACTORY);
        return (ClusterNodeRemoteService) registry.lookup(AppConstants.RMI_CLUSTER_SERVICE_NAME);
    }

    private List<PeerEndpoint> parsePeers() {
        List<PeerEndpoint> endpoints = new ArrayList<>();
        ServerConfig config = ServerConfig.getInstance();
        int selfRmiPort = config.getRmiPort();

        for (String raw : config.getClusterPeers()) {
            String[] parts = raw.split(":");
            if (parts.length == 2) {
                try {
                    String host = parts[0].trim();
                    int port = Integer.parseInt(parts[1].trim());
                    if (("127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host)) && port == selfRmiPort) {
                        continue;
                    }
                    endpoints.add(new PeerEndpoint(host, port));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return endpoints;
    }

    @FunctionalInterface
    private interface PeerCallable<T> {
        T call(ClusterNodeRemoteService stub) throws Exception;
    }

    private record PeerEndpoint(String host, int port) {
        @Override
        public String toString() {
            return host + ":" + port;
        }
    }
}
