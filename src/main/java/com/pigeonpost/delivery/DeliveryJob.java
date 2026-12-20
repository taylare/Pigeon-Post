package com.pigeonpost.delivery;

import java.time.Instant;
import java.util.UUID;

/**
 * Everything the sender needs for one attempt, copied out of the database so the HTTP call
 * can happen outside any transaction (holding a database lock while waiting on a slow
 * receiver would be a bad idea).
 *
 * @param attemptNumber the number of this attempt, starting at 1
 */
public record DeliveryJob(
    UUID deliveryId,
    UUID eventId,
    String eventType,
    String payload,
    Instant eventCreatedAt,
    String endpointUrl,
    String signingSecret,
    int attemptNumber
) {
}
