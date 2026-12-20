package com.pigeonpost.delivery;

import com.pigeonpost.config.PigeonPostProperties;
import com.pigeonpost.endpoint.WebhookEndpoint;
import com.pigeonpost.endpoint.WebhookEndpointRepository;
import com.pigeonpost.event.WebhookEvent;
import com.pigeonpost.event.WebhookEventRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The heart of the service. One call to processDueBatch does three things:
 *
 * 1. CLAIM   (short transaction): lock due deliveries with SKIP LOCKED and push their
 *            next_attempt_at forward as a lease, then commit. The lease means a worker
 *            that crashes mid-send does not lose the delivery; it simply becomes due again.
 * 2. SEND    (no transaction): call the receivers in parallel on virtual threads.
 * 3. RECORD  (short transaction per delivery): write the attempt log and move the delivery
 *            to SUCCEEDED, back to PENDING with a backoff delay, or to DEAD.
 *
 * Delivery is "at least once": if a worker dies after the receiver answered but before the
 * result was saved, the retry will send the event again. Receivers should use the
 * Pigeon-Event-Id header to ignore duplicates.
 */
@Service
public class DeliveryProcessor
{
    private static final Logger log = LoggerFactory.getLogger(DeliveryProcessor.class);

    private final DeliveryRepository deliveryRepository;
    private final DeliveryAttemptRepository attemptRepository;
    private final WebhookEndpointRepository endpointRepository;
    private final WebhookEventRepository eventRepository;
    private final WebhookSender sender;
    private final BackoffPolicy backoffPolicy;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final int maxAttempts;
    private final int batchSize;
    private final Duration leaseDuration;

    public DeliveryProcessor(
        DeliveryRepository deliveryRepository,
        DeliveryAttemptRepository attemptRepository,
        WebhookEndpointRepository endpointRepository,
        WebhookEventRepository eventRepository,
        WebhookSender sender,
        BackoffPolicy backoffPolicy,
        TransactionTemplate transactionTemplate,
        Clock clock,
        PigeonPostProperties properties
    ) {
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
        this.endpointRepository = endpointRepository;
        this.eventRepository = eventRepository;
        this.sender = sender;
        this.backoffPolicy = backoffPolicy;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.maxAttempts = properties.delivery().maxAttempts();
        this.batchSize = properties.delivery().batchSize();
        this.leaseDuration = properties.delivery().leaseDuration();
    }

    /**
     * Claims and attempts one batch of due deliveries.
     *
     * @return how many deliveries were attempted (0 means the queue was idle)
     */
    public int processDueBatch()
    {
        List<DeliveryJob> jobs = claimBatch();
        if (jobs.isEmpty()) {
            return 0;
        }

        // Closing the executor waits for every submitted task, so the batch is finished on return
        try (ExecutorService virtualThreads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (DeliveryJob job : jobs) {
                virtualThreads.submit(() -> attemptAndRecord(job));
            }
        }

        return jobs.size();
    }

    /** Step 1: lock due rows, lease them, and copy out what the sender needs. */
    private List<DeliveryJob> claimBatch()
    {
        List<DeliveryJob> claimedJobs = transactionTemplate.execute(status -> {
            Instant now = clock.instant();
            List<Delivery> dueDeliveries = deliveryRepository.claimDue(now, batchSize);
            List<DeliveryJob> jobs = new ArrayList<>();

            for (Delivery delivery : dueDeliveries) {
                WebhookEndpoint endpoint = endpointRepository.findById(delivery.getEndpointId()).orElse(null);
                WebhookEvent event = eventRepository.findById(delivery.getEventId()).orElse(null);

                // Foreign keys cascade, so this should not happen, but never loop on a broken row
                if (endpoint == null || event == null) {
                    markDead(delivery, "Endpoint or event no longer exists", now);
                    continue;
                }

                // The endpoint was paused after this delivery was queued
                if (!endpoint.isActive()) {
                    markDead(delivery, "Endpoint is paused; retry once it is resumed", now);
                    continue;
                }

                // Lease: hide this row from other workers until the lease runs out
                delivery.setNextAttemptAt(now.plus(leaseDuration));
                delivery.setUpdatedAt(now);

                jobs.add(new DeliveryJob(
                    delivery.getId(),
                    event.getId(),
                    event.getEventType(),
                    event.getPayload(),
                    event.getCreatedAt(),
                    endpoint.getUrl(),
                    endpoint.getSigningSecret(),
                    delivery.getAttemptCount() + 1
                ));
            }

            return jobs;
        });

        return claimedJobs == null ? List.of() : claimedJobs;
    }

    /** Steps 2 and 3 for one delivery. Catches everything so one bad delivery cannot stop the batch. */
    private void attemptAndRecord(DeliveryJob job)
    {
        try {
            SendResult result = sender.send(job);
            recordResult(job, result);
        } catch (RuntimeException e) {
            // The lease will expire and the delivery will be tried again
            log.error("Could not process delivery {}", job.deliveryId(), e);
        }
    }

    private void recordResult(DeliveryJob job, SendResult result)
    {
        transactionTemplate.executeWithoutResult(status -> {
            Delivery delivery = deliveryRepository.findById(job.deliveryId()).orElse(null);

            // Deleted while we were sending, or already settled by someone else
            if (delivery == null || delivery.getStatus() != DeliveryStatus.PENDING) {
                return;
            }

            Instant now = clock.instant();

            attemptRepository.save(new DeliveryAttempt(
                UUID.randomUUID(),
                delivery.getId(),
                job.attemptNumber(),
                result.statusCode(),
                result.error(),
                result.durationMs(),
                now
            ));

            delivery.setAttemptCount(job.attemptNumber());
            delivery.setLastStatusCode(result.statusCode());
            delivery.setLastError(result.error());
            delivery.setUpdatedAt(now);

            if (result.success()) {
                delivery.setStatus(DeliveryStatus.SUCCEEDED);
            } else if (job.attemptNumber() >= maxAttempts) {
                delivery.setStatus(DeliveryStatus.DEAD);
                log.warn("Delivery {} is dead after {} attempts", delivery.getId(), job.attemptNumber());
            } else {
                Duration wait = backoffPolicy.delayAfterAttempt(job.attemptNumber());
                delivery.setNextAttemptAt(now.plus(wait));
            }
        });
    }

    private void markDead(Delivery delivery, String reason, Instant now)
    {
        delivery.setStatus(DeliveryStatus.DEAD);
        delivery.setLastError(reason);
        delivery.setUpdatedAt(now);
    }
}
