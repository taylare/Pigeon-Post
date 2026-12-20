package com.pigeonpost.endpoint;

import com.pigeonpost.config.PigeonPostProperties;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import org.springframework.stereotype.Component;

/**
 * Protects against server-side request forgery (SSRF). Because clients choose the URLs we call,
 * a careless service could be tricked into hitting internal addresses such as a cloud metadata
 * service or a database admin page. This guard rejects such targets.
 *
 * The check runs when an endpoint is registered and again before every delivery, so a hostname
 * that is later re-pointed at an internal address is caught. A tiny window remains between our
 * DNS lookup and the HTTP client's own lookup; for stronger guarantees, also block internal
 * ranges with firewall rules on the host.
 */
@Component
public class UrlGuard
{
    private final boolean allowPrivateTargets;

    public UrlGuard(PigeonPostProperties properties)
    {
        this.allowPrivateTargets = properties.allowPrivateTargets();
    }

    /**
     * @throws UnsafeTargetException when the URL is malformed or resolves to a blocked address
     */
    public void assertSafe(String rawUrl)
    {
        URI uri = parse(rawUrl);

        if (allowPrivateTargets) {
            return;
        }

        InetAddress[] resolvedAddresses = resolve(uri.getHost());
        for (InetAddress address : resolvedAddresses) {
            if (isBlocked(address)) {
                throw new UnsafeTargetException("URL points to a private or internal address");
            }
        }
    }

    private URI parse(String rawUrl)
    {
        URI uri;
        try {
            uri = new URI(rawUrl);
        } catch (URISyntaxException e) {
            throw new UnsafeTargetException("URL is not valid");
        }

        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new UnsafeTargetException("URL must start with http:// or https://");
        }
        if (uri.getHost() == null) {
            throw new UnsafeTargetException("URL must include a host name");
        }
        if (uri.getUserInfo() != null) {
            throw new UnsafeTargetException("URL must not contain a username or password");
        }

        return uri;
    }

    private InetAddress[] resolve(String host)
    {
        try {
            return InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new UnsafeTargetException("Host name could not be resolved");
        }
    }

    /** True for loopback, link-local (includes 169.254.x.x metadata), private, multicast and IPv6 unique-local. */
    static boolean isBlocked(InetAddress address)
    {
        return address.isAnyLocalAddress()
            || address.isLoopbackAddress()
            || address.isLinkLocalAddress()
            || address.isSiteLocalAddress()
            || address.isMulticastAddress()
            || isIpv6UniqueLocal(address);
    }

    /** IPv6 fc00::/7 is the private range; Java's isSiteLocalAddress does not cover it. */
    private static boolean isIpv6UniqueLocal(InetAddress address)
    {
        byte[] bytes = address.getAddress();
        return bytes.length == 16 && (bytes[0] & 0xFE) == 0xFC;
    }
}
