package com.course.server.rmi;

import com.course.common.constants.AppConstants;
import com.course.common.dto.ClientSessionDto;
import com.course.common.dto.ServerStatusDto;
import com.course.common.rmi.ClusterNodeRemoteService;
import com.course.server.config.ServerConfig;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Client helper for inter-node Java RMI RPC calls between cluster nodes (e.g., Node 1 <-> Node 2).
 * Uses short RMI socket timeouts so unreachable peers fail fast without blocking user flows.
 */
public class ClusterPeerClient {
    private static final Logger LOGGER = Logger.getLogger(ClusterPeerClient.class.getName());
    private static final ClusterPeerClient INSTANCE = new ClusterPeerClient();

    static {
        // Ensure fast failure when a peer node is offline
        System.setProperty("sun.rmi.transport.tcp.responseTimeout", "2500");
        System.setProperty("sun.rmi.transport.tcp.handshakeTimeout", "2500");
        System.setProperty("sun.rmi.transport.connectionTimeout", "2500");
    }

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
            try {
                ClusterNodeRemoteService stub = lookupPeer(peer);
                if (stub != null && stub.isStudentOnlineLocally(studentId)) {
                    LOGGER.info(String.format("Cross-node check via RMI: %s is already ONLINE on peer %s:%d",
                            studentId, peer.host, peer.port));
                    return true;
                }
            } catch (Exception e) {
                LOGGER.log(Level.FINE, "Peer " + peer + " unreachable during single-session check: " + e.getMessage());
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
            try {
                ClusterNodeRemoteService stub = lookupPeer(peer);
                if (stub != null && stub.kickLocalSession(sessionOrStudentId, reason)) {
                    LOGGER.info(String.format("Cross-node kick via RMI succeeded on peer %s:%d for %s",
                            peer.host, peer.port, sessionOrStudentId));
                    anyKicked = true;
                }
            } catch (Exception e) {
                LOGGER.log(Level.FINE, "Peer " + peer + " unreachable during cross-node kick: " + e.getMessage());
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
            try {
                ClusterNodeRemoteService stub = lookupPeer(peer);
                if (stub != null) {
                    List<ClientSessionDto> peerSessions = stub.getLocalSessions();
                    if (peerSessions != null) {
                        all.addAll(peerSessions);
                    }
                }
            } catch (Exception e) {
                LOGGER.log(Level.FINE, "Peer " + peer + " unreachable when fetching sessions: " + e.getMessage());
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
            try {
                ClusterNodeRemoteService stub = lookupPeer(peer);
                if (stub != null) {
                    ServerStatusDto status = stub.getLocalStatus();
                    if (status != null) {
                        list.add(status);
                    }
                }
            } catch (Exception e) {
                LOGGER.log(Level.FINE, "Peer " + peer + " unreachable when fetching status: " + e.getMessage());
            }
        }
        return list;
    }

    private ClusterNodeRemoteService lookupPeer(PeerEndpoint peer) throws Exception {
        Registry registry = LocateRegistry.getRegistry(peer.host, peer.port);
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
                    // Skip self if accidentally configured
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

    private record PeerEndpoint(String host, int port) {
        @Override
        public String toString() {
            return host + ":" + port;
        }
    }
}
