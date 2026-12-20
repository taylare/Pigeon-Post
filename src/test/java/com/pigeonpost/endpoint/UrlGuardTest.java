package com.pigeonpost.endpoint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pigeonpost.config.PigeonPostProperties;
import java.net.InetAddress;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class UrlGuardTest
{
    private final UrlGuard strictGuard = new UrlGuard(propertiesAllowingPrivate(false));
    private final UrlGuard relaxedGuard = new UrlGuard(propertiesAllowingPrivate(true));

    @Test
    void rejectsLoopbackAndPrivateAddresses()
    {
        // Literal IPs so the test needs no DNS
        String[] blockedUrls = {
            "http://127.0.0.1/hook",
            "http://localhost/hook",
            "http://10.0.0.5/hook",
            "http://172.16.4.1/hook",
            "http://192.168.1.10/hook",
            "http://169.254.169.254/latest/meta-data",
            "http://0.0.0.0/hook",
            "http://[::1]/hook",
            "http://[fd00::1]/hook",
        };

        for (String blockedUrl : blockedUrls) {
            assertThatThrownBy(() -> strictGuard.assertSafe(blockedUrl))
                .as(blockedUrl)
                .isInstanceOf(UnsafeTargetException.class);
        }
    }

    @Test
    void acceptsPublicAddresses()
    {
        assertThatCode(() -> strictGuard.assertSafe("https://93.184.216.34/hook")).doesNotThrowAnyException();
    }

    @Test
    void rejectsBadSchemesAndShapes()
    {
        assertThatThrownBy(() -> strictGuard.assertSafe("ftp://93.184.216.34/file"))
            .isInstanceOf(UnsafeTargetException.class);
        assertThatThrownBy(() -> strictGuard.assertSafe("file:///etc/passwd"))
            .isInstanceOf(UnsafeTargetException.class);
        assertThatThrownBy(() -> strictGuard.assertSafe("not a url"))
            .isInstanceOf(UnsafeTargetException.class);
        assertThatThrownBy(() -> strictGuard.assertSafe("https://user:pass@93.184.216.34/hook"))
            .isInstanceOf(UnsafeTargetException.class);
    }

    @Test
    void privateTargetsAreAllowedWhenExplicitlyEnabled()
    {
        assertThatCode(() -> relaxedGuard.assertSafe("http://127.0.0.1:8080/hook")).doesNotThrowAnyException();
    }

    @Test
    void ipv4MappedAddressesAreClassifiedByTheirIpv4Part() throws Exception
    {
        // Java unwraps ::ffff:a.b.c.d to an IPv4 address, so the private check still applies
        assertThat(UrlGuard.isBlocked(InetAddress.getByName("::ffff:10.1.2.3"))).isTrue();
    }

    private static PigeonPostProperties propertiesAllowingPrivate(boolean allowPrivateTargets)
    {
        var delivery = new PigeonPostProperties.Delivery(
            false, 3, Duration.ZERO, Duration.ZERO, Duration.ofSeconds(2), 10, Duration.ofHours(1), Duration.ofMinutes(1)
        );
        return new PigeonPostProperties("test-key", allowPrivateTargets, delivery);
    }
}
