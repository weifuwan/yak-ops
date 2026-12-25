package io.yak.ops.dataservice.access;

import io.yak.ops.dao.entity.DataServiceApiKeyPO;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceConsumerIpAccessRulePO;
import io.yak.ops.dao.entity.DataServiceConsumerPO;
import io.yak.ops.dao.entity.DataServiceIpAccessRulePO;
import io.yak.ops.dao.repository.dataservice.DataServiceApiKeyDao;
import io.yak.ops.dao.repository.dataservice.DataServiceConsumerDao;
import io.yak.ops.dao.repository.dataservice.DataServiceIpAccessDao;
import io.yak.ops.dataservice.domain.exception.DataServiceUnauthorizedException;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class DataServiceAuthorizer {

    private final DataServiceApiKeyDao apiKeyDao;
    private final DataServiceConsumerDao consumerDao;
    private final DataServiceIpAccessDao ipAccessDao;
    private final ApiKeySecretGenerator secrets;
    private final DataServiceRateLimiter rateLimiter;
    private final DataServiceIpAccessAuthorizer ipAuthorizer;

    public AccessContext authorize(DataServiceApiPO definition, String rawKey, String clientIp) {
        authorizeApiIp(definition, clientIp);

        if (consumerDao.hasAnyGrantForApiInProject(definition.getId(), definition.getProjectCode())) {
            return authorizeConsumer(definition, rawKey, clientIp);
        }
        if ("NONE".equalsIgnoreCase(StringUtils.defaultIfBlank(definition.getAuthMode(), "NONE"))) {
            return AccessContext.publicAccess();
        }
        return authorizeLegacy(definition, rawKey);
    }

    private void authorizeApiIp(DataServiceApiPO definition, String clientIp) {
        String mode = ipAccessDao.queryApiMode(definition.getId());
        List<DataServiceIpAccessRulePO> rows = ipAccessDao.queryApiRules(definition.getId());
        List<DataServiceIpAccessAuthorizer.IpRule> rules = new ArrayList<>(rows.size());
        for (DataServiceIpAccessRulePO row : rows) {
            rules.add(DataServiceIpAccessAuthorizer.rule(
                    row.getRuleType(), row.getNetworkCidr(), row.getEnabled(), row.getExpiresAt()));
        }
        ipAuthorizer.authorize(mode, rules, clientIp);
    }

    private AccessContext authorizeConsumer(DataServiceApiPO definition, String rawKey, String clientIp) {
        if (StringUtils.isBlank(rawKey)) {
            throw new DataServiceUnauthorizedException("缺少 X-API-Key 请求头");
        }
        DataServiceApiKeyPO key = apiKeyDao.queryByHash(secrets.hash(rawKey.trim()));
        if (key == null) {
            throw invalidKey();
        }
        if (key.getConsumerId() == null) {
            if (definition.getId().equals(key.getApiId())) {
                return admitLegacyKey(key);
            }
            throw invalidKey();
        }
        DataServiceConsumerPO consumer = consumerDao.queryByIdAndProject(
                key.getConsumerId(), definition.getProjectCode());
        if (consumer == null || !Boolean.TRUE.equals(consumer.getEnabled())) {
            throw invalidKey();
        }
        if (!consumerDao.hasGrant(consumer.getId(), definition.getId())) {
            throw invalidKey();
        }
        Date now = new Date();
        validateKey(key, now);
        authorizeConsumerIp(consumer, clientIp);
        admit(key, now);
        return new AccessContext("API_KEY", key.getId(), consumer.getName(),
                key.getKeyPrefix(), consumer.getId());
    }

    private void authorizeConsumerIp(DataServiceConsumerPO consumer, String clientIp) {
        String mode = ipAccessDao.queryConsumerMode(consumer.getId());
        if (DataServiceIpAccessAuthorizer.MODE_NONE.equalsIgnoreCase(mode)) {
            return;
        }
        List<DataServiceConsumerIpAccessRulePO> rows = ipAccessDao.queryConsumerRules(consumer.getId());
        List<DataServiceIpAccessAuthorizer.IpRule> rules = new ArrayList<>(rows.size());
        for (DataServiceConsumerIpAccessRulePO row : rows) {
            rules.add(DataServiceIpAccessAuthorizer.rule(
                    row.getRuleType(), row.getNetworkCidr(), row.getEnabled(), row.getExpiresAt()));
        }
        ipAuthorizer.authorize(mode, rules, clientIp);
    }

    private AccessContext authorizeLegacy(DataServiceApiPO definition, String rawKey) {
        if (StringUtils.isBlank(rawKey)) {
            throw new DataServiceUnauthorizedException("缺少 X-API-Key 请求头");
        }
        DataServiceApiKeyPO key = apiKeyDao.queryByHash(secrets.hash(rawKey.trim()));
        if (key == null || key.getApiId() == null || !definition.getId().equals(key.getApiId())) {
            throw invalidKey();
        }
        return admitLegacyKey(key);
    }

    private AccessContext admitLegacyKey(DataServiceApiKeyPO key) {
        Date now = new Date();
        validateKey(key, now);
        admit(key, now);
        return new AccessContext("API_KEY", key.getId(), key.getName(),
                key.getKeyPrefix(), key.getConsumerId());
    }

    private void validateKey(DataServiceApiKeyPO key, Date now) {
        if (!Boolean.TRUE.equals(key.getEnabled())) {
            throw new DataServiceUnauthorizedException("API Key 无效或已停用");
        }
        if (key.getExpiresAt() != null && !key.getExpiresAt().after(now)) {
            throw new DataServiceUnauthorizedException("API Key 已过期");
        }
    }

    private void admit(DataServiceApiKeyPO key, Date now) {
        rateLimiter.acquire(key);
        key.setLastUsedAt(now);
        key.setUpdateTime(now);
        apiKeyDao.updateById(key);
    }

    private DataServiceUnauthorizedException invalidKey() {
        return new DataServiceUnauthorizedException("API Key 无效或无权访问当前 API");
    }
}