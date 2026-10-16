package com.gym.exception;

import lombok.Getter;

import java.util.Collections;
import java.util.Map;

/**
 * Raised when a request is well-formed but violates a business rule
 * (e.g. payment declined, check-in denied). Mapped to HTTP 409 with a
 * machine-readable code so the UI can react to the specific failure.
 */
@Getter
public class BusinessRuleException extends RuntimeException {

    private final String code;
    private final transient Map<String, Object> details;

    public BusinessRuleException(String code, String message) {
        this(code, message, Collections.emptyMap());
    }

    public BusinessRuleException(String code, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.details = details != null ? details : Collections.emptyMap();
    }
}
