package com.pigeonpost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pigeonpost.delivery.DeliveryProcessor;
import com.pigeonpost.delivery.PayloadSigner;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end tests against a real PostgreSQL and a real (in-process) HTTP receiver.
 * The scheduled worker is switched off; tests call the processor directly so timing is exact.
 *
 * Settings: 3 attempts and zero backoff, so a failing delivery is retried on the very next
 * poll. Small batches make the concurrency test genuinely contended.
 */
@SpringBootTest(properties = {
    "pigeonpost.api-key=test-key",
    "pigeonpost.allow-private-targets=true",
    "pigeonpost.delivery.worker-enabled=false",
    "pigeonpost.delivery.max-attempts=3",
    "pigeonpost.delivery.base-delay=PT0S",
    "pigeonpost.delivery.max-delay=PT0S",
    "pigeonpost.delivery.request-timeout=PT2S",
    "pigeonpost.delivery.batch-size=5",
    "pigeonpost.delivery.poll-interval=PT1H",
    "pigeonpost.delivery.lease-duration=PT1M"
})
@AutoConfigureMockMvc
class WebhookFlowIntegrationTest extends PostgresIntegrationTest
{
    private static final String API_KEY = "test-key";

    private static TestReceiver receiver;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DeliveryProcessor processor;

    @Autowired
    private JdbcTemplate jdbc;

    private final PayloadSigner signer = new PayloadSigner();

    @BeforeAll
    static void startReceiver() throws Exception
    {
        receiver = new TestReceiver();
    }

    @AfterAll
    static void stopReceiver()
    {
        receiver.close();
    }

    @BeforeEach
    void resetState()
    {
        jdbc.execute("TRUNCATE delivery_attempt, webhook_delivery, webhook_event, webhook_endpoint CASCADE");
        receiver.clear();
        receiver.respondWith(200);
    }

    // ---------------------------------------------------------------- security

    @Test
    void requestsWithoutAValidApiKeyAreRejected() throws Exception
    {
        mockMvc.perform(get("/api/endpoints")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/endpoints").header("X-API-Key", "wrong")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void healthProbeIsPublic() throws Exception
    {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void demoPageIsPublicButTheApiStaysLocked() throws Exception
    {
        // The static demo and docs page needs no key
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/dashboard.html")).andExpect(status().isOk());
        mockMvc.perform(get("/favicon.svg")).andExpect(status().isOk());

        // Opening up the page must not open up anything else
        mockMvc.perform(get("/api/deliveries")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/some-other-path")).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------- happy path

    @Test
    void publishedEventIsDeliveredWithAValidSignature() throws Exception
    {
        JsonNode endpoint = createEndpoint(receiver.url(), List.of("order.*"));
        String secret = endpoint.get("signingSecret").asText();

        JsonNode event = publish("order.created", "{\"orderId\":42}", null, 201);
        assertThat(event.get("deliveriesCreated").asInt()).isEqualTo(1);

        assertThat(processor.processDueBatch()).isEqualTo(1);

        assertThat(receiver.requests()).hasSize(1);
        TestReceiver.ReceivedRequest received = receiver.requests().get(0);

        // The receiver can prove the request is genuine using only the shared secret
        boolean signatureValid = signer.verify(
            secret, received.signatureHeader(), received.body(), Instant.now().getEpochSecond(), 300
        );
        assertThat(signatureValid).isTrue();

        // The body is an envelope carrying the event identity plus the client's data
        JsonNode body = objectMapper.readTree(received.body());
        assertThat(body.get("id").asText()).isEqualTo(event.get("id").asText());
        assertThat(body.get("type").asText()).isEqualTo("order.created");
        assertThat(body.get("data").get("orderId").asInt()).isEqualTo(42);
        assertThat(received.attempt()).isEqualTo("1");

        JsonNode delivery = getJson("/api/deliveries").get("items").get(0);
        assertThat(delivery.get("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(delivery.get("attemptCount").asInt()).isEqualTo(1);

        // Lists and single lookups name the event type and receiver, so clients need no extra calls
        assertThat(delivery.get("eventType").asText()).isEqualTo("order.created");
        assertThat(delivery.get("endpointUrl").asText()).isEqualTo(receiver.url());
        JsonNode single = getJson("/api/deliveries/" + delivery.get("id").asText());
        assertThat(single.get("eventType").asText()).isEqualTo("order.created");

        JsonNode attempts = getJson("/api/deliveries/" + delivery.get("id").asText() + "/attempts");
        assertThat(attempts).hasSize(1);
        assertThat(attempts.get(0).get("statusCode").asInt()).isEqualTo(200);
    }

    @Test
    void statsCountDeliveriesByStatusAndRequireTheKey() throws Exception
    {
        mockMvc.perform(get("/api/stats")).andExpect(status().isUnauthorized());

        createEndpoint(receiver.url(), List.of("order.*"));
        publish("order.created", "{\"n\":1}", null, 201);
        publish("order.created", "{\"n\":2}", null, 201);

        // Two deliveries are queued but nothing has been sent yet
        JsonNode queued = getJson("/api/stats");
        assertThat(queued.get("pending").asInt()).isEqualTo(2);
        assertThat(queued.get("succeeded").asInt()).isZero();
        assertThat(queued.get("activeEndpoints").asInt()).isEqualTo(1);
        assertThat(queued.get("totalEndpoints").asInt()).isEqualTo(1);
        assertThat(queued.get("eventsLast24h").asInt()).isEqualTo(2);

        processor.processDueBatch();

        // A third event meets a broken receiver and runs out of its 3 attempts
        receiver.respondWith(500);
        publish("order.created", "{\"n\":3}", null, 201);
        for (int round = 0; round < 3; round++) {
            processor.processDueBatch();
        }

        JsonNode finished = getJson("/api/stats");
        assertThat(finished.get("pending").asInt()).isZero();
        assertThat(finished.get("succeeded").asInt()).isEqualTo(2);
        assertThat(finished.get("dead").asInt()).isEqualTo(1);
        assertThat(finished.get("eventsLast24h").asInt()).isEqualTo(3);
    }

    @Test
    void signingSecretIsOnlyRevealedWhenTheEndpointIsCreated() throws Exception
    {
        JsonNode created = createEndpoint(receiver.url(), List.of());
        assertThat(created.has("signingSecret")).isTrue();
        assertThat(created.get("signingSecret").asText()).startsWith("whsec_");
        assertThat(created.get("eventTypes").get(0).asText()).isEqualTo("*");

        JsonNode fetched = getJson("/api/endpoints/" + created.get("id").asText());
        assertThat(fetched.has("signingSecret")).isFalse();
    }

    // -------------------------------------------------- retries and dead-letter

    @Test
    void failingReceiverIsRetriedThenDeadLetteredAndCanBeReplayed() throws Exception
    {
        createEndpoint(receiver.url(), List.of());
        receiver.respondWith(500);
        publish("order.created", "{\"orderId\":1}", null, 201);

        // Keep polling until the queue is idle; zero backoff makes each retry immediately due
        int totalAttempts = 0;
        int attemptedThisRound;
        do {
            attemptedThisRound = processor.processDueBatch();
            totalAttempts += attemptedThisRound;
        } while (attemptedThisRound > 0 && totalAttempts < 10);

        // max-attempts is 3, so exactly three requests were made before giving up
        assertThat(receiver.requests()).hasSize(3);
        assertThat(receiver.requests()).extracting(TestReceiver.ReceivedRequest::attempt)
            .containsExactly("1", "2", "3");

        JsonNode deadDelivery = getJson("/api/deliveries?status=DEAD").get("items").get(0);
        String deliveryId = deadDelivery.get("id").asText();
        assertThat(deadDelivery.get("attemptCount").asInt()).isEqualTo(3);
        assertThat(deadDelivery.get("lastStatusCode").asInt()).isEqualTo(500);
        assertThat(getJson("/api/deliveries/" + deliveryId + "/attempts")).hasSize(3);

        // Nothing more happens to a dead delivery on its own
        assertThat(processor.processDueBatch()).isZero();

        // The receiver is fixed, so replay the dead delivery
        receiver.respondWith(200);
        mockMvc.perform(post("/api/deliveries/" + deliveryId + "/retry")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/deliveries/" + deliveryId + "/retry").header("X-API-Key", API_KEY))
            .andExpect(status().isOk());

        assertThat(processor.processDueBatch()).isEqualTo(1);
        assertThat(getJson("/api/deliveries/" + deliveryId).get("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(receiver.requests()).hasSize(4);

        // The three old failures stay in the log, with the new success after them
        assertThat(getJson("/api/deliveries/" + deliveryId + "/attempts")).hasSize(4);

        // Only dead deliveries can be retried
        mockMvc.perform(post("/api/deliveries/" + deliveryId + "/retry").header("X-API-Key", API_KEY))
            .andExpect(status().isConflict());
    }

    @Test
    void unreachableReceiverIsLoggedAsAFailedAttempt() throws Exception
    {
        // Port 1 is reserved and nothing listens there, so the connection is refused
        createEndpoint("http://127.0.0.1:1/hook", List.of());
        publish("order.created", "{}", null, 201);

        assertThat(processor.processDueBatch()).isEqualTo(1);

        JsonNode delivery = getJson("/api/deliveries").get("items").get(0);
        assertThat(delivery.get("status").asText()).isEqualTo("PENDING");
        assertThat(delivery.get("lastStatusCode").isNull()).isTrue();
        assertThat(delivery.get("lastError").asText()).isNotBlank();
    }

    // ------------------------------------------------------- routing and rules

    @Test
    void eventsOnlyReachMatchingActiveEndpoints() throws Exception
    {
        createEndpoint(receiver.url(), List.of("order.*"));
        createEndpoint(receiver.url(), List.of("invoice.paid"));
        JsonNode paused = createEndpoint(receiver.url(), List.of("*"));

        mockMvc.perform(patch("/api/endpoints/" + paused.get("id").asText())
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}"))
            .andExpect(status().isOk());

        // Only the "order.*" endpoint is both subscribed and active
        JsonNode event = publish("order.created", "{}", null, 201);
        assertThat(event.get("deliveriesCreated").asInt()).isEqualTo(1);
    }

    @Test
    void deliveryQueuedBeforeAPauseIsDeadLetteredInsteadOfSent() throws Exception
    {
        JsonNode endpoint = createEndpoint(receiver.url(), List.of());
        publish("order.created", "{}", null, 201);

        mockMvc.perform(patch("/api/endpoints/" + endpoint.get("id").asText())
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}"))
            .andExpect(status().isOk());

        assertThat(processor.processDueBatch()).isZero();
        assertThat(receiver.requests()).isEmpty();

        JsonNode delivery = getJson("/api/deliveries").get("items").get(0);
        assertThat(delivery.get("status").asText()).isEqualTo("DEAD");
        assertThat(delivery.get("lastError").asText()).contains("paused");
    }

    @Test
    void repeatingAnIdempotencyKeyDoesNotQueueTheEventTwice() throws Exception
    {
        createEndpoint(receiver.url(), List.of());

        JsonNode first = publish("order.created", "{\"n\":1}", "order-1001", 201);
        JsonNode second = publish("order.created", "{\"n\":1}", "order-1001", 200);

        assertThat(second.get("id").asText()).isEqualTo(first.get("id").asText());
        assertThat(second.get("duplicate").asBoolean()).isTrue();
        assertThat(second.get("deliveriesCreated").asInt()).isEqualTo(1);

        processor.processDueBatch();
        assertThat(receiver.requests()).hasSize(1);
    }

    @Test
    void deletingAnEndpointRemovesItsDeliveries() throws Exception
    {
        JsonNode endpoint = createEndpoint(receiver.url(), List.of());
        publish("order.created", "{}", null, 201);
        assertThat(getJson("/api/deliveries").get("totalElements").asInt()).isEqualTo(1);

        mockMvc.perform(delete("/api/endpoints/" + endpoint.get("id").asText()).header("X-API-Key", API_KEY))
            .andExpect(status().isNoContent());

        assertThat(getJson("/api/deliveries").get("totalElements").asInt()).isZero();
    }

    // --------------------------------------------------------------- validation

    @Test
    void invalidInputIsRejectedWithHelpfulErrors() throws Exception
    {
        mockMvc.perform(post("/api/endpoints")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"ftp://example.com/hook\"}"))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/endpoints")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"http://127.0.0.1/hook\",\"eventTypes\":[\"Not Valid!\"]}"))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/events")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"Bad Type\",\"data\":{}}"))
            .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/deliveries/" + java.util.UUID.randomUUID()).header("X-API-Key", API_KEY))
            .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------- concurrency

    @Test
    void competingWorkersNeverSendTheSameDeliveryTwice() throws Exception
    {
        createEndpoint(receiver.url(), List.of());

        int eventCount = 40;
        for (int i = 0; i < eventCount; i++) {
            publish("order.created", "{\"n\":" + i + "}", null, 201);
        }

        // Four workers drain the same queue at once, five deliveries per claim
        int workerCount = 4;
        ExecutorService workers = Executors.newFixedThreadPool(workerCount);
        List<Future<?>> running = new java.util.ArrayList<>();
        for (int worker = 0; worker < workerCount; worker++) {
            running.add(workers.submit(() -> {
                while (processor.processDueBatch() > 0) {
                    // Keep claiming until this worker sees an empty queue
                }
            }));
        }
        for (Future<?> future : running) {
            future.get();
        }
        workers.shutdown();

        Set<String> distinctDeliveryIds = receiver.requests().stream()
            .map(TestReceiver.ReceivedRequest::deliveryId)
            .collect(Collectors.toSet());

        // Exactly one request per delivery: no losses and no duplicates
        assertThat(receiver.requests()).hasSize(eventCount);
        assertThat(distinctDeliveryIds).hasSize(eventCount);
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM webhook_delivery WHERE status = 'SUCCEEDED'", Integer.class
        )).isEqualTo(eventCount);
    }

    // ------------------------------------------------------------------ helpers

    private JsonNode createEndpoint(String url, List<String> eventTypes) throws Exception
    {
        String requestBody = objectMapper.writeValueAsString(java.util.Map.of(
            "url", url,
            "description", "test endpoint",
            "eventTypes", eventTypes
        ));

        String responseBody = mockMvc.perform(post("/api/endpoints")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(responseBody);
    }

    private JsonNode publish(String type, String dataJson, String idempotencyKey, int expectedStatus) throws Exception
    {
        var request = post("/api/events")
            .header("X-API-Key", API_KEY)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"type\":\"" + type + "\",\"data\":" + dataJson + "}");

        if (idempotencyKey != null) {
            request = request.header("Idempotency-Key", idempotencyKey);
        }

        String responseBody = mockMvc.perform(request)
            .andExpect(status().is(expectedStatus))
            .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(responseBody);
    }

    private JsonNode getJson(String path) throws Exception
    {
        String responseBody = mockMvc.perform(get(path).header("X-API-Key", API_KEY))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(responseBody);
    }
}
