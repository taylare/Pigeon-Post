package com.pigeonpost;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A tiny in-process HTTP server that plays the part of a customer's webhook receiver.
 * It records every request and answers with a status code the test can change on the fly.
 */
public class TestReceiver implements AutoCloseable
{
    /** What the receiver saw for one request. */
    public record ReceivedRequest(String body, String signatureHeader, String eventId, String deliveryId, String attempt)
    {
    }

    private final HttpServer server;
    private final List<ReceivedRequest> receivedRequests = new CopyOnWriteArrayList<>();
    private final AtomicInteger responseStatus = new AtomicInteger(200);

    public TestReceiver() throws IOException
    {
        // Port 0 asks the operating system for any free port
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

            receivedRequests.add(new ReceivedRequest(
                body,
                exchange.getRequestHeaders().getFirst("Pigeon-Signature"),
                exchange.getRequestHeaders().getFirst("Pigeon-Event-Id"),
                exchange.getRequestHeaders().getFirst("Pigeon-Delivery-Id"),
                exchange.getRequestHeaders().getFirst("Pigeon-Attempt")
            ));

            exchange.sendResponseHeaders(responseStatus.get(), -1);
            exchange.close();
        });
        server.start();
    }

    public String url()
    {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/hook";
    }

    public List<ReceivedRequest> requests()
    {
        return receivedRequests;
    }

    public void respondWith(int statusCode)
    {
        responseStatus.set(statusCode);
    }

    public void clear()
    {
        receivedRequests.clear();
    }

    @Override
    public void close()
    {
        server.stop(0);
    }
}
