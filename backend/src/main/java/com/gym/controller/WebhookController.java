package com.gym.controller;

import com.gym.config.ClientIpResolver;
import com.gym.entity.WebhookEvent;
import com.gym.exception.WebhookVerificationException;
import com.gym.gateway.WebhookHeaders;
import jakarta.servlet.http.HttpServletRequest;
import com.gym.service.WebhookService;
import com.gym.service.WebhookService.WebhookProcessResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/webhooks")
@RequiredArgsConstructor
public class WebhookController {

    private final WebhookService webhookService;
    private final ClientIpResolver clientIpResolver;

    /**
     * Public gateway webhook receiver.
     *
     * Authenticity is verified by the gateway implementation (Stripe HMAC signature, M-Pesa
     * callback secret + optional IP allowlist). Responses are deliberately terse: rejected
     * calls learn nothing about why they failed.
     *  - 200: processed (or idempotent duplicate)
     *  - 400: failed verification (gateways should not retry)
     *  - 500: verified but processing failed (gateways retry)
     */
    @PostMapping("/{gateway}")
    public ResponseEntity<?> handleWebhook(
            @PathVariable String gateway,
            @RequestBody String rawPayload,
            @RequestHeader Map<String, String> headers,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestParam(value = "token", required = false) String callbackToken,
            HttpServletRequest request) {

        String gatewayId = gateway.toUpperCase(Locale.ROOT);
        log.info("Received incoming webhook for gateway: {}", gatewayId);

        // Never let a caller forge the trusted pseudo-headers
        Map<String, String> trustedHeaders = new HashMap<>();
        headers.forEach((k, v) -> {
            if (!k.toLowerCase(Locale.ROOT).startsWith(WebhookHeaders.INTERNAL_PREFIX)) {
                trustedHeaders.put(k, v);
            }
        });
        if (callbackToken != null) {
            trustedHeaders.put(WebhookHeaders.CALLBACK_TOKEN, callbackToken);
        }
        trustedHeaders.put(WebhookHeaders.CLIENT_IP, clientIpResolver.resolve(request));

        try {
            WebhookProcessResult result = webhookService.processWebhook(gatewayId, rawPayload, trustedHeaders, idempotencyKey);
            return ResponseEntity.ok(result);
        } catch (WebhookVerificationException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Webhook verification failed"));
        } catch (RuntimeException e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "Webhook processing failed"));
        }
    }

    /**
     * Admin view for webhook event logs and idempotency tracking.
     */
    @GetMapping("/events")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Page<WebhookEvent>> getWebhookEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        return ResponseEntity.ok(webhookService.getWebhookEventsPaged(pageable));
    }
}

