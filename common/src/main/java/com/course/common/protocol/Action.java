package com.course.common.protocol;

/**
 * Protocol actions supported by the Client-Server TCP socket communication.
 */
public enum Action {
    // Authentication
    LOGIN,
    LOGIN_RESPONSE,
    LOGOUT,
    LOGOUT_RESPONSE,
    CHANGE_PASSWORD,
    CHANGE_PASSWORD_RESPONSE,

    // Heartbeat
    PING,
    PONG,

    // Student Course Queries & Actions
    GET_COURSES,
    GET_COURSES_RESPONSE,
    SEARCH_COURSES,
    SEARCH_COURSES_RESPONSE,
    GET_MY_ENROLLMENTS,
    GET_MY_ENROLLMENTS_RESPONSE,
    REGISTER_COURSE,
    REGISTER_COURSE_RESPONSE,
    CANCEL_COURSE,
    CANCEL_COURSE_RESPONSE,
    GET_REGISTRATION_STATUS,
    GET_REGISTRATION_STATUS_RESPONSE,

    // Real-time Broadcast & Server Push
    COURSE_UPDATED,
    ENROLLMENT_UPDATED,
    FORCE_LOGOUT,
    ANNOUNCEMENT_PUSH,
    REGISTRATION_STATUS_CHANGED,

    // Admin Actions
    GET_ONLINE_CLIENTS,
    GET_ONLINE_CLIENTS_RESPONSE,
    KICK_CLIENT,
    KICK_CLIENT_RESPONSE,
    BLOCK_USER,
    BLOCK_USER_RESPONSE,
    UNBLOCK_USER,
    UNBLOCK_USER_RESPONSE,
    SERVER_STATUS,
    SERVER_STATUS_RESPONSE,
    ADMIN_BROADCAST_ANNOUNCEMENT,
    ADMIN_BROADCAST_ANNOUNCEMENT_RESPONSE,
    ADMIN_CREATE_COURSE,
    ADMIN_CREATE_COURSE_RESPONSE,
    ADMIN_UPDATE_COURSE,
    ADMIN_UPDATE_COURSE_RESPONSE,
    ADMIN_DELETE_COURSE,
    ADMIN_DELETE_COURSE_RESPONSE,
    ADMIN_GET_COURSE_STUDENTS,
    ADMIN_GET_COURSE_STUDENTS_RESPONSE,
    ADMIN_GET_USERS,
    ADMIN_GET_USERS_RESPONSE,
    ADMIN_SET_REGISTRATION_STATUS,
    ADMIN_SET_REGISTRATION_STATUS_RESPONSE,

    // Generic Error
    ERROR;

    public static Action fromString(String actionStr) {
        if (actionStr == null) {
            return ERROR;
        }
        try {
            return Action.valueOf(actionStr.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ERROR;
        }
    }
}
