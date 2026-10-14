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
}

