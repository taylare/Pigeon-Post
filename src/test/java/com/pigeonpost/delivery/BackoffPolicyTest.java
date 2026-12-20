package com.pigeonpost.delivery;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BackoffPolicyTest
{
    private static final Duration BASE = Duration.ofSeconds(30);
    private static final Duration MAX = Duration.ofHours(1);

    private final BackoffPolicy policy = new BackoffPolicy(BASE, MAX, new Random(42));

    @Test
    void delayFallsInsideTheJitterWindowAndDoublesEachAttempt()
    {
        for (int attemptsMade = 1; attemptsMade <= 6; attemptsMade++) {
            long rawMillis = BASE.toMillis() << (attemptsMade - 1);

            // Run many samples so the jitter range is genuinely exercised
            for (int sample = 0; sample < 200; sample++) {
                long delayMillis = policy.delayAfterAttempt(attemptsMade).toMillis();

                assertThat(delayMillis)
                    .as("attempt %d", attemptsMade)
                    .isBetween(rawMillis / 2, rawMillis);
            }
        }
    }

    @Test
    void delayNeverExceedsTheCap()
    {
        for (int attemptsMade = 1; attemptsMade <= 100; attemptsMade++) {
            assertThat(policy.delayAfterAttempt(attemptsMade)).isLessThanOrEqualTo(MAX);
        }
    }

    @Test
    void largeAttemptCountsDoNotOverflow()
    {
        Duration delay = policy.delayAfterAttempt(Integer.MAX_VALUE);

        assertThat(delay).isPositive().isLessThanOrEqualTo(MAX);
    }

    @Test
    void jitterActuallyVariesTheDelay()
    {
        long distinctDelays = java.util.stream.IntStream.range(0, 50)
            .mapToObj(i -> policy.delayAfterAttempt(4))
            .distinct()
            .count();

        assertThat(distinctDelays).isGreaterThan(10);
    }

    @Test
    void zeroBaseGivesZeroDelay()
    {
        BackoffPolicy instant = new BackoffPolicy(Duration.ZERO, Duration.ZERO, new Random(1));

        assertThat(instant.delayAfterAttempt(3)).isEqualTo(Duration.ZERO);
    }
}
