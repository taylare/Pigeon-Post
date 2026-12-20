package com.pigeonpost.delivery;

import java.time.Duration;
import java.util.random.RandomGenerator;

/**
 * Decides how long to wait before the next attempt: exponential growth with "equal jitter".
 *
 * The raw delay doubles each attempt (base, 2x base, 4x base ...) up to a cap. The actual
 * delay is then picked between half the raw delay and the full raw delay. Jitter matters:
 * without it, every delivery that failed during one receiver outage would retry at the
 * same instant and hammer the receiver the moment it recovers.
 */
public class BackoffPolicy
{
    /** Stops the doubling long before a long could overflow. */
    private static final int MAX_DOUBLINGS = 30;

    private final Duration baseDelay;
    private final Duration maxDelay;
    private final RandomGenerator randomGenerator;

    public BackoffPolicy(Duration baseDelay, Duration maxDelay, RandomGenerator randomGenerator)
    {
        this.baseDelay = baseDelay;
        this.maxDelay = maxDelay;
        this.randomGenerator = randomGenerator;
    }

    /**
     * @param attemptsMade how many attempts have already failed (1 after the first failure)
     * @return how long to wait before the next attempt
     */
    public Duration delayAfterAttempt(int attemptsMade)
    {
        int doublings = Math.min(Math.max(attemptsMade - 1, 0), MAX_DOUBLINGS);

        long baseMillis = baseDelay.toMillis();
        long maxMillis = maxDelay.toMillis();

        // Guard the multiplication so a large base cannot overflow before the cap is applied
        long rawMillis = baseMillis > (maxMillis >> doublings)
            ? maxMillis
            : baseMillis << doublings;
        long cappedMillis = Math.min(rawMillis, maxMillis);

        long halfMillis = cappedMillis / 2;
        long jitterMillis = randomGenerator.nextLong(cappedMillis - halfMillis + 1);

        return Duration.ofMillis(halfMillis + jitterMillis);
    }
}
