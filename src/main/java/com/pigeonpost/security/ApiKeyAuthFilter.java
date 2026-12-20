package com.pigeonpost.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates requests that carry the configured API key in the X-API-Key header.
 * Requests without a valid key continue unauthenticated and are rejected with 401
 * further down the chain.
 */
public class ApiKeyAuthFilter extends OncePerRequestFilter
{
    public static final String HEADER_NAME = "X-API-Key";

    /** SHA-256 of the expected key, so every comparison is over equal-length byte arrays. */
    private final byte[] expectedKeyDigest;

    public ApiKeyAuthFilter(String expectedApiKey)
    {
        this.expectedKeyDigest = sha256(expectedApiKey);
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException
    {
        String presentedKey = request.getHeader(HEADER_NAME);

        if (presentedKey != null && keysMatch(presentedKey)) {
            var authentication = new UsernamePasswordAuthenticationToken(
                "api-client",
                null,
                List.of(new SimpleGrantedAuthority("ROLE_API"))
            );
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        filterChain.doFilter(request, response);
    }

    /** Constant-time comparison so response timing does not leak how much of the key matched. */
    private boolean keysMatch(String presentedKey)
    {
        return MessageDigest.isEqual(expectedKeyDigest, sha256(presentedKey));
    }

    private static byte[] sha256(String value)
    {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is required to exist on every Java platform
            throw new IllegalStateException(e);
        }
    }
}
