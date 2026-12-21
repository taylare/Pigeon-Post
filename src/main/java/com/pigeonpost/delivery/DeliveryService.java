package com.pigeonpost.delivery;

import com.pigeonpost.common.ConflictException;
import com.pigeonpost.common.NotFoundException;
import com.pigeonpost.delivery.DeliveryDtos.DeliveryResponse;
import com.pigeonpost.endpoint.WebhookEndpoint;
import com.pigeonpost.endpoint.WebhookEndpointRepository;
import com.pigeonpost.event.WebhookEvent;
import com.pigeonpost.event.WebhookEventRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read access to the delivery log, plus manual retry of dead-lettered deliveries. */
@Service
public class DeliveryService
{
    private final DeliveryRepository deliveryRepository;
    private final DeliveryAttemptRepository attemptRepository;
    private final WebhookEventRepository eventRepository;
    private final WebhookEndpointRepository endpointRepository;
    private final Clock clock;

    public DeliveryService(
        DeliveryRepository deliveryRepository,
        DeliveryAttemptRepository attemptRepository,
        WebhookEventRepository eventRepository,
        WebhookEndpointRepository endpointRepository,
        Clock clock
    ) {
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
        this.eventRepository = eventRepository;
        this.endpointRepository = endpointRepository;
        this.clock = clock;
    }

    /**
     * Turns deliveries into API responses that include the event type and receiver URL.
     * Uses two queries for the whole list rather than two per row.
     */
    @Transactional(readOnly = true)
    public List<DeliveryResponse> describe(List<Delivery> deliveries)
    {
        Set<UUID> eventIds = deliveries.stream().map(Delivery::getEventId).collect(Collectors.toSet());
        Set<UUID> endpointIds = deliveries.stream().map(Delivery::getEndpointId).collect(Collectors.toSet());

        Map<UUID, String> eventTypes = eventRepository.findAllById(eventIds).stream()
            .collect(Collectors.toMap(WebhookEvent::getId, WebhookEvent::getEventType));
        Map<UUID, String> endpointUrls = endpointRepository.findAllById(endpointIds).stream()
            .collect(Collectors.toMap(WebhookEndpoint::getId, WebhookEndpoint::getUrl));

        return deliveries.stream()
            .map(delivery -> DeliveryResponse.from(
                delivery,
                eventTypes.get(delivery.getEventId()),
                endpointUrls.get(delivery.getEndpointId())
            ))
            .toList();
    }

    /** Lists deliveries, optionally narrowed by endpoint and/or status. */
    @Transactional(readOnly = true)
    public Page<Delivery> list(UUID endpointId, DeliveryStatus status, Pageable pageable)
    {
        if (endpointId != null && status != null) {
            return deliveryRepository.findByEndpointIdAndStatus(endpointId, status, pageable);
        }
        if (endpointId != null) {
            return deliveryRepository.findByEndpointId(endpointId, pageable);
        }
        if (status != null) {
            return deliveryRepository.findByStatus(status, pageable);
        }
        return deliveryRepository.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public Delivery get(UUID deliveryId)
    {
        return deliveryRepository.findById(deliveryId)
            .orElseThrow(() -> new NotFoundException("Delivery " + deliveryId + " not found"));
    }

    @Transactional(readOnly = true)
    public List<DeliveryAttempt> attempts(UUID deliveryId)
    {
        // Confirms the delivery exists so an unknown id is a 404 rather than an empty list
        get(deliveryId);
        return attemptRepository.findByDeliveryIdOrderByAttemptNumberAsc(deliveryId);
    }

    /**
     * Gives a dead delivery a fresh set of attempts, starting now. The old attempt log is kept.
     *
     * @throws ConflictException if the delivery is not dead
     */
    @Transactional
    public Delivery retry(UUID deliveryId)
    {
        Delivery delivery = get(deliveryId);

        if (delivery.getStatus() != DeliveryStatus.DEAD) {
            throw new ConflictException("Only dead deliveries can be retried; this one is " + delivery.getStatus());
        }

        Instant now = clock.instant();
        delivery.setStatus(DeliveryStatus.PENDING);
        delivery.setAttemptCount(0);
        delivery.setNextAttemptAt(now);
        delivery.setLastError(null);
        delivery.setUpdatedAt(now);

        return delivery;
    }
}
