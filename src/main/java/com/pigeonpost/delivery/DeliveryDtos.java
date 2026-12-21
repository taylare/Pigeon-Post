package com.pigeonpost.delivery;

import java.time.Instant;
import java.util.UUID;

/** Response shapes for the delivery log API. */
public final class DeliveryDtos
{
    private DeliveryDtos()
    {
    }

    public record DeliveryResponse(
        UUID id,
        UUID eventId,
        UUID endpointId,
        String eventType,
        String endpointUrl,
        DeliveryStatus status,
        int attemptCount,
        Instant nextAttemptAt,
        Integer lastStatusCode,
        String lastError,
        Instant createdAt,
        Instant updatedAt
    ) {
        /**
         * @param eventType   the type of the event being delivered, so clients need no second lookup
         * @param endpointUrl where it is being delivered to
         */
        public static DeliveryResponse from(Delivery delivery, String eventType, String endpointUrl)
        {
            return new DeliveryResponse(
                delivery.getId(),
                delivery.getEventId(),
                delivery.getEndpointId(),
                eventType,
                endpointUrl,
                delivery.getStatus(),
                delivery.getAttemptCount(),
                delivery.getNextAttemptAt(),
                delivery.getLastStatusCode(),
                delivery.getLastError(),
                delivery.getCreatedAt(),
                delivery.getUpdatedAt()
            );
        }
    }

    public record AttemptResponse(
        int attemptNumber,
        Integer statusCode,
        String error,
        long durationMs,
        Instant attemptedAt
    ) {
        public static AttemptResponse from(DeliveryAttempt attempt)
        {
            return new AttemptResponse(
                attempt.getAttemptNumber(),
                attempt.getStatusCode(),
                attempt.getError(),
                attempt.getDurationMs(),
                attempt.getAttemptedAt()
            );
        }
    }
}
