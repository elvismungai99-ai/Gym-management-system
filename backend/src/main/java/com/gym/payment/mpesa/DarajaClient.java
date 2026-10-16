package com.gym.payment.mpesa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal Safaricom Daraja client for Lipa Na M-Pesa Online:
 * OAuth token, STK Push ({@code /mpesa/stkpush/v1/processrequest}) and STK Query
 * ({@code /mpesa/stkpushquery/v1/query}).
 *
 * Credentials, the passkey and access tokens are never logged.
 */
@Slf4j
@Component
public class DarajaClient {

    static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final ZoneId NAIROBI = ZoneId.of("Africa/Nairobi");
    /** Reserved TLD (RFC 2606): never resolves, so callbacks leak nowhere when no public URL is set. */
    static final String NO_CALLBACK_URL = "https://mpesa-callback.invalid/api/v1/webhooks/mpesa";
    private static final String STILL_PROCESSING = "500.001.1001";

    private final MpesaProperties props;
    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private volatile String cachedToken;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;

    @Autowired
    public DarajaClient(MpesaProperties props, RestClient.Builder builder) {
        this(props, builder.requestFactory(timeouts()).build());
    }

    /** For tests: use a pre-built (e.g. mock-server bound) client. */
    DarajaClient(MpesaProperties props, RestClient restClient) {
        this.props = props;
        this.restClient = restClient;
    }

    /** Timeouts, and a buffered body so every request carries Content-Length (no chunking). */
    private static ClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(30_000);
        return new BufferingClientHttpRequestFactory(factory);
    }

    public record StkPushResult(String merchantRequestId, String checkoutRequestId, String customerMessage) {}

    /** {@code pending=true} while the customer has not yet answered the prompt. */
    public record StkQueryResult(boolean pending, Integer resultCode, String resultDesc) {}

    public StkPushResult stkPush(String phone, long amount, String accountReference, String description) {
        String timestamp = timestamp();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("BusinessShortCode", props.getShortCode());
        body.put("Password", password(timestamp));
        body.put("Timestamp", timestamp);
        body.put("TransactionType", props.getTransactionType());
        body.put("Amount", amount);
        body.put("PartyA", phone);
        body.put("PartyB", props.effectivePartyB());
        body.put("PhoneNumber", phone);
        body.put("CallBackURL", callbackUrl());
        body.put("AccountReference", truncate(accountReference, 12));
        body.put("TransactionDesc", truncate(description, 13));

        JsonNode res = post("/mpesa/stkpush/v1/processrequest", body, false);
        String responseCode = res.path("ResponseCode").asText("");
        if (!"0".equals(responseCode)) {
            throw new MpesaException("M-Pesa did not accept the payment request: " + res.path("ResponseDescription").asText("unknown error"),
                    "STK push rejected: " + res, false);
        }
        log.info("[MPESA] STK push sent to {} for KES {} (checkout {})", PhoneNumbers.mask(phone), amount,
                res.path("CheckoutRequestID").asText());
        return new StkPushResult(
                res.path("MerchantRequestID").asText(null),
                res.path("CheckoutRequestID").asText(null),
                res.path("CustomerMessage").asText("Prompt sent. Enter your M-Pesa PIN to complete payment."));
    }

    public StkQueryResult stkQuery(String checkoutRequestId) {
        String timestamp = timestamp();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("BusinessShortCode", props.getShortCode());
        body.put("Password", password(timestamp));
        body.put("Timestamp", timestamp);
        body.put("CheckoutRequestID", checkoutRequestId);

        JsonNode res = post("/mpesa/stkpushquery/v1/query", body, true);
        if (res.has("errorCode") && STILL_PROCESSING.equals(res.path("errorCode").asText())) {
            return new StkQueryResult(true, null, res.path("errorMessage").asText("The transaction is being processed"));
        }
        if (!res.hasNonNull("ResultCode")) {
            throw new MpesaException("Could not confirm the M-Pesa payment yet. It will be re-checked automatically.",
                    "Unexpected STK query response: " + res, true);
        }
        return new StkQueryResult(false, res.path("ResultCode").asInt(), res.path("ResultDesc").asText(""));
    }

    // ----------------------------------------------------------------------------------

    String password(String timestamp) {
        String raw = props.getShortCode() + props.getPasskey() + timestamp;
        return Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    static String timestamp() {
        return ZonedDateTime.now(NAIROBI).format(TIMESTAMP);
    }

    String callbackUrl() {
        if (!StringUtils.hasText(props.getCallbackUrl())) {
            return NO_CALLBACK_URL;
        }
        UriComponentsBuilder uri = UriComponentsBuilder.fromHttpUrl(props.getCallbackUrl());
        if (StringUtils.hasText(props.getCallbackToken())) {
            uri.replaceQueryParam("token", props.getCallbackToken());
        }
        return uri.build().toUriString();
    }

    private JsonNode post(String path, Map<String, Object> body, boolean errorBodyIsResult) {
        return post(path, body, errorBodyIsResult, true);
    }

    private JsonNode post(String path, Map<String, Object> body, boolean errorBodyIsResult, boolean retryOnAuthFailure) {
        try {
            String raw = restClient.post()
                    .uri(props.baseUrl() + path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return objectMapper.readTree(raw == null ? "{}" : raw);
        } catch (RestClientResponseException e) {
            JsonNode err = parseQuietly(e.getResponseBodyAsString());
            if (e.getStatusCode().value() == 401 && retryOnAuthFailure) {
                invalidateToken();
                return post(path, body, errorBodyIsResult, false);
            }
            // STK Query reports "still processing" as an HTTP 500 with an error body
            if (errorBodyIsResult && err.has("errorCode")) {
                if (STILL_PROCESSING.equals(err.path("errorCode").asText())) {
                    return err;
                }
            }
            throw translate(e.getStatusCode().value(), err);
        } catch (ResourceAccessException e) {
            throw new MpesaException("Could not reach M-Pesa. Check the internet connection and try again.",
                    "Daraja unreachable: " + e.getMessage(), true);
        } catch (MpesaException e) {
            throw e;
        } catch (Exception e) {
            throw new MpesaException("Unexpected M-Pesa error. Please try again.", "Daraja call failed: " + e.getMessage(), true);
        }
    }

    private synchronized String accessToken() {
        if (cachedToken != null && Instant.now().isBefore(tokenExpiresAt)) {
            return cachedToken;
        }
        String basic = Base64.getEncoder().encodeToString(
                (props.getConsumerKey() + ":" + props.getConsumerSecret()).getBytes(StandardCharsets.UTF_8));
        try {
            String raw = restClient.get()
                    .uri(props.baseUrl() + "/oauth/v1/generate?grant_type=client_credentials")
                    .header(HttpHeaders.AUTHORIZATION, "Basic " + basic)
                    .retrieve()
                    .body(String.class);
            JsonNode json = objectMapper.readTree(raw == null ? "{}" : raw);
            String token = json.path("access_token").asText(null);
            if (!StringUtils.hasText(token)) {
                throw new MpesaException("M-Pesa login failed. Check the Consumer Key and Secret.", "No access_token in OAuth response", false);
            }
            long expiresIn = json.path("expires_in").asLong(3599);
            cachedToken = token;
            tokenExpiresAt = Instant.now().plusSeconds(Math.max(60, expiresIn - 60));
            return token;
        } catch (RestClientResponseException e) {
            throw new MpesaException("M-Pesa login failed. Check the Consumer Key and Secret.",
                    "OAuth failed with HTTP " + e.getStatusCode().value(), false);
        } catch (ResourceAccessException e) {
            throw new MpesaException("Could not reach M-Pesa. Check the internet connection and try again.",
                    "Daraja OAuth unreachable: " + e.getMessage(), true);
        } catch (MpesaException e) {
            throw e;
        } catch (Exception e) {
            throw new MpesaException("M-Pesa login failed.", "OAuth error: " + e.getMessage(), true);
        }
    }

    synchronized void invalidateToken() {
        cachedToken = null;
        tokenExpiresAt = Instant.EPOCH;
    }

    private MpesaException translate(int status, JsonNode err) {
        String code = err.path("errorCode").asText("");
        String message = err.path("errorMessage").asText(err.path("ResponseDescription").asText("HTTP " + status));
        String lower = message.toLowerCase();

        String userMessage;
        if (lower.contains("phonenumber") || lower.contains("partya")) {
            userMessage = "M-Pesa rejected the phone number. Use a Safaricom number like 0712 345 678.";
        } else if (lower.contains("callback")) {
            userMessage = "M-Pesa rejected the callback URL. Set MPESA_CALLBACK_URL to a public HTTPS address (e.g. an ngrok tunnel).";
        } else if (lower.contains("amount")) {
            userMessage = "M-Pesa rejected the amount.";
        } else if (lower.contains("shortcode") || lower.contains("password") || lower.contains("passkey")) {
            userMessage = "M-Pesa rejected the business short code or passkey. Check the Daraja settings.";
        } else if (status == 429 || lower.contains("spike")) {
            userMessage = "M-Pesa is busy. Please wait a few seconds and try again.";
        } else {
            userMessage = "M-Pesa could not process the request: " + message;
        }
        boolean rateLimited = status == 429 || lower.contains("spike");
        boolean transientFailure = status >= 500 || rateLimited;
        return new MpesaException(userMessage, "Daraja HTTP " + status + " " + code + " " + message, transientFailure, rateLimited);
    }

    private JsonNode parseQuietly(String raw) {
        try {
            return objectMapper.readTree(raw == null || raw.isBlank() ? "{}" : raw);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) return "";
        String clean = value.replaceAll("[^A-Za-z0-9 \\-]", "");
        return clean.length() <= max ? clean : clean.substring(0, max);
    }
}
