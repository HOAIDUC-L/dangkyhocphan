package com.course.server.rmi;

import com.course.common.dto.ClientSessionDto;
import com.course.common.dto.ServerStatusDto;
import com.course.common.rmi.ClusterNodeRemoteService;
import com.course.server.config.ServerConfig;
import com.course.server.service.AdminService;
import com.course.server.session.SessionManager;

import java.rmi.RemoteException;
import java.util.List;
import java.util.function.Supplier;

/**
 * RMI implementation exposed by each Server Node for inter-node cluster RPC.
 */
public class ClusterNodeRemoteServiceImpl implements ClusterNodeRemoteService {

    private final Supplier<String> nodeNameSupplier;
    private final Supplier<ServerStatusDto> statusSupplier;
    private final SessionManager sessionManager;

    public ClusterNodeRemoteServiceImpl(AdminService adminService, SessionManager sessionManager) {
        this(() -> ServerConfig.getInstance().getNodeName(), adminService::buildLocalServerStatus, sessionManager);
    }

    public ClusterNodeRemoteServiceImpl(Supplier<String> nodeNameSupplier,
                                        Supplier<ServerStatusDto> statusSupplier,
                                        SessionManager sessionManager) {
        this.nodeNameSupplier = nodeNameSupplier;
        this.statusSupplier = statusSupplier;
        this.sessionManager = sessionManager;
    }

    @Override
    public String getNodeName() throws RemoteException {
        return nodeNameSupplier.get();
    }

    @Override
    public ServerStatusDto getLocalStatus() throws RemoteException {
        return statusSupplier.get();
    }

    @Override
    public List<ClientSessionDto> getLocalSessions() throws RemoteException {
        return sessionManager.getAllSessionDtos();
    }

    @Override
    public boolean isStudentOnlineLocally(String studentId) throws RemoteException {
        return sessionManager.isStudentOnline(studentId);
    }

    @Override
    public boolean kickLocalSession(String sessionOrStudentId, String reason) throws RemoteException {
        return sessionManager.kickSession(sessionOrStudentId, reason);
    }

    @Override
    public boolean pingNode() throws RemoteException {
        return true;
    }
}
