package com.pigeonpost.stats;

import com.pigeonpost.stats.StatsService.StatsResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stats")
public class StatsController
{
    private final StatsService statsService;

    public StatsController(StatsService statsService)
    {
        this.statsService = statsService;
    }

    /** Headline numbers for the dashboard: delivery counts by status, receivers and recent events. */
    @GetMapping
    public StatsResponse get()
    {
        return statsService.current();
    }
}
