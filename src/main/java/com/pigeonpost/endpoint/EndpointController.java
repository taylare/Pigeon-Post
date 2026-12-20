package com.pigeonpost.endpoint;

import com.pigeonpost.endpoint.EndpointDtos.CreateEndpointRequest;
import com.pigeonpost.endpoint.EndpointDtos.EndpointResponse;
import com.pigeonpost.endpoint.EndpointDtos.UpdateEndpointRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/endpoints")
public class EndpointController
{
    private final EndpointService endpointService;

    public EndpointController(EndpointService endpointService)
    {
        this.endpointService = endpointService;
    }

    /** Registers a receiver. The response is the only time the signing secret is shown. */
    @PostMapping
    public ResponseEntity<EndpointResponse> create(@Valid @RequestBody CreateEndpointRequest request)
    {
        WebhookEndpoint created = endpointService.create(request);

        return ResponseEntity
            .created(URI.create("/api/endpoints/" + created.getId()))
            .body(EndpointResponse.fromWithSecret(created));
    }

    @GetMapping
    public List<EndpointResponse> list()
    {
        return endpointService.list().stream().map(EndpointResponse::from).toList();
    }

    @GetMapping("/{endpointId}")
    public EndpointResponse get(@PathVariable UUID endpointId)
    {
        return EndpointResponse.from(endpointService.get(endpointId));
    }

    /** Pause or resume an endpoint. */
    @PatchMapping("/{endpointId}")
    public EndpointResponse update(
        @PathVariable UUID endpointId,
        @Valid @RequestBody UpdateEndpointRequest request
    ) {
        return EndpointResponse.from(endpointService.setActive(endpointId, request.active()));
    }

    @DeleteMapping("/{endpointId}")
    public ResponseEntity<Void> delete(@PathVariable UUID endpointId)
    {
        endpointService.delete(endpointId);
        return ResponseEntity.noContent().build();
    }
}
