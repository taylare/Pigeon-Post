package com.pigeonpost.event;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID>
{
    Optional<WebhookEvent> findByIdempotencyKey(String idempotencyKey);

    long countByCreatedAtAfter(Instant since);
}
