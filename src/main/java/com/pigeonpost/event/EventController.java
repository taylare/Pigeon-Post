package com.pigeonpost.event;

import com.pigeonpost.event.EventDtos.EventResponse;
import com.pigeonpost.event.EventDtos.PublishEventRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
public class EventController
{
    private final EventService eventService;

    public EventController(EventService eventService)
    {
        this.eventService = eventService;
    }

    /**
     * Publishes an event. Returns 201 when new, or 200 when the Idempotency-Key was already used.
     */
    @PostMapping
    public ResponseEntity<EventResponse> publish(
        @Valid @RequestBody PublishEventRequest request,
        @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        EventResponse response = eventService.publish(request, normaliseKey(idempotencyKey));

        if (response.duplicate()) {
            return ResponseEntity.ok(response);
        }

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .location(URI.create("/api/events/" + response.id()))
            .body(response);
    }

    @GetMapping("/{eventId}")
    public EventResponse get(@PathVariable UUID eventId)
    {
        return eventService.get(eventId);
    }

    /** Treats a blank header as absent and rejects keys longer than the database column. */
    private String normaliseKey(String idempotencyKey)
    {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        if (idempotencyKey.length() > 255) {
            throw new IllegalArgumentException("Idempotency-Key must be 255 characters or fewer");
        }
        return idempotencyKey;
    }
}
