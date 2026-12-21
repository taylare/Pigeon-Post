# Pigeon Post

A webhook delivery service. Other apps register a URL, publish events, and Pigeon Post
delivers a signed copy to every subscribed endpoint, retrying with exponential backoff and
parking permanently failing deliveries in a dead-letter state until someone replays them.

Built with Java 21, Spring Boot 3.4, PostgreSQL, Flyway and Spring Security.

## What it does

- **Fan-out:** one published event becomes one delivery per active, subscribed endpoint.
- **Retries with backoff:** delays double each attempt (30s, 1m, 2m, 4m ...) with jitter, capped at 1 hour.
- **Dead-letter state:** after 8 failed attempts a delivery becomes `DEAD`. Replay it with one API call.
- **Signed payloads:** HMAC-SHA256 with a per-endpoint secret and a timestamp (replay protection).
- **Delivery log:** every HTTP attempt is stored with status code, error and duration.
- **Safe queue:** the database is the queue. Workers claim rows with `FOR UPDATE SKIP LOCKED`, so you can
  run several instances without double-sending.
- **Idempotent publishing:** send an `Idempotency-Key` header to make publish requests safe to retry.
- **SSRF protection:** endpoint URLs that resolve to private, loopback or link-local addresses are rejected.

## Run it

You need Docker. On your server:

```bash
export PIGEONPOST_API_KEY="$(openssl rand -hex 32)"   # keep this safe, clients send it in X-API-Key
docker compose up -d --build
curl http://localhost:8080/actuator/health
```

The app listens on `127.0.0.1:8080`. Put Caddy or Nginx in front of it for HTTPS.

To run locally without Docker for the app, start a PostgreSQL database, then:

```bash
DB_URL=jdbc:postgresql://localhost:5432/pigeonpost DB_USER=pigeonpost DB_PASSWORD=pigeonpost \
PIGEONPOST_API_KEY=dev-key PIGEONPOST_ALLOW_PRIVATE_TARGETS=true \
mvn spring-boot:run
```

`PIGEONPOST_ALLOW_PRIVATE_TARGETS=true` lets you register `http://localhost:...` receivers while developing.
Leave it `false` in production.

## Demo and docs page

Open the app's root URL (for example `http://localhost:8080/`) for a public page with an interactive demo and the
API reference. It is a single static file in `src/main/resources/static`. The demo runs in a simulated mode with no
key needed (with "Watch it run" and "Watch a failure and replay" buttons that fill in the data and play the
whole flow with captions), or in a live mode that calls the real API with a key you paste in (kept in the tab's memory only).
Only `GET /`, `/index.html` and `/favicon.svg` are public. Everything under `/api` still needs the key.

## Dashboard

`/dashboard.html` is a real admin interface for the API, served by the same app. Sign in with the API key (kept in
`sessionStorage`, so it is gone when the tab closes) and you get:

- an overview with message counts, recent activity and your destinations, refreshing every 5 seconds;
- an activity log with status and destination filters, a Failed list, a per-message history of tries and one-click
  Try again (replay);
- destination management: add with simple checkboxes, pause, turn on and delete, with the security code (signing
  secret) shown once;
- a form to send test messages, with raw JSON and idempotency keys tucked under Advanced.

The wording is deliberately non-technical: destinations instead of endpoints, failed instead of dead letters, and
results such as "The receiving system had an error" instead of bare HTTP codes (the code is still shown beside them).

By default `/dashboard.html` opens straight into a demo: a small stand-in backend inside the browser (sample
destinations, a failing receiver, failed messages you can retry), so visitors can click everything without a key and
without touching the real server. No request is sent to `/api` in demo mode. The real dashboard, which needs the key, is
at `/dashboard.html#/admin`. Nothing links to that address.

The page is a static file, so it is public, but it holds no data. Every call it makes goes through the same API key
check as any other client.

## Try it

All `/api` calls need the `X-API-Key` header.

```bash
KEY=dev-key
BASE=http://localhost:8080

# 1. Register a receiver. The signing secret is shown ONCE, in this response.
curl -s -X POST $BASE/api/endpoints -H "X-API-Key: $KEY" -H "Content-Type: application/json" \
  -d '{"url":"https://example.com/webhooks","description":"Orders","eventTypes":["order.*"]}'

# 2. Publish an event
curl -s -X POST $BASE/api/events -H "X-API-Key: $KEY" -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-1001-created" \
  -d '{"type":"order.created","data":{"orderId":1001,"total":59.90}}'

# 3. Watch deliveries, and look at dead ones
curl -s "$BASE/api/deliveries?status=DEAD" -H "X-API-Key: $KEY"

# 4. See every attempt for one delivery, then replay it
curl -s $BASE/api/deliveries/<id>/attempts -H "X-API-Key: $KEY"
curl -s -X POST $BASE/api/deliveries/<id>/retry -H "X-API-Key: $KEY"
```

## API

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/api/endpoints` | Register a receiver (returns the signing secret once) |
| GET | `/api/endpoints`, `/api/endpoints/{id}` | List or fetch receivers |
| PATCH | `/api/endpoints/{id}` | Pause or resume: `{"active": false}` |
| DELETE | `/api/endpoints/{id}` | Remove a receiver and its deliveries |
| POST | `/api/events` | Publish an event (`201` new, `200` repeated idempotency key) |
| GET | `/api/events/{id}` | Fetch an event |
| GET | `/api/deliveries` | List, newest first. Filters: `status`, `endpointId`, `page`, `size` |
| GET | `/api/deliveries/{id}` | Fetch one delivery |
| GET | `/api/deliveries/{id}/attempts` | The delivery log |
| POST | `/api/deliveries/{id}/retry` | Replay a `DEAD` delivery (`409` otherwise) |
| GET | `/api/stats` | Counts for the dashboard: deliveries by status, receivers, events in the last 24 hours |
| GET | `/actuator/health` | Health probe (no key needed) |

Subscriptions are patterns: `*` (everything), `order.created` (exact) or `order.*` (prefix).

## What receivers get

```
POST /your/webhook
Content-Type: application/json
Pigeon-Signature: t=1700000000,v1=<hex hmac>
Pigeon-Event-Id: <uuid>
Pigeon-Event-Type: order.created
Pigeon-Delivery-Id: <uuid>
Pigeon-Attempt: 1

{"id":"<event uuid>","type":"order.created","createdAt":"2026-12-21T01:02:03Z","data":{"orderId":1001}}
```

Reply with any `2xx` to acknowledge. Anything else (or a timeout) is retried.

Delivery is **at least once**: in rare cases the same event can arrive twice, so receivers should
ignore an `Pigeon-Event-Id` they have already handled.

### Verifying the signature (PHP receiver)

```php
<?php

declare(strict_types=1);

/**
 * Checks a Pigeon Post signature header against the raw request body.
 */
function verifyPigeonSignature(string $secret, string $header, string $body, int $toleranceSeconds = 300): bool
{
    $timestamp = null;
    $presentedSignature = null;

    foreach (explode(',', $header) as $part) {
        $part = trim($part);
        if (str_starts_with($part, 't=')) {
            $timestamp = (int) substr($part, 2);
        } elseif (str_starts_with($part, 'v1=')) {
            $presentedSignature = substr($part, 3);
        }
    }

    if ($timestamp === null || $presentedSignature === null) {
        return false;
    }

    // Reject old requests so a captured request cannot be replayed later
    if (abs(time() - $timestamp) > $toleranceSeconds) {
        return false;
    }

    $expectedSignature = hash_hmac('sha256', $timestamp . '.' . $body, $secret);

    return hash_equals($expectedSignature, $presentedSignature);
}

$rawBody = file_get_contents('php://input');
$header = $_SERVER['HTTP_PIGEON_SIGNATURE'] ?? '';

if (!verifyPigeonSignature('whsec_your_secret', $header, $rawBody)) {
    http_response_code(401);
    exit;
}

http_response_code(200);
```

Always verify against the **raw** body, before any JSON decoding.
A Java version lives in `PayloadSigner.verify`.

## How delivery works

```
POST /api/events ──► webhook_event + one webhook_delivery row per matching endpoint   (one transaction)

every 2s, in each running instance:
  1. CLAIM   short transaction: SELECT ... FOR UPDATE SKIP LOCKED, push next_attempt_at out by the
             lease (2 min), commit
  2. SEND    outside any transaction, on virtual threads, HTTP POST with a 10s timeout
  3. RECORD  short transaction per delivery: log the attempt, then
               2xx            -> SUCCEEDED
               failed, tries left -> PENDING with next_attempt_at = now + backoff
               failed, out of tries -> DEAD
```

Why it is built this way:

- **No lock is held during HTTP calls.** Slow receivers cannot stall the database.
- **The lease protects against crashes.** If an instance dies mid-send, the row simply becomes due again
  when the lease expires. That is also why delivery is at-least-once rather than exactly-once.
- **Jitter on backoff** stops a recovering receiver being hit by every failed delivery at the same moment.
- **No broker needed.** PostgreSQL is enough up to a healthy volume of events. If you outgrow it, the
  `DeliveryProcessor` is the only piece to swap for Kafka or RabbitMQ.

## Configuration

Set in `src/main/resources/application.yml`, or override with environment variables.

| Setting | Default | Meaning |
| --- | --- | --- |
| `PIGEONPOST_API_KEY` | none, required | The app refuses to start without it |
| `PIGEONPOST_ALLOW_PRIVATE_TARGETS` | `false` | Allow receivers on private or loopback addresses |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | local Postgres | Database connection |
| `pigeonpost.delivery.max-attempts` | 8 | Attempts before `DEAD` |
| `pigeonpost.delivery.base-delay` / `max-delay` | 30s / 1h | Backoff range |
| `pigeonpost.delivery.request-timeout` | 10s | Per-request timeout |
| `pigeonpost.delivery.batch-size` | 20 | Deliveries claimed per poll |
| `pigeonpost.delivery.poll-interval` | 2s | Pause between polls |
| `pigeonpost.delivery.lease-duration` | 2m | Must be longer than `request-timeout` |

## Tests

```bash
mvn test
```

Unit tests cover the signer (checked against an independent OpenSSL HMAC), backoff, subscription matching and
the SSRF guard. The integration test runs the whole flow against a real PostgreSQL with an in-process receiver:
signed delivery, retries to dead letter and replay, pausing, idempotency, cascade delete, and four competing
workers draining one queue with no duplicate sends.

It starts PostgreSQL with Testcontainers, so Docker must be running. To use an existing empty database instead:

```bash
TEST_DB_URL=jdbc:postgresql://localhost:5432/webhooks TEST_DB_USER=postgres mvn test
```

## Deploying to a small server

The `deploy/` folder has what you need to run it without Docker on a small Ubuntu server (tested on 1 GB of RAM):

- `pigeon-post.service` is a systemd unit that runs the jar as its own user with a memory cap.
- `pigeon-post.env.example` lists the environment variables, including low-memory JVM settings.
- `apache-pigeon-post.conf` is an Apache reverse proxy; add HTTPS with `certbot --apache`.

In short: install `openjdk-21-jre-headless` and `postgresql`, create the database and user, copy the env example to
`/etc/pigeon-post.env` (mode 600) with real secrets, build with `mvn -DskipTests package`, copy the jar to
`/opt/pigeon-post/app.jar`, then `systemctl enable --now pigeon-post`. Keep some swap on small servers.

## Known limits and next steps

- One shared API key, so there are no per-client accounts or per-client data separation yet.
- Redirects from receivers are not followed (by design, for SSRF safety).
- The DNS check and the HTTP client's own lookup are separate, so a hostname could change between them.
  Block internal ranges at the firewall as well for strong protection.
- Ideas to extend it: per-client API keys, a rotate-secret endpoint, rate limiting per endpoint,
  Micrometer metrics (delivery latency, dead count), and auto-disabling endpoints that fail for days.
