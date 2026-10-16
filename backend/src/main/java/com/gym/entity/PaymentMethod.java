package com.gym.entity;

/**
 * How a payment was received. New payments are only ever CASH (recorded at the front desk)
 * or MPESA (STK push prompt, or a Paybill/Till receipt code entered by staff).
 */
public enum PaymentMethod {
    CASH,
    MPESA,

    /** @deprecated historical records only (card payments are no longer accepted) */
    @Deprecated
    CARD,
    /** @deprecated historical records only */
    @Deprecated
    BANK_TRANSFER,
    /** @deprecated historical records only (Stripe was removed) */
    @Deprecated
    STRIPE;

    public boolean isAcceptedForNewPayments() {
        return this == CASH || this == MPESA;
    }
}
