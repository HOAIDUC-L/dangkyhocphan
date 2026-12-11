package com.course.common.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;

@JsonIgnoreProperties(ignoreUnknown = true)
public class RegistrationStatusDto implements Serializable {
    private static final long serialVersionUID = 1L;

    private boolean open;
    private String message;

    public RegistrationStatusDto() {
    }

    public RegistrationStatusDto(boolean open, String message) {
        this.open = open;
        this.message = message;
    }

    public boolean isOpen() {
        return open;
    }

    public void setOpen(boolean open) {
        this.open = open;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
