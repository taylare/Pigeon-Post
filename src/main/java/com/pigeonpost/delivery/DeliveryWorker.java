package com.pigeonpost.delivery;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Polls the queue on a fixed delay. Because claiming uses SKIP LOCKED, you can run several
 * copies of the app and they will share the work without double-sending.
 *
 * Set pigeonpost.delivery.worker-enabled=false to turn polling off for an instance
 * (the tests do this and call DeliveryProcessor directly).
 */
@Component
@ConditionalOnProperty(
    name = "pigeonpost.delivery.worker-enabled",
    havingValue = "true",
    matchIfMissing = true
)
public class DeliveryWorker
{
    private static final Logger log = LoggerFactory.getLogger(DeliveryWorker.class);

    private final DeliveryProcessor processor;

    public DeliveryWorker(DeliveryProcessor processor)
    {
        this.processor = processor;
    }

    /** fixedDelay waits for the previous poll to finish, so polls never overlap on one instance. */
    @Scheduled(fixedDelayString = "${pigeonpost.delivery.poll-interval}")
    public void poll()
    {
        try {
            int attempted = processor.processDueBatch();
            if (attempted > 0) {
                log.debug("Attempted {} deliveries", attempted);
            }
        } catch (RuntimeException e) {
            // Keep the schedule alive through transient database errors
            log.error("Delivery poll failed", e);
        }
    }
}
