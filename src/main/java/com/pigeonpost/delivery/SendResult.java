package com.pigeonpost.delivery;

/**
 * Outcome of one HTTP attempt.
 *
 * @param statusCode the receiver's HTTP status, or null if no response arrived
 * @param error      a short description when the attempt failed, otherwise null
 */
public record SendResult(boolean success, Integer statusCode, String error, long durationMs)
{
    /** Receivers must answer 2xx to count as delivered. */
    public static SendResult fromResponse(int statusCode, long durationMs)
    {
        boolean isSuccess = statusCode >= 200 && statusCode < 300;
        String error = isSuccess ? null : "Receiver responded with HTTP " + statusCode;
        return new SendResult(isSuccess, statusCode, error, durationMs);
    }

    public static SendResult failure(String error, long durationMs)
    {
        return new SendResult(false, null, truncate(error), durationMs);
    }

    /** Keeps error text within the database column size. */
    private static String truncate(String text)
    {
        if (text == null) {
            return "Unknown error";
        }
        return text.length() <= 500 ? text : text.substring(0, 500);
    }
}
