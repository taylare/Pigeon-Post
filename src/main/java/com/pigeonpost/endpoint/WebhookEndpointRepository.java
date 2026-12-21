package com.pigeonpost.endpoint;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookEndpointRepository extends JpaRepository<WebhookEndpoint, UUID>
{
    /** Endpoints that should receive newly published events. */
    List<WebhookEndpoint> findByActiveTrue();

    List<WebhookEndpoint> findAllByOrderByCreatedAtDesc();

    long countByActive(boolean active);
}
