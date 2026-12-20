package com.pigeonpost;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Pigeon Post: a webhook delivery service.
 *
 * Other apps register an endpoint URL, publish events, and Pigeon Post makes sure each
 * subscribed endpoint receives a signed copy, retrying with backoff and parking
 * permanently failing deliveries in a dead-letter state.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class PigeonPostApplication
{
    public static void main(String[] args)
    {
        SpringApplication.run(PigeonPostApplication.class, args);
    }
}
