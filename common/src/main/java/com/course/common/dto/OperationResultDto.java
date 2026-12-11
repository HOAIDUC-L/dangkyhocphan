package com.course.common.dto;

import com.course.common.protocol.ErrorCode;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;

/**
 * Pure Serializable result wrapper for RMI calls (avoids Jackson JsonNode in RMI payloads).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class OperationResultDto implements Serializable {
    private static final long serialVersionUID = 1L;

    private boolean success;
    private String message;
    private ErrorCode errorCode;

    public OperationResultDto() {
    }

    public OperationResultDto(boolean success, String message, ErrorCode errorCode) {
        this.success = success;
        this.message = message;
        this.errorCode = errorCode;
    }

    public static OperationResultDto ok(String message) {
        return new OperationResultDto(true, message, null);
    }

    public static OperationResultDto fail(ErrorCode errorCode, String message) {
        return new OperationResultDto(false, message, errorCode);
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(ErrorCode errorCode) {
        this.errorCode = errorCode;
    }
}
