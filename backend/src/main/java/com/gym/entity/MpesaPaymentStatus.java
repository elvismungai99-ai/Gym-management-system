package com.gym.entity;

/** Lifecycle of an STK push prompt. Only PENDING requests can still change. */
public enum MpesaPaymentStatus {
    PENDING,
    SUCCESS,
    FAILED,
    CANCELLED,
    TIMEOUT,
    EXPIRED;

    public boolean isFinal() {
        return this != PENDING;
    }
}
