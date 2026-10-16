package com.gym.service;

import com.gym.repository.WebhookEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Persists webhook failure state in an independent transaction so the record survives the
 * rollback of the failed business processing (and the gateway's retry can be diagnosed).
 */
@Component
@RequiredArgsConstructor
public class WebhookEventRecorder {

    private static final int MAX_ERROR_LENGTH = 1000;

    private final WebhookEventRepository webhookEventRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(String gateway, String eventId, String eventType, String payload, String idempotencyKey, String error) {
        var event = webhookEventRepository.findByGatewayAndEventId(gateway, eventId)
                .orElseGet(() -> com.gym.entity.WebhookEvent.builder()
                        .gateway(gateway)
                        .eventId(eventId)
                        .eventType(eventType)
                        .payload(payload)
                        .idempotencyKey(idempotencyKey)
                        .build());
        event.setStatus("FAILED");
        event.setProcessedAt(LocalDateTime.now());
        event.setErrorMessage(error != null && error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error);
        webhookEventRepository.save(event);
    }
}
