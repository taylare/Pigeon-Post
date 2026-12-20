package com.pigeonpost.delivery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A single HTTP attempt, kept as the delivery log whether it worked or not. */
@Entity
@Table(name = "delivery_attempt")
public class DeliveryAttempt
{
    @Id
    private UUID id;

    @Column(name = "delivery_id", nullable = false)
    private UUID deliveryId;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    /** Null when no response arrived (timeout, connection refused, blocked target). */
    @Column(name = "status_code")
    private Integer statusCode;

    @Column(length = 500)
    private String error;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "attempted_at", nullable = false)
    private Instant attemptedAt;

    protected DeliveryAttempt()
    {
        // Required by JPA
    }

    public DeliveryAttempt(
        UUID id,
        UUID deliveryId,
        int attemptNumber,
        Integer statusCode,
        String error,
        long durationMs,
        Instant attemptedAt
    ) {
        this.id = id;
        this.deliveryId = deliveryId;
        this.attemptNumber = attemptNumber;
        this.statusCode = statusCode;
        this.error = error;
        this.durationMs = durationMs;
        this.attemptedAt = attemptedAt;
    }

    public UUID getId()
    {
        return id;
    }

    public UUID getDeliveryId()
    {
        return deliveryId;
    }

    public int getAttemptNumber()
    {
        return attemptNumber;
    }

    public Integer getStatusCode()
    {
        return statusCode;
    }

    public String getError()
    {
        return error;
    }

    public long getDurationMs()
    {
        return durationMs;
    }

    public Instant getAttemptedAt()
    {
        return attemptedAt;
    }
}
