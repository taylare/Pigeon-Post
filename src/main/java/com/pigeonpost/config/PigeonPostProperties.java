package com.pigeonpost.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * All tunable settings, bound from the "pigeonpost" prefix in application.yml.
 * Validation runs at startup, so a missing API key stops the app instead of
 * leaving the API unprotected.
 *
 * @param apiKey              shared secret clients send in the X-API-Key header
 * @param allowPrivateTargets when false, endpoint URLs that resolve to private or loopback
 *                            addresses are rejected (SSRF protection); only enable for local testing
 * @param delivery            settings for the delivery worker
 */
@Validated
@ConfigurationProperties(prefix = "pigeonpost")
public record PigeonPostProperties(
    @NotBlank String apiKey,
    boolean allowPrivateTargets,
    @Valid @NotNull Delivery delivery
) {

    /**
     * @param workerEnabled  whether this instance polls for due deliveries
     * @param maxAttempts    total attempts before a delivery is moved to DEAD
     * @param baseDelay      delay before the second attempt, doubled for each later attempt
     * @param maxDelay       upper bound for the backoff delay
     * @param requestTimeout how long to wait for the receiver to answer one request
     * @param batchSize      maximum deliveries claimed per poll
     * @param pollInterval   pause between polls
     * @param leaseDuration  how long a claimed delivery is hidden from other workers; if a worker
     *                       crashes mid-send, the delivery becomes due again after this time
     */
    public record Delivery(
        boolean workerEnabled,
        @Positive int maxAttempts,
        @NotNull Duration baseDelay,
        @NotNull Duration maxDelay,
        @NotNull Duration requestTimeout,
        @Positive int batchSize,
        @NotNull Duration pollInterval,
        @NotNull Duration leaseDuration
    ) {
    }
}
