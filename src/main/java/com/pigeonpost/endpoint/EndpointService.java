package com.pigeonpost.endpoint;

import com.pigeonpost.common.NotFoundException;
import com.pigeonpost.endpoint.EndpointDtos.CreateEndpointRequest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Business rules for registering, listing and disabling receiver endpoints. */
@Service
public class EndpointService
{
    private static final String SECRET_PREFIX = "whsec_";
    private static final int SECRET_BYTES = 32;

    private final WebhookEndpointRepository endpointRepository;
    private final UrlGuard urlGuard;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public EndpointService(WebhookEndpointRepository endpointRepository, UrlGuard urlGuard, Clock clock)
    {
        this.endpointRepository = endpointRepository;
        this.urlGuard = urlGuard;
        this.clock = clock;
    }

    @Transactional
    public WebhookEndpoint create(CreateEndpointRequest request)
    {
        String targetUrl = request.url().trim();
        urlGuard.assertSafe(targetUrl);

        // No subscriptions given means "send me everything"
        List<String> subscriptions = request.eventTypes() == null || request.eventTypes().isEmpty()
            ? List.of("*")
            : request.eventTypes();

        WebhookEndpoint endpoint = new WebhookEndpoint(
            UUID.randomUUID(),
            targetUrl,
            request.description(),
            generateSigningSecret(),
            String.join(",", subscriptions),
            clock.instant()
        );

        return endpointRepository.save(endpoint);
    }

    @Transactional(readOnly = true)
    public List<WebhookEndpoint> list()
    {
        return endpointRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public WebhookEndpoint get(UUID endpointId)
    {
        return endpointRepository.findById(endpointId)
            .orElseThrow(() -> new NotFoundException("Endpoint " + endpointId + " not found"));
    }

    /** Pausing an endpoint stops new events; deliveries already queued are marked DEAD when they come due. */
    @Transactional
    public WebhookEndpoint setActive(UUID endpointId, boolean active)
    {
        WebhookEndpoint endpoint = get(endpointId);
        endpoint.setActive(active);
        return endpoint;
    }

    /** Deleting an endpoint also removes its deliveries and attempt logs (database cascade). */
    @Transactional
    public void delete(UUID endpointId)
    {
        WebhookEndpoint endpoint = get(endpointId);
        endpointRepository.delete(endpoint);
    }

    /** 256 random bits, URL-safe, with a prefix so leaked secrets are easy to spot in logs and scanners. */
    private String generateSigningSecret()
    {
        byte[] randomBytes = new byte[SECRET_BYTES];
        secureRandom.nextBytes(randomBytes);
        return SECRET_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }
}
