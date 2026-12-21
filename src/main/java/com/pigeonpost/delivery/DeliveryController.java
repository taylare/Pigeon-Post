package com.pigeonpost.delivery;

import com.pigeonpost.common.PageResponse;
import com.pigeonpost.delivery.DeliveryDtos.AttemptResponse;
import com.pigeonpost.delivery.DeliveryDtos.DeliveryResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/deliveries")
public class DeliveryController
{
    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService)
    {
        this.deliveryService = deliveryService;
    }

    /** Newest first. Filter with ?status=DEAD and/or ?endpointId=... ; page with ?page=0&size=20. */
    @GetMapping
    public PageResponse<DeliveryResponse> list(
        @RequestParam(required = false) UUID endpointId,
        @RequestParam(required = false) DeliveryStatus status,
        @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        Page<Delivery> page = deliveryService.list(endpointId, status, pageable);

        return PageResponse.of(page, deliveryService.describe(page.getContent()));
    }

    @GetMapping("/{deliveryId}")
    public DeliveryResponse get(@PathVariable UUID deliveryId)
    {
        return deliveryService.describe(List.of(deliveryService.get(deliveryId))).get(0);
    }

    /** The delivery log: every HTTP attempt in order, with status code, error and timing. */
    @GetMapping("/{deliveryId}/attempts")
    public List<AttemptResponse> attempts(@PathVariable UUID deliveryId)
    {
        return deliveryService.attempts(deliveryId).stream().map(AttemptResponse::from).toList();
    }

    /** Replays a dead delivery. Returns 409 if the delivery is not dead. */
    @PostMapping("/{deliveryId}/retry")
    public DeliveryResponse retry(@PathVariable UUID deliveryId)
    {
        return deliveryService.describe(List.of(deliveryService.retry(deliveryId))).get(0);
    }
}
