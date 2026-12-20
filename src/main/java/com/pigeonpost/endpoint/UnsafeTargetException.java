package com.pigeonpost.endpoint;

/**
 * Thrown when an endpoint URL is malformed or points somewhere we refuse to call.
 * Extends IllegalArgumentException so the API reports it as a 400.
 */
public class UnsafeTargetException extends IllegalArgumentException
{
    public UnsafeTargetException(String message)
    {
        super(message);
    }
}
