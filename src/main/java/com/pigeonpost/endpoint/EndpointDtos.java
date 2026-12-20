package com.pigeonpost.endpoint;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for the endpoint API. */
public final class EndpointDtos
{
    /** Allows "*", "order.created" and "order.*" style patterns. */
    public static final String SUBSCRIPTION_PATTERN = "^(\\*|[a-z0-9_]+(\\.[a-z0-9_]+)*(\\.\\*)?)$";

    private EndpointDtos()
    {
    }

    public record CreateEndpointRequest(
        @NotBlank @Size(max = 2048) String url,
        @Size(max = 255) String description,
        /* Omit or send an empty list to subscribe to every event */
        List<@NotBlank @Pattern(regexp = SUBSCRIPTION_PATTERN,
            message = "must look like '*', 'order.created' or 'order.*'") String> eventTypes
    ) {
    }

    public record UpdateEndpointRequest(@NotNull Boolean active)
    {
    }

    /** The signing secret is only included in the response to creation, so it is never readable later. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EndpointResponse(
        UUID id,
        String url,
        String description,
        List<String> eventTypes,
        boolean active,
        Instant createdAt,
        String signingSecret
    ) {
        public static EndpointResponse from(WebhookEndpoint endpoint)
        {
            return build(endpoint, null);
        }

        public static EndpointResponse fromWithSecret(WebhookEndpoint endpoint)
        {
            return build(endpoint, endpoint.getSigningSecret());
        }

        private static EndpointResponse build(WebhookEndpoint endpoint, String secretToReveal)
        {
            return new EndpointResponse(
                endpoint.getId(),
                endpoint.getUrl(),
                endpoint.getDescription(),
                Arrays.asList(endpoint.getEventTypes().split(",")),
                endpoint.isActive(),
                endpoint.getCreatedAt(),
                secretToReveal
            );
        }
    }
}
