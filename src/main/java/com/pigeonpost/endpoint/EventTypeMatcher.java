package com.pigeonpost.endpoint;

import java.util.Arrays;

/**
 * Decides whether an endpoint's subscription list covers a published event type.
 *
 * Supported patterns, comma separated:
 *   "*"              every event
 *   "order.created"  exactly that event
 *   "order.*"        any event beginning with "order."
 */
public final class EventTypeMatcher
{
    private EventTypeMatcher()
    {
    }

    public static boolean matches(String subscriptions, String eventType)
    {
        return Arrays.stream(subscriptions.split(","))
            .map(String::trim)
            .anyMatch(pattern -> patternMatches(pattern, eventType));
    }

    private static boolean patternMatches(String pattern, String eventType)
    {
        if (pattern.equals("*")) {
            return true;
        }

        if (pattern.endsWith(".*")) {
            String prefixWithDot = pattern.substring(0, pattern.length() - 1);
            return eventType.startsWith(prefixWithDot);
        }

        return pattern.equals(eventType);
    }
}
