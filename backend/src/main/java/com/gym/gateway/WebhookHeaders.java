package com.gym.gateway;

/**
 * Internal pseudo-headers the webhook controller attaches after stripping any client-supplied
 * header with the same prefix, so gateways can trust these values.
 */
public final class WebhookHeaders {

    public static final String INTERNAL_PREFIX = "x-gym-";
    /** Shared secret carried in the callback URL (M-Pesa cannot sign callbacks). */
    public static final String CALLBACK_TOKEN = "x-gym-callback-token";
    /** Client IP resolved by ClientIpResolver (proxy-aware, not spoofable). */
    public static final String CLIENT_IP = "x-gym-client-ip";

    private WebhookHeaders() {
    }
}
