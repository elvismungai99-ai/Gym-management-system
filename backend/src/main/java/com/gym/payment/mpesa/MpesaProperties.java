package com.gym.payment.mpesa;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Safaricom Daraja (Lipa Na M-Pesa Online / STK Push) configuration, bound from
 * {@code gym.payment.mpesa.*} (environment variables MPESA_*).
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "gym.payment.mpesa")
public class MpesaProperties {

    /** {@code sandbox} or {@code production}. */
    private String environment = "sandbox";

    private String consumerKey;
    private String consumerSecret;

    /** Paybill number, or the Store/HO number for a Buy Goods till. Sandbox: 174379. */
    private String shortCode;

    /** Lipa Na M-Pesa Online passkey issued with the short code. */
    private String passkey;

    /** {@code CustomerPayBillOnline} (Paybill) or {@code CustomerBuyGoodsOnline} (Till). */
    private String transactionType = "CustomerPayBillOnline";

    /** Receiving party. Defaults to the short code; set to the Till number for Buy Goods. */
    private String partyB;

    /** Shown on the customer's prompt and statement (max 12 characters). */
    private String accountReference = "ApexGym";

    /**
     * Public HTTPS URL Safaricom posts results to. Optional for a local install: the
     * server confirms every payment itself via STK Query.
     */
    private String callbackUrl;

    /** Secret appended to the callback URL as {@code ?token=}. */
    private String callbackToken;

    /** Optional comma-separated Safaricom callback source IPs. */
    private String allowedIps;

    /** Test/dev only: point at a mock Daraja server. Refused outside dev by the startup validator. */
    private String baseUrlOverride;

    /** Cooldown window in seconds before sending another STK prompt to the same member. */
    private int duplicatePromptWindowSeconds = MpesaPaymentService.DUPLICATE_PROMPT_WINDOW_SECONDS;

    /** Minimum age in seconds before querying Daraja for an STK push result. */
    private int firstQueryAfterSeconds = MpesaPaymentService.FIRST_QUERY_AFTER_SECONDS;

    /** Minimum interval in seconds between consecutive STK Query calls for the same request. */
    private int minQueryIntervalSeconds = MpesaPaymentService.MIN_QUERY_INTERVAL_SECONDS;

    /** Backoff in seconds when Daraja returns HTTP 429 on STK Query. */
    private int rateLimitBackoffSeconds = MpesaPaymentService.RATE_LIMIT_BACKOFF_SECONDS;

    /** Minutes after which an unanswered STK prompt is marked EXPIRED. */
    private int expireAfterMinutes = MpesaPaymentService.EXPIRE_AFTER_MINUTES;

    public boolean isConfigured() {
        return StringUtils.hasText(consumerKey) && StringUtils.hasText(consumerSecret)
                && StringUtils.hasText(shortCode) && StringUtils.hasText(passkey);
    }

    public boolean isProduction() {
        return "production".equalsIgnoreCase(environment);
    }

    public String baseUrl() {
        if (StringUtils.hasText(baseUrlOverride)) {
            return baseUrlOverride;
        }
        return isProduction() ? "https://api.safaricom.co.ke" : "https://sandbox.safaricom.co.ke";
    }

    public String effectivePartyB() {
        return StringUtils.hasText(partyB) ? partyB : shortCode;
    }
}
