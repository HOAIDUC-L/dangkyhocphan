package com.course.common.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;

@JsonIgnoreProperties(ignoreUnknown = true)
public class SessionControlEventDto implements Serializable {
    private static final long serialVersionUID = 1L;

    private String eventType; // "KICK", "BLOCK", "REGISTRATION_STATUS"
    private String targetId;
    private String reason;
    private boolean flagValue;
    private String sourceNode;

    public SessionControlEventDto() {
    }

    public SessionControlEventDto(String eventType, String targetId, String reason, boolean flagValue, String sourceNode) {
        this.eventType = eventType;
        this.targetId = targetId;
        this.reason = reason;
        this.flagValue = flagValue;
        this.sourceNode = sourceNode;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getTargetId() {
        return targetId;
    }

    public void setTargetId(String targetId) {
        this.targetId = targetId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public boolean isFlagValue() {
        return flagValue;
    }

    public void setFlagValue(boolean flagValue) {
        this.flagValue = flagValue;
    }

    public String getSourceNode() {
        return sourceNode;
    }

    public void setSourceNode(String sourceNode) {
        this.sourceNode = sourceNode;
    }
}
