package com.pigeonpost.delivery;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID>
{
    /**
     * Locks and returns deliveries that are due.
     *
     * FOR UPDATE SKIP LOCKED is what lets several workers (or several app instances) share
     * one queue: a row another worker has locked is skipped rather than waited for, so no two
     * workers ever claim the same delivery and nobody blocks.
     *
     * Must be called inside a transaction; the locks last until it commits.
     */
    @Query(value = """
        SELECT * FROM webhook_delivery
        WHERE status = 'PENDING' AND next_attempt_at <= :now
        ORDER BY next_attempt_at
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<Delivery> claimDue(@Param("now") Instant now, @Param("batchSize") int batchSize);

    Page<Delivery> findByStatus(DeliveryStatus status, Pageable pageable);

    Page<Delivery> findByEndpointId(UUID endpointId, Pageable pageable);

    Page<Delivery> findByEndpointIdAndStatus(UUID endpointId, DeliveryStatus status, Pageable pageable);

    long countByEventId(UUID eventId);

    long countByStatus(DeliveryStatus status);
}
