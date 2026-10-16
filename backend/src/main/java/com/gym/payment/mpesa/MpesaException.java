package com.gym.payment.mpesa;

/**
 * Daraja call failed. {@code userMessage} is safe to show staff/members; the technical
 * detail is only logged.
 */
public class MpesaException extends RuntimeException {

    private final String userMessage;
    private final boolean transientFailure;
    private final boolean rateLimited;

    public MpesaException(String userMessage, String technicalDetail, boolean transientFailure) {
        this(userMessage, technicalDetail, transientFailure, false);
    }

    public MpesaException(String userMessage, String technicalDetail, boolean transientFailure, boolean rateLimited) {
        super(technicalDetail);
        this.userMessage = userMessage;
        this.transientFailure = transientFailure;
        this.rateLimited = rateLimited;
    }

    /** Daraja answered HTTP 429 / spike arrest: callers must slow down. */
    public boolean isRateLimited() {
        return rateLimited;
    }

    public String getUserMessage() {
        return userMessage;
    }

    /** True for network/5xx problems where retrying later may succeed. */
    public boolean isTransientFailure() {
        return transientFailure;
    }
}
