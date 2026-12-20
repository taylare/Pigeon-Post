package com.pigeonpost.event;

import com.pigeonpost.common.NotFoundException;
import com.pigeonpost.delivery.Delivery;
import com.pigeonpost.delivery.DeliveryRepository;
import com.pigeonpost.endpoint.EventTypeMatcher;
import com.pigeonpost.endpoint.WebhookEndpoint;
import com.pigeonpost.endpoint.WebhookEndpointRepository;
import com.pigeonpost.event.EventDtos.EventResponse;
import com.pigeonpost.event.EventDtos.PublishEventRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Accepts events and fans them out: one delivery row per active endpoint whose
 * subscriptions match the event type. The HTTP calls happen later, in the worker.
 */
@Service
public class EventService
{
    /** Receivers usually reject large bodies, so refuse them up front. */
    private static final int MAX_PAYLOAD_CHARACTERS = 256 * 1024;

    private final WebhookEventRepository eventRepository;
    private final WebhookEndpointRepository endpointRepository;
    private final DeliveryRepository deliveryRepository;
    private final Clock clock;

    public EventService(
        WebhookEventRepository eventRepository,
        WebhookEndpointRepository endpointRepository,
        DeliveryRepository deliveryRepository,
        Clock clock
    ) {
        this.eventRepository = eventRepository;
        this.endpointRepository = endpointRepository;
        this.deliveryRepository = deliveryRepository;
        this.clock = clock;
    }

    /**
     * Stores the event and queues its deliveries in one transaction, so an event is never
     * saved without its deliveries (or the other way round).
     *
     * @param idempotencyKey optional client-chosen key; repeating a key returns the original event
     */
    @Transactional
    public EventResponse publish(PublishEventRequest request, String idempotencyKey)
    {
        String payload = request.data().toString();
        if (payload.length() > MAX_PAYLOAD_CHARACTERS) {
            throw new IllegalArgumentException("Event data must be under " + MAX_PAYLOAD_CHARACTERS + " characters");
        }

        // A repeated key means the client is retrying; hand back the first result without queueing again
        if (idempotencyKey != null) {
            Optional<WebhookEvent> existing = eventRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                WebhookEvent original = existing.get();
                int originalDeliveries = (int) deliveryRepository.countByEventId(original.getId());
                return toResponse(original, originalDeliveries, true);
            }
        }

        Instant now = clock.instant();
        WebhookEvent event = eventRepository.save(
            new WebhookEvent(UUID.randomUUID(), request.type(), payload, idempotencyKey, now)
        );

        List<Delivery> deliveries = endpointRepository.findByActiveTrue().stream()
            .filter(endpoint -> EventTypeMatcher.matches(endpoint.getEventTypes(), event.getEventType()))
            .map(WebhookEndpoint::getId)
            .map(endpointId -> new Delivery(UUID.randomUUID(), event.getId(), endpointId, now))
            .toList();
        deliveryRepository.saveAll(deliveries);

        return toResponse(event, deliveries.size(), false);
    }

    @Transactional(readOnly = true)
    public EventResponse get(UUID eventId)
    {
        WebhookEvent event = eventRepository.findById(eventId)
            .orElseThrow(() -> new NotFoundException("Event " + eventId + " not found"));
        int deliveryCount = (int) deliveryRepository.countByEventId(eventId);
        return toResponse(event, deliveryCount, false);
    }

    private EventResponse toResponse(WebhookEvent event, int deliveriesCreated, boolean duplicate)
    {
        return new EventResponse(
            event.getId(),
            event.getEventType(),
            event.getCreatedAt(),
            deliveriesCreated,
            duplicate
        );
    }
}
