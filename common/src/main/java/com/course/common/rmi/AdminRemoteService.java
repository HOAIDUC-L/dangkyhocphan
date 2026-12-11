package com.course.common.rmi;

import com.course.common.dto.AnnouncementDto;
import com.course.common.dto.ClientSessionDto;
import com.course.common.dto.OperationResultDto;
import com.course.common.dto.ServerStatusDto;
import com.course.common.model.Course;
import com.course.common.model.SessionLog;
import com.course.common.model.User;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * Remote Administration Java RMI contract (PA1 Hybrid Architecture).
 * Protected by token-based admin authentication.
 */
public interface AdminRemoteService extends Remote {

    String authenticateAdmin(String username, String password) throws RemoteException;

    void logoutAdmin(String token) throws RemoteException;

    ServerStatusDto getNodeStatus(String token) throws RemoteException;

    List<ServerStatusDto> getClusterStatuses(String token) throws RemoteException;

    List<ClientSessionDto> getClusterSessions(String token) throws RemoteException;

    OperationResultDto kickClientAcrossCluster(String token, String sessionOrStudentId, String reason) throws RemoteException;

    OperationResultDto blockOrUnblockUser(String token, String identifier, boolean blocked) throws RemoteException;

    List<User> getAllUsers(String token) throws RemoteException;

    List<Course> getAllCourses(String token) throws RemoteException;

    OperationResultDto createCourse(String token, Course course) throws RemoteException;

    OperationResultDto updateCourse(String token, Course course) throws RemoteException;

    OperationResultDto deleteCourse(String token, String courseId) throws RemoteException;

    List<User> getEnrolledStudents(String token, String courseId) throws RemoteException;

    OperationResultDto broadcastAnnouncement(String token, AnnouncementDto announcement) throws RemoteException;

    boolean isRegistrationOpen(String token) throws RemoteException;

    OperationResultDto setRegistrationOpen(String token, boolean open) throws RemoteException;

    List<SessionLog> getRecentSessionLogs(String token, int limit) throws RemoteException;
}
