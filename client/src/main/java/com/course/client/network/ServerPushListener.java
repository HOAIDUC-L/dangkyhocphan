package com.course.client.network;

/**
 * Listener interface for asynchronous server push events.
 */
public interface ServerPushListener {

    void onCourseUpdated(String courseId, int remainingSlots);

    void onForceLogout(String message);

    void onDisconnected(String reason);

    default void onAnnouncement(com.course.common.dto.AnnouncementDto announcement) {
    }

    default void onRegistrationStatusChanged(boolean open, String message) {
    }

    default void onConnected() {
    }
}
