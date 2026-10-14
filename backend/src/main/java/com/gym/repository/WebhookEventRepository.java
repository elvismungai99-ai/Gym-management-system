package com.gym.repository;

import com.gym.entity.WebhookEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {
    Optional<WebhookEvent> findByGatewayAndEventId(String gateway, String eventId);

    boolean existsByGatewayAndEventId(String gateway, String eventId);

    Optional<WebhookEvent> findByIdempotencyKey(String idempotencyKey);

    Page<WebhookEvent> findAllByOrderByCreatedAtDesc(Pageable pageable);
}

