package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.dao.entity.DataServiceApiKeyPO;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceIpAccessRulePO;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiKeyDao;
import io.yak.ops.dao.repository.dataservice.DataServiceIpAccessDao;
import io.yak.ops.dataservice.access.ApiKeySecretGenerator;
import io.yak.ops.dataservice.access.DataServiceIpAccessAuthorizer;
import io.yak.ops.dataservice.access.DataServiceRateLimiter;
import io.yak.ops.dataservice.access.IpNetwork;
import io.yak.ops.dataservice.api.dto.DataServiceIpAccessRuleRequest;
import io.yak.ops.dataservice.api.dto.DataServiceKeyRequest;
import io.yak.ops.dataservice.api.vo.CreatedDataServiceKeyVO;
import io.yak.ops.dataservice.api.vo.DataServiceAccessOverviewVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessPolicyVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessRuleVO;
import io.yak.ops.dataservice.api.vo.DataServiceKeyVO;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.query.DataServiceViewFactory;
import io.yak.ops.dataservice.service.DataServiceAccessService;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataServiceAccessServiceImpl extends BaseServiceImpl implements DataServiceAccessService {

    private static final int DEFAULT_RATE_LIMIT = 60;
    private static final int MAX_RATE_LIMIT = 100000;

    private final DataServiceApiDao apiDao;
    private final DataServiceApiKeyDao keyDao;
    private final DataServiceIpAccessDao ipAccessDao;
    private final ApiKeySecretGenerator secrets;
    private final DataServiceRateLimiter rateLimiter;
    private final DataServiceViewFactory viewFactory;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String setAuthMode(long projectCode, long apiId, String mode) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        String normalized = normalizeAuthMode(mode);
        if ("API_KEY".equals(normalized) && validKeys(apiId).isEmpty()) {
            throw new IllegalArgumentException("启用 API Key 鉴权前请至少创建一个有效 Key");
        }
        api.setAuthMode(normalized);
        api.setRuntimeGeneration(nextGeneration(api.getRuntimeGeneration()));
        api.setUpdateTime(new Date());
        apiDao.updateById(api);
        return normalized;
    }

    @Override
    public List<DataServiceKeyVO> listKeys(long projectCode, long apiId) {
        requireApi(projectCode, apiId);
        List<DataServiceApiKeyPO> rows = keyDao.queryByApiId(apiId);
        List<DataServiceKeyVO> result = new ArrayList<>(rows.size());
        for (DataServiceApiKeyPO row : rows) {
            result.add(toKeyView(row));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreatedDataServiceKeyVO createKey(long projectCode, long apiId, DataServiceKeyRequest request) {
        requireApi(projectCode, apiId);
        if (request == null || StringUtils.isBlank(request.getName())) {
            throw new IllegalArgumentException("Key 名称不能为空");
        }
        String name = request.getName().trim();
        if (name.length() > 128) {
            throw new IllegalArgumentException("Key 名称不能超过 128 个字符");
        }
        int rate = normalizeRate(request.getRateLimitPerMinute());
        Date expiresAt = normalizeExpiration(request.getExpiresAt());
        ApiKeySecretGenerator.SecretMaterial material = secrets.create();
        Date now = new Date();
        DataServiceApiKeyPO key = new DataServiceApiKeyPO();
        key.setApiId(apiId);
        key.setName(name);
        key.setKeyPrefix(material.getPrefix());
        key.setKeyHash(material.getHash());
        key.setEnabled(true);
        key.setRateLimitPerMinute(rate);
        key.setExpiresAt(expiresAt);
        key.setCreateTime(now);
        key.setUpdateTime(now);
        keyDao.insert(key);
        return new CreatedDataServiceKeyVO(toKeyView(key), material.getRawKey());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceKeyVO updateKey(long projectCode, long apiId, long keyId, DataServiceKeyRequest request) {
        requireApi(projectCode, apiId);
        DataServiceApiKeyPO key = requireKey(apiId, keyId);
        if (request == null) {
            throw new IllegalArgumentException("Key 配置不能为空");
        }
        if (StringUtils.isNotBlank(request.getName())) {
            String name = request.getName().trim();
            if (name.length() > 128) {
                throw new IllegalArgumentException("Key 名称不能超过 128 个字符");
            }
            key.setName(name);
        }
        if (request.getRateLimitPerMinute() != null) {
            key.setRateLimitPerMinute(normalizeRate(request.getRateLimitPerMinute()));
        }
        if (request.getExpiresAt() != null) {
            key.setExpiresAt(normalizeExpiration(request.getExpiresAt()));
        }
        key.setUpdateTime(new Date());
        keyDao.updateById(key);
        return toKeyView(key);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceKeyVO setKeyEnabled(long projectCode, long apiId, long keyId, boolean enabled) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        DataServiceApiKeyPO key = requireKey(apiId, keyId);
        if (!enabled && "API_KEY".equalsIgnoreCase(api.getAuthMode())
                && Boolean.TRUE.equals(key.getEnabled()) && isNotExpired(key)) {
            ensureAnotherValidKey(apiId, keyId);
        }
        key.setEnabled(enabled);
        key.setUpdateTime(new Date());
        keyDao.updateById(key);
        if (!enabled) {
            rateLimiter.invalidate(keyId);
        }
        return toKeyView(key);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreatedDataServiceKeyVO rotateKey(long projectCode, long apiId, long keyId) {
        requireApi(projectCode, apiId);
        DataServiceApiKeyPO key = requireKey(apiId, keyId);
        ApiKeySecretGenerator.SecretMaterial material = secrets.create();
        key.setKeyPrefix(material.getPrefix());
        key.setKeyHash(material.getHash());
        key.setUpdateTime(new Date());
        keyDao.updateById(key);
        rateLimiter.invalidate(keyId);
        return new CreatedDataServiceKeyVO(toKeyView(key), material.getRawKey());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteKey(long projectCode, long apiId, long keyId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        DataServiceApiKeyPO key = requireKey(apiId, keyId);
        if ("API_KEY".equalsIgnoreCase(api.getAuthMode())
                && Boolean.TRUE.equals(key.getEnabled()) && isNotExpired(key)) {
            ensureAnotherValidKey(apiId, keyId);
        }
        keyDao.deleteById(keyId);
        rateLimiter.invalidate(keyId);
    }

    @Override
    public DataServiceIpAccessPolicyVO getIpAccess(long projectCode, long apiId) {
        requireApi(projectCode, apiId);
        return ipPolicy(apiId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceIpAccessPolicyVO setIpAccessMode(long projectCode, long apiId, String mode) {
        requireApi(projectCode, apiId);
        String normalized = normalizeIpMode(mode);
        io.yak.ops.dao.entity.DataServiceIpAccessPolicyPO policy =
                new io.yak.ops.dao.entity.DataServiceIpAccessPolicyPO();
        policy.setApiId(apiId);
        policy.setMode(normalized);
        ipAccessDao.saveApiMode(policy);
        return ipPolicy(apiId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceIpAccessRuleVO createIpAccessRule(long projectCode, long apiId,
                                                        DataServiceIpAccessRuleRequest request) {
        requireApi(projectCode, apiId);
        RuleValues values = normalizeRule(request, null);
        if (ipAccessDao.existsApiRule(apiId, values.ruleType, values.networkCidr, null)) {
            throw new IllegalArgumentException("该名单中已存在相同 IP/CIDR：" + values.networkCidr);
        }
        Date now = new Date();
        DataServiceIpAccessRulePO rule = new DataServiceIpAccessRulePO();
        rule.setApiId(apiId);
        rule.setRuleType(values.ruleType);
        rule.setNetworkCidr(values.networkCidr);
        rule.setDescription(values.description);
        rule.setEnabled(values.enabled);
        rule.setExpiresAt(values.expiresAt);
        rule.setCreateTime(now);
        rule.setUpdateTime(now);
        ipAccessDao.insertApiRule(rule);
        return toRuleView(rule);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceIpAccessRuleVO updateIpAccessRule(long projectCode, long apiId, long ruleId,
                                                        DataServiceIpAccessRuleRequest request) {
        requireApi(projectCode, apiId);
        DataServiceIpAccessRulePO current = ipAccessDao.queryApiRule(apiId, ruleId);
        if (current == null) {
            throw new DataServiceNotFoundException("IP 访问规则不存在：" + ruleId);
        }
        RuleValues values = normalizeRule(request, current);
        if (ipAccessDao.existsApiRule(apiId, values.ruleType, values.networkCidr, ruleId)) {
            throw new IllegalArgumentException("该名单中已存在相同 IP/CIDR：" + values.networkCidr);
        }
        current.setRuleType(values.ruleType);
        current.setNetworkCidr(values.networkCidr);
        current.setDescription(values.description);
        current.setEnabled(values.enabled);
        current.setExpiresAt(values.expiresAt);
        current.setUpdateTime(new Date());
        ipAccessDao.updateApiRule(current);
        return toRuleView(current);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteIpAccessRule(long projectCode, long apiId, long ruleId) {
        requireApi(projectCode, apiId);
        DataServiceIpAccessRulePO rule = ipAccessDao.queryApiRule(apiId, ruleId);
        if (rule == null) {
            throw new DataServiceNotFoundException("IP 访问规则不存在：" + ruleId);
        }
        ipAccessDao.deleteApiRule(ruleId);
    }

    @Override
    public List<DataServiceAccessOverviewVO> accessOverview(long projectCode) {
        List<DataServiceApiPO> apis = apiDao.queryAllByProject(projectCode);
        List<DataServiceAccessOverviewVO> result = new ArrayList<>(apis.size());
        Date now = new Date();
        for (DataServiceApiPO api : apis) {
            DataServiceAccessOverviewVO item = new DataServiceAccessOverviewVO();
            item.setApiId(api.getId());
            item.setName(api.getName());
            item.setPath(api.getPath());
            item.setRuntimePath(viewFactory.toView(api).getRuntimePath());
            item.setParameterNames(viewFactory.toView(api).getParameterNames());
            item.setEnabled(api.getEnabled());
            item.setAuthMode(api.getAuthMode());
            item.setIpAccessMode(ipAccessDao.queryApiMode(api.getId()));
            List<DataServiceApiKeyPO> keys = keyDao.queryByApiId(api.getId());
            int activeKeys = 0;
            for (DataServiceApiKeyPO key : keys) {
                if (Boolean.TRUE.equals(key.getEnabled())
                        && (key.getExpiresAt() == null || key.getExpiresAt().after(now))) {
                    activeKeys++;
                }
            }
            item.setApiKeyCount(keys.size());
            item.setActiveApiKeyCount(activeKeys);
            List<DataServiceIpAccessRulePO> rules = ipAccessDao.queryApiRules(api.getId());
            int allow = 0;
            int activeAllow = 0;
            int deny = 0;
            int activeDeny = 0;
            for (DataServiceIpAccessRulePO rule : rules) {
                boolean active = Boolean.TRUE.equals(rule.getEnabled())
                        && (rule.getExpiresAt() == null || rule.getExpiresAt().after(now));
                if ("ALLOWLIST".equalsIgnoreCase(rule.getRuleType())) {
                    allow++;
                    if (active) {
                        activeAllow++;
                    }
                } else if ("DENYLIST".equalsIgnoreCase(rule.getRuleType())) {
                    deny++;
                    if (active) {
                        activeDeny++;
                    }
                }
            }
            item.setAllowlistRuleCount(allow);
            item.setActiveAllowlistRuleCount(activeAllow);
            item.setDenylistRuleCount(deny);
            item.setActiveDenylistRuleCount(activeDeny);
            item.setUpdateTime(api.getUpdateTime());
            result.add(item);
        }
        return result;
    }

    private DataServiceApiPO requireApi(long projectCode, long apiId) {
        DataServiceApiPO api = apiDao.queryByIdAndProject(apiId, projectCode);
        if (api == null) {
            throw new DataServiceNotFoundException("数据服务不存在：" + apiId);
        }
        return api;
    }

    private DataServiceApiKeyPO requireKey(long apiId, long keyId) {
        DataServiceApiKeyPO key = keyDao.queryByApiIdAndId(apiId, keyId);
        if (key == null) {
            throw new DataServiceNotFoundException("API Key 不存在：" + keyId);
        }
        return key;
    }

    private List<DataServiceApiKeyPO> validKeys(long apiId) {
        Date now = new Date();
        List<DataServiceApiKeyPO> result = new ArrayList<>();
        for (DataServiceApiKeyPO key : keyDao.queryByApiId(apiId)) {
            if (Boolean.TRUE.equals(key.getEnabled())
                    && (key.getExpiresAt() == null || key.getExpiresAt().after(now))) {
                result.add(key);
            }
        }
        return result;
    }

    private void ensureAnotherValidKey(long apiId, long excludedId) {
        for (DataServiceApiKeyPO key : validKeys(apiId)) {
            if (!key.getId().equals(excludedId)) {
                return;
            }
        }
        throw new IllegalArgumentException("API Key 鉴权已启用，不能移除最后一个有效 Key");
    }

    private boolean isNotExpired(DataServiceApiKeyPO key) {
        return key.getExpiresAt() == null || key.getExpiresAt().after(new Date());
    }

    private String normalizeAuthMode(String mode) {
        if (StringUtils.isBlank(mode)) {
            throw new IllegalArgumentException("鉴权模式不能为空");
        }
        String normalized = mode.trim().toUpperCase(Locale.ROOT);
        if (!"NONE".equals(normalized) && !"API_KEY".equals(normalized)) {
            throw new IllegalArgumentException("未知数据服务鉴权模式：" + mode);
        }
        return normalized;
    }

    private String normalizeIpMode(String mode) {
        if (StringUtils.isBlank(mode)) {
            throw new IllegalArgumentException("IP 访问模式不能为空");
        }
        String normalized = mode.trim().toUpperCase(Locale.ROOT);
        if (!DataServiceIpAccessAuthorizer.MODE_NONE.equals(normalized)
                && !DataServiceIpAccessAuthorizer.MODE_ALLOWLIST.equals(normalized)
                && !DataServiceIpAccessAuthorizer.MODE_DENYLIST.equals(normalized)) {
            throw new IllegalArgumentException("未知 IP 访问模式：" + mode);
        }
        return normalized;
    }

    private int normalizeRate(Integer value) {
        int rate = value == null ? DEFAULT_RATE_LIMIT : value;
        if (rate < 1 || rate > MAX_RATE_LIMIT) {
            throw new IllegalArgumentException("每分钟调用限制必须在 1~100000 之间");
        }
        return rate;
    }

    private Date normalizeExpiration(Date value) {
        if (value != null && !value.after(new Date())) {
            throw new IllegalArgumentException("API Key 过期时间必须晚于当前时间");
        }
        return value;
    }

    private long nextGeneration(Long current) {
        long value = current == null || current <= 0L ? 1L : current;
        return value == Long.MAX_VALUE ? 1L : value + 1L;
    }

    private RuleValues normalizeRule(DataServiceIpAccessRuleRequest input, DataServiceIpAccessRulePO current) {
        if (input == null) {
            throw new IllegalArgumentException("IP 访问规则不能为空");
        }
        String ruleType = StringUtils.isBlank(input.getRuleType())
                ? (current == null ? null : current.getRuleType()) : input.getRuleType().trim().toUpperCase(Locale.ROOT);
        if (!"ALLOWLIST".equals(ruleType) && !"DENYLIST".equals(ruleType)) {
            throw new IllegalArgumentException("IP 访问规则类型必须是 ALLOWLIST 或 DENYLIST");
        }
        String network = StringUtils.isBlank(input.getNetworkCidr())
                ? (current == null ? null : current.getNetworkCidr())
                : IpNetwork.normalizeNetwork(input.getNetworkCidr());
        if (StringUtils.isBlank(network)) {
            throw new IllegalArgumentException("IP/CIDR 不能为空");
        }
        String description = input.getDescription() == null
                ? (current == null ? null : current.getDescription()) : input.getDescription().trim();
        if (StringUtils.isBlank(description)) {
            description = null;
        }
        if (description != null && description.length() > 255) {
            throw new IllegalArgumentException("规则说明不能超过 255 个字符");
        }
        boolean enabled = input.getEnabled() == null
                ? (current == null || Boolean.TRUE.equals(current.getEnabled())) : input.getEnabled();
        Date expiresAt = input.getExpiresAt() == null ? (current == null ? null : current.getExpiresAt())
                : input.getExpiresAt();
        if (expiresAt != null && !expiresAt.after(new Date())
                && (current == null || !expiresAt.equals(current.getExpiresAt()))) {
            throw new IllegalArgumentException("规则过期时间必须晚于当前时间");
        }
        return new RuleValues(ruleType, network, description, enabled, expiresAt);
    }

    private DataServiceIpAccessPolicyVO ipPolicy(long apiId) {
        DataServiceIpAccessPolicyVO vo = new DataServiceIpAccessPolicyVO();
        vo.setMode(ipAccessDao.queryApiMode(apiId));
        List<DataServiceIpAccessRuleVO> rules = new ArrayList<>();
        for (DataServiceIpAccessRulePO rule : ipAccessDao.queryApiRules(apiId)) {
            rules.add(toRuleView(rule));
        }
        vo.setRules(rules);
        return vo;
    }

    private DataServiceKeyVO toKeyView(DataServiceApiKeyPO key) {
        DataServiceKeyVO vo = new DataServiceKeyVO();
        vo.setId(key.getId());
        vo.setApiId(key.getApiId());
        vo.setConsumerId(key.getConsumerId());
        vo.setName(key.getName());
        vo.setKeyPrefix(key.getKeyPrefix());
        vo.setEnabled(key.getEnabled());
        vo.setRateLimitPerMinute(key.getRateLimitPerMinute());
        vo.setExpiresAt(key.getExpiresAt());
        vo.setLastUsedAt(key.getLastUsedAt());
        vo.setCreateTime(key.getCreateTime());
        vo.setUpdateTime(key.getUpdateTime());
        return vo;
    }

    private DataServiceIpAccessRuleVO toRuleView(DataServiceIpAccessRulePO rule) {
        DataServiceIpAccessRuleVO vo = new DataServiceIpAccessRuleVO();
        vo.setId(rule.getId());
        vo.setApiId(rule.getApiId());
        vo.setRuleType(rule.getRuleType());
        vo.setNetworkCidr(rule.getNetworkCidr());
        vo.setDescription(rule.getDescription());
        vo.setEnabled(rule.getEnabled());
        vo.setExpiresAt(rule.getExpiresAt());
        vo.setCreateTime(rule.getCreateTime());
        vo.setUpdateTime(rule.getUpdateTime());
        return vo;
    }

    private static final class RuleValues {

        private final String ruleType;
        private final String networkCidr;
        private final String description;
        private final boolean enabled;
        private final Date expiresAt;

        private RuleValues(String ruleType, String networkCidr, String description,
                           boolean enabled, Date expiresAt) {
            this.ruleType = ruleType;
            this.networkCidr = networkCidr;
            this.description = description;
            this.enabled = enabled;
            this.expiresAt = expiresAt;
        }
    }
}