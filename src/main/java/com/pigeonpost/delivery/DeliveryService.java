package com.pigeonpost.delivery;

import com.pigeonpost.common.ConflictException;
import com.pigeonpost.common.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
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
    private final Clock clock;

    public DeliveryService(
        DeliveryRepository deliveryRepository,
        DeliveryAttemptRepository attemptRepository,
        Clock clock
    ) {
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
        this.clock = clock;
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
