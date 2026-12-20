package com.pigeonpost.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Something that happened in a client app and should be announced to subscribed endpoints. */
@Entity
@Table(name = "webhook_event")
public class WebhookEvent
{
    @Id
    private UUID id;

    @Column(name = "event_type", nullable = false, length = 128)
    private String eventType;

    /** The client's JSON payload, stored exactly as received. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Column(name = "idempotency_key", length = 255)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected WebhookEvent()
    {
        // Required by JPA
    }

    public WebhookEvent(UUID id, String eventType, String payload, String idempotencyKey, Instant createdAt)
    {
        this.id = id;
        this.eventType = eventType;
        this.payload = payload;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = createdAt;
    }

    public UUID getId()
    {
        return id;
    }

    public String getEventType()
    {
        return eventType;
    }

    public String getPayload()
    {
        return payload;
    }

    public String getIdempotencyKey()
    {
        return idempotencyKey;
    }

    public Instant getCreatedAt()
    {
        return createdAt;
    }
}
