package io.yak.ops.dataservice.access;

import io.yak.ops.dataservice.domain.exception.DataServiceForbiddenException;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;

/** Evaluates NONE / ALLOWLIST / DENYLIST rules against a resolved client IP. */
@Component
public class DataServiceIpAccessAuthorizer {

    public static final String MODE_NONE = "NONE";
    public static final String MODE_ALLOWLIST = "ALLOWLIST";
    public static final String MODE_DENYLIST = "DENYLIST";

    public void authorize(String mode, List<IpRule> rules, String clientIp) {
        String normalizedMode = StringUtils.defaultIfBlank(mode, MODE_NONE).toUpperCase();
        if (MODE_NONE.equals(normalizedMode)) {
            return;
        }
        if (!MODE_ALLOWLIST.equals(normalizedMode) && !MODE_DENYLIST.equals(normalizedMode)) {
            throw new DataServiceForbiddenException("未知 IP 访问策略模式");
        }
        if (StringUtils.isBlank(clientIp)) {
            throw new DataServiceForbiddenException("无法可信解析客户端 IP，已拒绝访问");
        }
        Date now = new Date();
        boolean matched = false;
        if (rules != null) {
            for (IpRule rule : rules) {
                if (rule == null || !Boolean.TRUE.equals(rule.enabled)) {
                    continue;
                }
                if (rule.expiresAt != null && !rule.expiresAt.after(now)) {
                    continue;
                }
                if (matchesType(rule.ruleType, normalizedMode) && IpNetwork.contains(rule.networkCidr, clientIp)) {
                    matched = true;
                    break;
                }
            }
        }
        if (MODE_ALLOWLIST.equals(normalizedMode) && !matched) {
            throw new DataServiceForbiddenException("来源 IP 不在白名单内");
        }
        if (MODE_DENYLIST.equals(normalizedMode) && matched) {
            throw new DataServiceForbiddenException("来源 IP 已被黑名单拒绝");
        }
    }

    private boolean matchesType(String ruleType, String mode) {
        return ruleType != null && ruleType.equalsIgnoreCase(mode);
    }

    public static IpRule rule(String ruleType, String networkCidr, Boolean enabled, Date expiresAt) {
        return new IpRule(ruleType, networkCidr, enabled, expiresAt);
    }

    public static final class IpRule {

        private final String ruleType;
        private final String networkCidr;
        private final Boolean enabled;
        private final Date expiresAt;

        private IpRule(String ruleType, String networkCidr, Boolean enabled, Date expiresAt) {
            this.ruleType = ruleType;
            this.networkCidr = networkCidr;
            this.enabled = enabled;
            this.expiresAt = expiresAt;
        }
    }
}