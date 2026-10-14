package com.gym.controller;

import com.gym.entity.WebhookEvent;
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

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/webhooks")
@RequiredArgsConstructor
public class WebhookController {

    private final WebhookService webhookService;

    /**
     * Public gateway webhook receiver.
     * Authenticated cryptographically via gateway webhook signature headers (e.g. Stripe-Signature).
     */
    @PostMapping("/{gateway}")
    public ResponseEntity<WebhookProcessResult> handleWebhook(
            @PathVariable String gateway,
            @RequestBody String rawPayload,
            @RequestHeader Map<String, String> headers,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {

        log.info("Received incoming webhook for gateway: {}", gateway);
        WebhookProcessResult result = webhookService.processWebhook(gateway.toUpperCase(), rawPayload, headers, idempotencyKey);
        return ResponseEntity.ok(result);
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

