package com.pigeonpost.config;

import com.pigeonpost.delivery.BackoffPolicy;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.random.RandomGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Shared infrastructure beans. */
@Configuration
public class AppConfig
{
    /** One clock for the whole app so tests can control time. */
    @Bean
    public Clock clock()
    {
        return Clock.systemUTC();
    }

    /**
     * HTTP client used to call receivers. Redirects are never followed: a receiver that
     * redirects could otherwise bounce us to an internal address we validated against.
     */
    @Bean
    public HttpClient webhookHttpClient()
    {
        return HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    }

    @Bean
    public BackoffPolicy backoffPolicy(PigeonPostProperties properties)
    {
        PigeonPostProperties.Delivery delivery = properties.delivery();
        return new BackoffPolicy(delivery.baseDelay(), delivery.maxDelay(), RandomGenerator.getDefault());
    }
}
