package com.pigeonpost.endpoint;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EventTypeMatcherTest
{
    @Test
    void starMatchesEverything()
    {
        assertThat(EventTypeMatcher.matches("*", "order.created")).isTrue();
    }

    @Test
    void exactPatternMatchesOnlyThatType()
    {
        assertThat(EventTypeMatcher.matches("order.created", "order.created")).isTrue();
        assertThat(EventTypeMatcher.matches("order.created", "order.updated")).isFalse();
    }

    @Test
    void prefixWildcardMatchesChildrenOnly()
    {
        assertThat(EventTypeMatcher.matches("order.*", "order.created")).isTrue();
        assertThat(EventTypeMatcher.matches("order.*", "order.item.added")).isTrue();
        assertThat(EventTypeMatcher.matches("order.*", "order")).isFalse();
        // Must not match a type that merely starts with the same letters
        assertThat(EventTypeMatcher.matches("order.*", "orders.created")).isFalse();
    }

    @Test
    void anyPatternInTheListCanMatch()
    {
        String subscriptions = "invoice.paid, order.*";

        assertThat(EventTypeMatcher.matches(subscriptions, "invoice.paid")).isTrue();
        assertThat(EventTypeMatcher.matches(subscriptions, "order.shipped")).isTrue();
        assertThat(EventTypeMatcher.matches(subscriptions, "invoice.voided")).isFalse();
    }
}
