package com.pigeonpost.stats;

import com.pigeonpost.delivery.DeliveryRepository;
import com.pigeonpost.delivery.DeliveryStatus;
import com.pigeonpost.endpoint.WebhookEndpointRepository;
import com.pigeonpost.event.WebhookEventRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Counts for the dashboard overview. Each figure is a cheap COUNT query. */
@Service
public class StatsService
{
    private static final Duration RECENT_WINDOW = Duration.ofHours(24);

    private final DeliveryRepository deliveryRepository;
    private final WebhookEndpointRepository endpointRepository;
    private final WebhookEventRepository eventRepository;
    private final Clock clock;

    public StatsService(
        DeliveryRepository deliveryRepository,
        WebhookEndpointRepository endpointRepository,
        WebhookEventRepository eventRepository,
        Clock clock
    ) {
        this.deliveryRepository = deliveryRepository;
        this.endpointRepository = endpointRepository;
        this.eventRepository = eventRepository;
        this.clock = clock;
    }

    /**
     * @param pending         deliveries waiting for a first or next attempt
     * @param succeeded       deliveries the receiver acknowledged
     * @param dead            deliveries that ran out of attempts and can be replayed
     * @param activeEndpoints receivers that currently get new events
     * @param totalEndpoints  all registered receivers, including paused ones
     * @param eventsLast24h   events published in the last 24 hours
     */
    public record StatsResponse(
        long pending,
        long succeeded,
        long dead,
        long activeEndpoints,
        long totalEndpoints,
        long eventsLast24h
    ) {
    }

    @Transactional(readOnly = true)
    public StatsResponse current()
    {
        return new StatsResponse(
            deliveryRepository.countByStatus(DeliveryStatus.PENDING),
            deliveryRepository.countByStatus(DeliveryStatus.SUCCEEDED),
            deliveryRepository.countByStatus(DeliveryStatus.DEAD),
            endpointRepository.countByActive(true),
            endpointRepository.count(),
            eventRepository.countByCreatedAtAfter(clock.instant().minus(RECENT_WINDOW))
        );
    }
}
