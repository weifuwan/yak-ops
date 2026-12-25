package io.yak.ops.dataservice.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.yak.ops.dataservice.domain.exception.DataServiceForbiddenException;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;

class DataServiceIpAccessTest {

    private final DataServiceIpAccessAuthorizer authorizer = new DataServiceIpAccessAuthorizer();

    @Test
    void normalizesNetworksAndChecksContains() {
        assertEquals("10.0.0.0/8", IpNetwork.normalizeNetwork("10.1.2.3/8"));
        assertEquals("192.168.1.0/24", IpNetwork.normalizeNetwork("192.168.1.99/24"));
        assertEquals("203.0.113.9", IpNetwork.normalizeAddress("203.0.113.9"));
        assertEquals(true, IpNetwork.contains("10.0.0.0/8", "10.2.3.4"));
        assertEquals(false, IpNetwork.contains("10.0.0.0/8", "11.2.3.4"));
        assertThrows(IllegalArgumentException.class, () -> IpNetwork.normalizeNetwork("10.0.0.0/33"));
    }

    @Test
    void resolvesClientIpThroughTrustedProxyFromRightToLeft() {
        DataServiceClientIpResolver resolver = new DataServiceClientIpResolver("10.0.0.0/8, 172.16.0.0/12");
        assertEquals("203.0.113.9", resolver.resolve("10.0.0.1", "198.51.100.7, 203.0.113.9, 10.0.0.2", null));
        assertEquals("203.0.113.5", resolver.resolve("203.0.113.5", "198.51.100.7", "203.0.113.9"));
        assertEquals("198.51.100.7", resolver.resolve("10.0.0.1", null, "198.51.100.7"));
        assertEquals("10.0.0.1", resolver.resolve("10.0.0.1", "not-an-ip", null));
    }

    @Test
    void enforcesAllowlistDenylistAndFailClosed() {
        Date future = new Date(System.currentTimeMillis() + 60_000L);
        authorizer.authorize("NONE", Collections.<DataServiceIpAccessAuthorizer.IpRule>emptyList(), null);
        authorizer.authorize("ALLOWLIST", Collections.singletonList(
                DataServiceIpAccessAuthorizer.rule("ALLOWLIST", "10.0.0.0/8", true, future)), "10.1.1.1");
        assertThrows(DataServiceForbiddenException.class,
                () -> authorizer.authorize("ALLOWLIST", Collections.<DataServiceIpAccessAuthorizer.IpRule>emptyList(),
                        "10.1.1.1"));
        assertThrows(DataServiceForbiddenException.class,
                () -> authorizer.authorize("ALLOWLIST", Collections.singletonList(
                        DataServiceIpAccessAuthorizer.rule("ALLOWLIST", "10.0.0.0/8", true, future)), null));
        assertThrows(DataServiceForbiddenException.class,
                () -> authorizer.authorize("DENYLIST", Arrays.asList(
                        DataServiceIpAccessAuthorizer.rule("DENYLIST", "10.0.0.0/8", true, future)), "10.1.1.1"));
        authorizer.authorize("DENYLIST", Collections.singletonList(
                DataServiceIpAccessAuthorizer.rule("DENYLIST", "10.0.0.0/8", true, future)), "11.1.1.1");
        Date past = new Date(System.currentTimeMillis() - 60_000L);
        assertThrows(DataServiceForbiddenException.class,
                () -> authorizer.authorize("ALLOWLIST", Collections.singletonList(
                        DataServiceIpAccessAuthorizer.rule("ALLOWLIST", "10.0.0.0/8", true, past)), "11.1.1.1"));
    }
}
