package com.pigeonpost.delivery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * One event headed to one endpoint. Rows in the PENDING state form the work queue
 * that the delivery worker drains.
 */
@Entity
@Table(name = "webhook_delivery")
public class Delivery
{
    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "endpoint_id", nullable = false)
    private UUID endpointId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DeliveryStatus status;

    /** How many HTTP attempts have been made so far. */
    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    /** When the next attempt is due. While a worker holds a claim, this is pushed out as a lease. */
    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_status_code")
    private Integer lastStatusCode;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Delivery()
    {
        // Required by JPA
    }

    /** Creates a delivery that is due immediately. */
    public Delivery(UUID id, UUID eventId, UUID endpointId, Instant now)
    {
        this.id = id;
        this.eventId = eventId;
        this.endpointId = endpointId;
        this.status = DeliveryStatus.PENDING;
        this.attemptCount = 0;
        this.nextAttemptAt = now;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId()
    {
        return id;
    }

    public UUID getEventId()
    {
        return eventId;
    }

    public UUID getEndpointId()
    {
        return endpointId;
    }

    public DeliveryStatus getStatus()
    {
        return status;
    }

    public void setStatus(DeliveryStatus status)
    {
        this.status = status;
    }

    public int getAttemptCount()
    {
        return attemptCount;
    }

    public void setAttemptCount(int attemptCount)
    {
        this.attemptCount = attemptCount;
    }

    public Instant getNextAttemptAt()
    {
        return nextAttemptAt;
    }

    public void setNextAttemptAt(Instant nextAttemptAt)
    {
        this.nextAttemptAt = nextAttemptAt;
    }

    public Integer getLastStatusCode()
    {
        return lastStatusCode;
    }

    public void setLastStatusCode(Integer lastStatusCode)
    {
        this.lastStatusCode = lastStatusCode;
    }

    public String getLastError()
    {
        return lastError;
    }

    public void setLastError(String lastError)
    {
        this.lastError = lastError;
    }

    public Instant getCreatedAt()
    {
        return createdAt;
    }

    public Instant getUpdatedAt()
    {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt)
    {
        this.updatedAt = updatedAt;
    }
}
