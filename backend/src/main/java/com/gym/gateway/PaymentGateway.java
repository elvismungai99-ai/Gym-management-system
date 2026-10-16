package com.gym.gateway;

import com.gym.gateway.dto.PaymentGatewayDTOs.*;

import java.util.Map;

public interface PaymentGateway {

    /**
     * Unique identifier of the payment gateway, e.g. "STRIPE", "MPESA", "MANUAL".
     */
    String getGatewayId();

    /**
     * Initiates a hosted checkout session so member card/mobile data never touches our server.
     */
    HostedCheckoutResponse createHostedCheckoutSession(CheckoutSessionRequest request);

    /**
     * Charges a pre-tokenized payment method (for recurring subscription auto-renewal or saved cards).
     */
    PaymentResult chargeToken(ChargeTokenRequest request);

    /**
     * Refunds a previous transaction.
     */
    RefundResult refund(RefundRequest request);

    /**
     * Cryptographically validates webhook signatures and extracts event payload metadata.
     */
    WebhookValidationResult validateWebhook(String rawPayload, Map<String, String> headers);

    /**
     * True when this implementation does not talk to a real payment processor. Simulated
     * gateways are refused when {@code gym.payment.mode=LIVE} so they can never activate a
     * membership without real money being collected.
     */
    default boolean isSimulated() {
        return false;
    }

    /**
     * Whether a member may initiate a charge through this gateway themselves. Counter/cash
     * payments are confirmed by staff, so members must never be able to "pay" with them.
     */
    default boolean supportsSelfService() {
        return true;
    }

    /**
     * Whether this gateway sends asynchronous webhook notifications. Webhooks addressed to a
     * gateway without them are rejected outright.
     */
    default boolean supportsWebhooks() {
        return true;
    }
}

