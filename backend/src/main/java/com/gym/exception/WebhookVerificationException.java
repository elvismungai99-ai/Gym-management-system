package com.gym.exception;

/**
 * Raised when an inbound webhook fails authenticity checks. Mapped to HTTP 400 with a
 * generic message; the specific reason is only logged server-side.
 */
public class WebhookVerificationException extends RuntimeException {
    public WebhookVerificationException(String message) {
        super(message);
    }
}
