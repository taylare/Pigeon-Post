package com.pigeonpost.endpoint;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A receiver URL registered by a client app, with its own signing secret and subscriptions. */
@Entity
@Table(name = "webhook_endpoint")
public class WebhookEndpoint
{
    @Id
    private UUID id;

    @Column(nullable = false, length = 2048)
    private String url;

    @Column(length = 255)
    private String description;

    @Column(name = "signing_secret", nullable = false, length = 128)
    private String signingSecret;

    /** Comma-separated subscription patterns, for example "order.created,invoice.*" or "*". */
    @Column(name = "event_types", nullable = false, length = 1024)
    private String eventTypes;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected WebhookEndpoint()
    {
        // Required by JPA
    }

    public WebhookEndpoint(
        UUID id,
        String url,
        String description,
        String signingSecret,
        String eventTypes,
        Instant createdAt
    ) {
        this.id = id;
        this.url = url;
        this.description = description;
        this.signingSecret = signingSecret;
        this.eventTypes = eventTypes;
        this.active = true;
        this.createdAt = createdAt;
    }

    public UUID getId()
    {
        return id;
    }

    public String getUrl()
    {
        return url;
    }

    public String getDescription()
    {
        return description;
    }

    public String getSigningSecret()
    {
        return signingSecret;
    }

    public String getEventTypes()
    {
        return eventTypes;
    }

    public boolean isActive()
    {
        return active;
    }

    public void setActive(boolean active)
    {
        this.active = active;
    }

    public Instant getCreatedAt()
    {
        return createdAt;
    }
}
