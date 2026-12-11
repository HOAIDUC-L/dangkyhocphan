package com.course.common.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;
import java.time.LocalDateTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public class ServerStatusDto implements Serializable {
    private static final long serialVersionUID = 1L;

    private boolean running;
    private int port;
    private int onlineClientsCount;
    private int maxClients;
    private LocalDateTime startedAt;
    private String nodeName = "SERVER_NODE_1";
    private int rmiPort;
    private boolean rmiRunning;
    private boolean pgSyncActive;
    private boolean registrationOpen = true;

    public ServerStatusDto() {
    }

    public ServerStatusDto(boolean running, int port, int onlineClientsCount, int maxClients, LocalDateTime startedAt) {
        this.running = running;
        this.port = port;
        this.onlineClientsCount = onlineClientsCount;
        this.maxClients = maxClients;
        this.startedAt = startedAt;
    }

    public ServerStatusDto(boolean running, int port, int onlineClientsCount, int maxClients, LocalDateTime startedAt,
                           String nodeName, int rmiPort, boolean rmiRunning, boolean pgSyncActive, boolean registrationOpen) {
        this(running, port, onlineClientsCount, maxClients, startedAt);
        this.nodeName = nodeName;
        this.rmiPort = rmiPort;
        this.rmiRunning = rmiRunning;
        this.pgSyncActive = pgSyncActive;
        this.registrationOpen = registrationOpen;
    }

    public boolean isRunning() {
        return running;
    }

    public void setRunning(boolean running) {
        this.running = running;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public int getOnlineClientsCount() {
        return onlineClientsCount;
    }

    public void setOnlineClientsCount(int onlineClientsCount) {
        this.onlineClientsCount = onlineClientsCount;
    }

    public int getMaxClients() {
        return maxClients;
    }

    public void setMaxClients(int maxClients) {
        this.maxClients = maxClients;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(LocalDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public String getNodeName() {
        return nodeName;
    }

    public void setNodeName(String nodeName) {
        this.nodeName = nodeName;
    }

    public int getRmiPort() {
        return rmiPort;
    }

    public void setRmiPort(int rmiPort) {
        this.rmiPort = rmiPort;
    }

    public boolean isRmiRunning() {
        return rmiRunning;
    }

    public void setRmiRunning(boolean rmiRunning) {
        this.rmiRunning = rmiRunning;
    }

    public boolean isPgSyncActive() {
        return pgSyncActive;
    }

    public void setPgSyncActive(boolean pgSyncActive) {
        this.pgSyncActive = pgSyncActive;
    }

    public boolean isRegistrationOpen() {
        return registrationOpen;
    }

    public void setRegistrationOpen(boolean registrationOpen) {
        this.registrationOpen = registrationOpen;
    }
}
