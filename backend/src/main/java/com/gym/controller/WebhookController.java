package com.gym.controller;

import com.gym.config.ClientIpResolver;
import com.gym.entity.WebhookEvent;
import com.gym.exception.WebhookVerificationException;
import com.gym.payment.mpesa.MpesaPaymentService;
import com.gym.repository.WebhookEventRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/webhooks")
@RequiredArgsConstructor
public class WebhookController {

    private final MpesaPaymentService mpesaPaymentService;
    private final WebhookEventRepository webhookEventRepository;
    private final ClientIpResolver clientIpResolver;

    /**
     * Safaricom Daraja STK callback. Register the CallBackURL as
     * {@code https://<public-host>/api/v1/webhooks/mpesa?token=<MPESA_CALLBACK_TOKEN>}.
     * Optional for local installs (payments are confirmed by polling).
     *  - 200: accepted (Daraja's expected {"ResultCode":0} acknowledgement)
     *  - 400: failed verification
     *  - 500: verified but processing failed (Safaricom retries)
     */
    @PostMapping("/mpesa")
    public ResponseEntity<Map<String, Object>> mpesaCallback(
            @RequestBody String rawPayload,
            @RequestParam(value = "token", required = false) String token,
            HttpServletRequest request) {
        try {
            mpesaPaymentService.handleCallback(rawPayload, token, clientIpResolver.resolve(request));
            return ResponseEntity.ok(Map.of("ResultCode", 0, "ResultDesc", "Accepted"));
        } catch (WebhookVerificationException e) {
            log.warn("[SECURITY] Rejected M-Pesa callback: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("ResultCode", 1, "ResultDesc", "Rejected"));
        } catch (RuntimeException e) {
            log.error("M-Pesa callback processing failed", e);
            return ResponseEntity.internalServerError().body(Map.of("ResultCode", 1, "ResultDesc", "Processing failed"));
        }
    }

    /** Admin view of received callbacks. */
    @GetMapping("/events")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Page<WebhookEvent>> getWebhookEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(webhookEventRepository.findAllByOrderByCreatedAtDesc(
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)))));
    }
}
