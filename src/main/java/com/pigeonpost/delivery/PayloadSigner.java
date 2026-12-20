package com.pigeonpost.delivery;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Signs outgoing webhook bodies so receivers can prove a request really came from us
 * and was not altered. The scheme matches what Stripe and GitHub use:
 *
 *   Pigeon-Signature: t=1700000000,v1=<hex HMAC-SHA256 of "t.body" using the endpoint secret>
 *
 * Including the timestamp in the signed text stops an attacker replaying an old request;
 * receivers should reject signatures older than a few minutes (see verify).
 */
@Component
public class PayloadSigner
{
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /** Builds the header value for a body that is being sent at the given Unix time. */
    public String sign(String secret, long timestampSeconds, String body)
    {
        return "t=" + timestampSeconds + ",v1=" + computeHex(secret, timestampSeconds, body);
    }

    /**
     * Reference implementation of what a receiver should do. Not used by the server itself,
     * but kept here so it is tested and can be copied into receiver code.
     *
     * @param toleranceSeconds how far the timestamp may be from now (guards against replay)
     */
    public boolean verify(String secret, String header, String body, long nowSeconds, long toleranceSeconds)
    {
        Long timestampSeconds = null;
        String presentedSignature = null;

        for (String part : header.split(",")) {
            String trimmed = part.trim();
            if (trimmed.startsWith("t=")) {
                try {
                    timestampSeconds = Long.parseLong(trimmed.substring(2));
                } catch (NumberFormatException e) {
                    return false;
                }
            } else if (trimmed.startsWith("v1=")) {
                presentedSignature = trimmed.substring(3);
            }
        }

        if (timestampSeconds == null || presentedSignature == null) {
            return false;
        }
        if (Math.abs(nowSeconds - timestampSeconds) > toleranceSeconds) {
            return false;
        }

        String expectedSignature = computeHex(secret, timestampSeconds, body);

        // Constant-time comparison so timing does not reveal how many characters matched
        return MessageDigest.isEqual(
            expectedSignature.getBytes(StandardCharsets.UTF_8),
            presentedSignature.getBytes(StandardCharsets.UTF_8)
        );
    }

    private String computeHex(String secret, long timestampSeconds, String body)
    {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));

            String signedText = timestampSeconds + "." + body;
            byte[] rawSignature = mac.doFinal(signedText.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(rawSignature);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            // HmacSHA256 is required on every Java platform and any byte string is a valid key
            throw new IllegalStateException("HMAC-SHA256 is unavailable", e);
        }
    }
}
