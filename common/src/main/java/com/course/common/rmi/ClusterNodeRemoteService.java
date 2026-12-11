package com.course.common.rmi;

import com.course.common.dto.ClientSessionDto;
import com.course.common.dto.ServerStatusDto;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * Inter-node Java RMI contract enabling cluster-wide single-session checks,
 * cross-node client eviction, and federated status/session inspection.
 */
public interface ClusterNodeRemoteService extends Remote {

    String getNodeName() throws RemoteException;

    ServerStatusDto getLocalStatus() throws RemoteException;

    List<ClientSessionDto> getLocalSessions() throws RemoteException;

    boolean isStudentOnlineLocally(String studentId) throws RemoteException;

    boolean kickLocalSession(String sessionOrStudentId, String reason) throws RemoteException;

    boolean pingNode() throws RemoteException;
}
