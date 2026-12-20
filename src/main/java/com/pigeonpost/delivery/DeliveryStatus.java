package com.pigeonpost.delivery;

/** Where a delivery is in its life. Stored as text in the database. */
public enum DeliveryStatus
{
    /** Waiting for an attempt; due at next_attempt_at. */
    PENDING,

    /** The receiver answered with a 2xx. */
    SUCCEEDED,

    /** Out of attempts. Parked here until someone retries it manually (the dead-letter state). */
    DEAD
}
