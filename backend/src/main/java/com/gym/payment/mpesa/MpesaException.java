package com.gym.payment.mpesa;

/**
 * Daraja call failed. {@code userMessage} is safe to show staff/members; the technical
 * detail is only logged.
 */
public class MpesaException extends RuntimeException {

    private final String userMessage;
    private final boolean transientFailure;

    public MpesaException(String userMessage, String technicalDetail, boolean transientFailure) {
        super(technicalDetail);
        this.userMessage = userMessage;
        this.transientFailure = transientFailure;
    }

    public String getUserMessage() {
        return userMessage;
    }

    /** True for network/5xx problems where retrying later may succeed. */
    public boolean isTransientFailure() {
        return transientFailure;
    }
}
