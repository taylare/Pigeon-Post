package com.pigeonpost;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base class that gives integration tests a real PostgreSQL (SKIP LOCKED is Postgres behaviour,
 * so an in-memory database would not prove anything).
 *
 * By default a throwaway container is started with Testcontainers, which needs Docker.
 * Where Docker is unavailable, point the tests at an existing empty database instead:
 *
 *   TEST_DB_URL=jdbc:postgresql://localhost:5432/webhooks TEST_DB_USER=postgres mvn test
 */
public abstract class PostgresIntegrationTest
{
    private static PostgreSQLContainer<?> container;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry)
    {
        String externalUrl = System.getenv("TEST_DB_URL");

        if (externalUrl != null && !externalUrl.isBlank()) {
            registry.add("spring.datasource.url", () -> externalUrl);
            registry.add("spring.datasource.username", () -> envOrDefault("TEST_DB_USER", "postgres"));
            registry.add("spring.datasource.password", () -> envOrDefault("TEST_DB_PASSWORD", ""));
            return;
        }

        synchronized (PostgresIntegrationTest.class) {
            if (container == null) {
                container = new PostgreSQLContainer<>("postgres:16-alpine");
                container.start();
            }
        }
        registry.add("spring.datasource.url", container::getJdbcUrl);
        registry.add("spring.datasource.username", container::getUsername);
        registry.add("spring.datasource.password", container::getPassword);
    }

    private static String envOrDefault(String name, String fallback)
    {
        String value = System.getenv(name);
        return value == null ? fallback : value;
    }
}
