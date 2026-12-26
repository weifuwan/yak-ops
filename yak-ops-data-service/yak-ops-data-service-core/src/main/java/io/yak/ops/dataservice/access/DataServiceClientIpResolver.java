package io.yak.ops.dataservice.access;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Resolves external client IP from the direct peer, trusting forwarding headers only via explicit proxies. */
@Component
public class DataServiceClientIpResolver {

    private static final int MAX_FORWARDED_HOPS = 32;

    private final List<String> trustedProxyNetworks;

    public DataServiceClientIpResolver(@Value("${data-service.access.trusted-proxies:}") String trustedProxies) {
        this.trustedProxyNetworks = parseTrustedProxies(trustedProxies);
    }

    public String resolve(String remoteAddr, String xForwardedFor, String xRealIp) {
        String remote = IpNetwork.tryNormalizeAddress(remoteAddr);
        if (remote == null || !isTrustedProxy(remote)) {
            return remote;
        }
        if (StringUtils.isNotBlank(xForwardedFor)) {
            List<String> forwarded = parseForwardedFor(xForwardedFor);
            if (forwarded.isEmpty()) {
                return remote;
            }
            String current = remote;
            for (int index = forwarded.size() - 1; index >= 0 && isTrustedProxy(current); index--) {
                current = forwarded.get(index);
            }
            return current;
        }
        String realIp = IpNetwork.tryNormalizeAddress(xRealIp);
        return realIp == null ? remote : realIp;
    }

    private boolean isTrustedProxy(String address) {
        for (String network : trustedProxyNetworks) {
            if (IpNetwork.contains(network, address)) {
                return true;
            }
        }
        return false;
    }

    private List<String> parseTrustedProxies(String raw) {
        if (StringUtils.isBlank(raw)) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        for (String item : raw.split(",")) {
            String value = item.trim();
            if (!value.isEmpty()) {
                result.add(IpNetwork.normalizeNetwork(value));
            }
        }
        return result;
    }

    private List<String> parseForwardedFor(String raw) {
        String[] values = raw.split(",", -1);
        if (values.length == 0 || values.length > MAX_FORWARDED_HOPS) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>(values.length);
        for (String value : values) {
            String normalized = IpNetwork.tryNormalizeAddress(value.trim());
            if (normalized == null) {
                return Collections.emptyList();
            }
            result.add(normalized);
        }
        return result;
    }
}