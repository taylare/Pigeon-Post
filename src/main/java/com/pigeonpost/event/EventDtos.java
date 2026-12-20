package com.pigeonpost.event;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** Request and response shapes for the event API. */
public final class EventDtos
{
    private EventDtos()
    {
    }

    public record PublishEventRequest(
        @NotBlank
        @Size(max = 128)
        @Pattern(regexp = "^[a-z0-9_]+(\\.[a-z0-9_]+)*$",
            message = "must be lowercase dot-separated words, like 'order.created'")
        String type,

        /* Any JSON value the client wants receivers to get under the "data" key */
        @NotNull JsonNode data
    ) {
    }

    /**
     * @param duplicate true when the Idempotency-Key matched an earlier request, so nothing new was queued
     */
    public record EventResponse(
        UUID id,
        String type,
        Instant createdAt,
        int deliveriesCreated,
        boolean duplicate
    ) {
    }
}
