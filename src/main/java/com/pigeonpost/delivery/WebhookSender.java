package com.pigeonpost.delivery;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pigeonpost.config.PigeonPostProperties;
import com.pigeonpost.endpoint.UnsafeTargetException;
import com.pigeonpost.endpoint.UrlGuard;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Makes the actual HTTP call for one delivery attempt. Never throws: every problem
 * (timeout, refused connection, blocked address) is returned as a failed SendResult
 * so the caller can log the attempt and schedule a retry.
 */
@Component
public class WebhookSender
{
    private static final Logger log = LoggerFactory.getLogger(WebhookSender.class);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final PayloadSigner payloadSigner;
    private final UrlGuard urlGuard;
    private final Clock clock;
    private final Duration requestTimeout;

    public WebhookSender(
        HttpClient httpClient,
        ObjectMapper objectMapper,
        PayloadSigner payloadSigner,
        UrlGuard urlGuard,
        Clock clock,
        PigeonPostProperties properties
    ) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.payloadSigner = payloadSigner;
        this.urlGuard = urlGuard;
        this.clock = clock;
        this.requestTimeout = properties.delivery().requestTimeout();
    }

    public SendResult send(DeliveryJob job)
    {
        Instant startedAt = clock.instant();

        try {
            // Re-check at send time in case the host name now points somewhere internal
            urlGuard.assertSafe(job.endpointUrl());

            String body = buildBody(job);
            long timestampSeconds = startedAt.getEpochSecond();
            String signature = payloadSigner.sign(job.signingSecret(), timestampSeconds, body);

            HttpRequest request = HttpRequest.newBuilder(URI.create(job.endpointUrl()))
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .header("User-Agent", "PigeonPost/0.1")
                .header("Pigeon-Signature", signature)
                .header("Pigeon-Event-Id", job.eventId().toString())
                .header("Pigeon-Event-Type", job.eventType())
                .header("Pigeon-Delivery-Id", job.deliveryId().toString())
                .header("Pigeon-Attempt", String.valueOf(job.attemptNumber()))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

            // The response body is ignored; only the status code matters
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());

            return SendResult.fromResponse(response.statusCode(), elapsedMillis(startedAt));
        } catch (UnsafeTargetException e) {
            return SendResult.failure("Blocked: " + e.getMessage(), elapsedMillis(startedAt));
        } catch (InterruptedException e) {
            // Restore the flag so the worker thread can shut down cleanly
            Thread.currentThread().interrupt();
            return SendResult.failure("Interrupted while sending", elapsedMillis(startedAt));
        } catch (IOException | RuntimeException e) {
            log.debug("Delivery {} attempt {} failed", job.deliveryId(), job.attemptNumber(), e);
            return SendResult.failure(e.getClass().getSimpleName() + ": " + e.getMessage(), elapsedMillis(startedAt));
        }
    }

    /** Wraps the client's data in an envelope so receivers get the event identity along with it. */
    private String buildBody(DeliveryJob job) throws JsonProcessingException
    {
        ObjectNode envelope = objectMapper.createObjectNode();
        envelope.put("id", job.eventId().toString());
        envelope.put("type", job.eventType());
        envelope.put("createdAt", job.eventCreatedAt().toString());
        envelope.set("data", objectMapper.readTree(job.payload()));

        return objectMapper.writeValueAsString(envelope);
    }

    private long elapsedMillis(Instant startedAt)
    {
        return Duration.between(startedAt, clock.instant()).toMillis();
    }
}
