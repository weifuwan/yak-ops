package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.dao.entity.DataServiceApiKeyPO;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceCallLogPO;
import io.yak.ops.dao.entity.DataServiceConsumerIpAccessPolicyPO;
import io.yak.ops.dao.entity.DataServiceConsumerIpAccessRulePO;
import io.yak.ops.dao.entity.DataServiceConsumerPO;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiKeyDao;
import io.yak.ops.dao.repository.dataservice.DataServiceCallLogDao;
import io.yak.ops.dao.repository.dataservice.DataServiceConsumerDao;
import io.yak.ops.dao.repository.dataservice.DataServiceIpAccessDao;
import io.yak.ops.dataservice.access.ApiKeySecretGenerator;
import io.yak.ops.dataservice.access.DataServiceIpAccessAuthorizer;
import io.yak.ops.dataservice.access.DataServiceRateLimiter;
import io.yak.ops.dataservice.access.IpNetwork;
import io.yak.ops.dataservice.api.dto.DataServiceConsumerAccessRequest;
import io.yak.ops.dataservice.api.dto.DataServiceConsumerRequest;
import io.yak.ops.dataservice.api.dto.DataServiceIpAccessRuleRequest;
import io.yak.ops.dataservice.api.dto.DataServiceKeyRequest;
import io.yak.ops.dataservice.api.vo.CreatedDataServiceKeyVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerUsageVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessPolicyVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessRuleVO;
import io.yak.ops.dataservice.api.vo.DataServiceKeyVO;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.service.DataServiceConsumerService;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataServiceConsumerServiceImpl extends BaseServiceImpl implements DataServiceConsumerService {

    private static final int DEFAULT_RATE_LIMIT = 60;
    private static final int MAX_RATE_LIMIT = 100000;
    private static final int TOP_API_LIMIT = 8;

    private final DataServiceConsumerDao consumerDao;
    private final DataServiceApiDao apiDao;
    private final DataServiceApiKeyDao keyDao;
    private final DataServiceIpAccessDao ipAccessDao;
    private final DataServiceCallLogDao callLogDao;
    private final ApiKeySecretGenerator secrets;
    private final DataServiceRateLimiter rateLimiter;

    @Override
    public List<DataServiceConsumerVO> listConsumers(long projectCode) {
        int totalApis = apiDao.queryAllByProject(projectCode).size();
        List<DataServiceConsumerPO> rows = consumerDao.queryByProject(projectCode);
        List<DataServiceConsumerVO> result = new ArrayList<>(rows.size());
        for (DataServiceConsumerPO row : rows) {
            result.add(toView(row, totalApis));
        }
        return result;
    }

    @Override
    public DataServiceConsumerVO getConsumer(long projectCode, long consumerId) {
        int totalApis = apiDao.queryAllByProject(projectCode).size();
        return toView(requireConsumer(projectCode, consumerId), totalApis);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceConsumerVO createConsumer(long projectCode, DataServiceConsumerRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("调用方配置不能为空");
        }
        String name = normalizeName(request.getName());
        if (consumerDao.existsName(projectCode, name, null)) {
            throw new IllegalArgumentException("调用方名称已存在：" + name);
        }
        Date now = new Date();
        DataServiceConsumerPO consumer = new DataServiceConsumerPO();
        consumer.setProjectCode(projectCode);
        consumer.setName(name);
        consumer.setDescription(normalizeDescription(request.getDescription()));
        consumer.setAccessScope("SELECTED");
        consumer.setEnabled(request.getEnabled() == null || request.getEnabled());
        consumer.setDefaultRateLimitPerMinute(normalizeRate(request.getDefaultRateLimitPerMinute()));
        consumer.setCreateTime(now);
        consumer.setUpdateTime(now);
        consumerDao.insert(consumer);
        return toView(consumer, apiDao.queryAllByProject(projectCode).size());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceConsumerVO updateConsumer(long projectCode, long consumerId,
                                                DataServiceConsumerRequest request) {
        DataServiceConsumerPO consumer = requireConsumer(projectCode, consumerId);
        if (request == null) {
            throw new IllegalArgumentException("调用方配置不能为空");
        }
        String name = StringUtils.isBlank(request.getName())
                ? consumer.getName() : normalizeName(request.getName());
        if (!name.equals(consumer.getName()) && consumerDao.existsName(projectCode, name, consumerId)) {
            throw new IllegalArgumentException("调用方名称已存在：" + name);
        }
        consumer.setName(name);
        if (request.getDescription() != null) {
            consumer.setDescription(normalizeDescription(request.getDescription()));
        }
        if (request.getEnabled() != null) {
            consumer.setEnabled(request.getEnabled());
        }
        if (request.getDefaultRateLimitPerMinute() != null) {
            consumer.setDefaultRateLimitPerMinute(normalizeRate(request.getDefaultRateLimitPerMinute()));
        }
        consumer.setUpdateTime(new Date());
        consumerDao.updateById(consumer);
        return toView(consumer, apiDao.queryAllByProject(projectCode).size());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteConsumer(long projectCode, long consumerId) {
        DataServiceConsumerPO consumer = requireConsumer(projectCode, consumerId);
        ensureApiKeyProtection(projectCode, coveredApiIds(projectCode, consumer));
        List<DataServiceApiKeyPO> keys = keyDao.queryByConsumerId(consumerId);
        for (DataServiceApiKeyPO key : keys) {
            rateLimiter.invalidate(key.getId());
        }
        keyDao.deleteByConsumerId(consumerId);
        ipAccessDao.deleteByConsumerId(consumerId);
        consumerDao.deleteGrants(consumerId);
        consumerDao.deleteById(consumerId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceConsumerVO updateAccess(long projectCode, long consumerId,
                                              DataServiceConsumerAccessRequest request) {
        DataServiceConsumerPO consumer = requireConsumer(projectCode, consumerId);
        if (request == null) {
            throw new IllegalArgumentException("API 权限配置不能为空");
        }
        String scope = normalizeScope(request.getAccessScope());
        List<Long> previousIds = coveredApiIds(projectCode, consumer);
        List<Long> nextIds;
        if ("ALL".equals(scope)) {
            nextIds = allApiIds(projectCode);
        } else {
            nextIds = normalizeApiIds(projectCode, request.getApiIds());
        }
        Set<Long> union = new LinkedHashSet<>();
        union.addAll(previousIds);
        union.addAll(nextIds);
        ensureApiKeyProtection(projectCode, new ArrayList<>(union));
        consumerDao.replaceGrants(consumerId, "SELECTED".equals(scope) ? nextIds : new ArrayList<Long>());
        consumer.setAccessScope(scope);
        consumer.setUpdateTime(new Date());
        consumerDao.updateById(consumer);
        return toView(consumer, apiDao.queryAllByProject(projectCode).size());
    }

    @Override
    public DataServiceConsumerUsageVO getUsage(long projectCode, long consumerId, String range) {
        DataServiceConsumerPO consumer = requireConsumer(projectCode, consumerId);
        UsageRange window = UsageRange.of(range, new Date());
        List<DataServiceCallLogPO> rows = callLogDao.queryRawBetweenByConsumer(
                projectCode, consumerId, window.start, window.end);
        Map<Long, DataServiceApiPO> apiById = new HashMap<>();
        for (DataServiceApiPO api : apiDao.queryAllByProject(projectCode)) {
            apiById.put(api.getId(), api);
        }
        List<MutableBucket> buckets = new ArrayList<>(window.bucketCount);
        for (int i = 0; i < window.bucketCount; i++) {
            Date bucketStart = new Date(window.start.getTime()
                    + (long) i * window.bucketMinutes * 60_000L);
            buckets.add(new MutableBucket(window.label(bucketStart)));
        }
        long totalCalls = 0L;
        long successCalls = 0L;
        long failureCalls = 0L;
        long totalDuration = 0L;
        long totalRows = 0L;
        Map<Long, MutableApiUsage> apiUsageMap = new LinkedHashMap<>();
        Map<Long, Long> keyCalls = new HashMap<>();
        for (DataServiceCallLogPO row : rows) {
            long success = Boolean.TRUE.equals(row.getSuccess()) ? 1L : 0L;
            long failure = success == 0L ? 1L : 0L;
            long duration = row.getDurationMs() == null ? 0L : row.getDurationMs();
            long rowCount = row.getRowCount() == null ? 0L : row.getRowCount();
            totalCalls++;
            successCalls += success;
            failureCalls += failure;
            totalDuration += duration;
            totalRows += rowCount;
            addToBucket(buckets, window, row.getCreateTime(), success, failure, duration);
            if (row.getApiId() != null) {
                MutableApiUsage usage = apiUsageMap.get(row.getApiId());
                if (usage == null) {
                    usage = new MutableApiUsage(row.getApiId());
                    apiUsageMap.put(row.getApiId(), usage);
                }
                usage.on(success, duration);
            }
            if (row.getApiKeyId() != null) {
                Long current = keyCalls.get(row.getApiKeyId());
                keyCalls.put(row.getApiKeyId(), current == null ? 1L : current + 1L);
            }
        }

        DataServiceConsumerUsageVO vo = new DataServiceConsumerUsageVO();
        vo.setConsumerId(consumer.getId());
        vo.setConsumerName(consumer.getName());
        vo.setRange(window.range);
        vo.setStartTime(window.start);
        vo.setEndTime(window.end);
        vo.setTotalCalls(totalCalls);
        vo.setSuccessCalls(successCalls);
        vo.setFailureCalls(failureCalls);
        vo.setSuccessRate(percent(successCalls, totalCalls));
        vo.setAverageDurationMs(average(totalDuration, totalCalls));
        vo.setTotalRows(totalRows);
        List<DataServiceConsumerUsageVO.TrendPoint> trend = new ArrayList<>(buckets.size());
        for (MutableBucket bucket : buckets) {
            DataServiceConsumerUsageVO.TrendPoint point = new DataServiceConsumerUsageVO.TrendPoint();
            point.setTime(bucket.time);
            point.setCalls(bucket.calls);
            point.setSuccessCalls(bucket.successCalls);
            point.setFailureCalls(bucket.failureCalls);
            point.setAverageDurationMs(average(bucket.durationMs, bucket.calls));
            trend.add(point);
        }
        vo.setTrend(trend);

        List<MutableApiUsage> usageList = new ArrayList<>(apiUsageMap.values());
        Collections.sort(usageList, new Comparator<MutableApiUsage>() {
            @Override
            public int compare(MutableApiUsage left, MutableApiUsage right) {
                int byCalls = Long.compare(right.calls, left.calls);
                return byCalls != 0 ? byCalls : Long.compare(left.apiId, right.apiId);
            }
        });
        List<DataServiceConsumerUsageVO.ApiUsage> topApis = new ArrayList<>();
        for (int i = 0; i < Math.min(TOP_API_LIMIT, usageList.size()); i++) {
            MutableApiUsage usage = usageList.get(i);
            DataServiceApiPO api = apiById.get(usage.apiId);
            DataServiceConsumerUsageVO.ApiUsage item = new DataServiceConsumerUsageVO.ApiUsage();
            item.setApiId(usage.apiId);
            item.setName(api == null ? "API #" + usage.apiId : api.getName());
            item.setPath(api == null ? "" : api.getPath());
            item.setCalls(usage.calls);
            item.setSuccessRate(percent(usage.successCalls, usage.calls));
            item.setAverageDurationMs(average(usage.durationMs, usage.calls));
            topApis.add(item);
        }
        vo.setTopApis(topApis);

        List<DataServiceConsumerUsageVO.KeyUsage> keys = new ArrayList<>();
        for (DataServiceApiKeyPO key : keyDao.queryByConsumerId(consumerId)) {
            DataServiceConsumerUsageVO.KeyUsage item = new DataServiceConsumerUsageVO.KeyUsage();
            item.setKeyId(key.getId());
            item.setName(key.getName());
            item.setKeyPrefix(key.getKeyPrefix());
            item.setEnabled(key.getEnabled());
            item.setRateLimitPerMinute(key.getRateLimitPerMinute());
            item.setExpiresAt(key.getExpiresAt());
            item.setLastUsedAt(key.getLastUsedAt());
            Long calls = keyCalls.get(key.getId());
            item.setCalls(calls == null ? 0L : calls);
            keys.add(item);
        }
        vo.setKeys(keys);
        return vo;
    }

    @Override
    public List<DataServiceKeyVO> listKeys(long projectCode, long consumerId) {
        requireConsumer(projectCode, consumerId);
        List<DataServiceApiKeyPO> rows = keyDao.queryByConsumerId(consumerId);
        List<DataServiceKeyVO> result = new ArrayList<>(rows.size());
        for (DataServiceApiKeyPO row : rows) {
            result.add(toKeyView(row));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreatedDataServiceKeyVO createKey(long projectCode, long consumerId, DataServiceKeyRequest request) {
        DataServiceConsumerPO consumer = requireConsumer(projectCode, consumerId);
        if (request == null || StringUtils.isBlank(request.getName())) {
            throw new IllegalArgumentException("Key 名称不能为空");
        }
        String name = request.getName().trim();
        if (name.length() > 128) {
            throw new IllegalArgumentException("Key 名称不能超过 128 个字符");
        }
        int rate = request.getRateLimitPerMinute() == null
                ? normalizeRate(consumer.getDefaultRateLimitPerMinute())
                : normalizeRate(request.getRateLimitPerMinute());
        Date expiresAt = normalizeExpiration(request.getExpiresAt());
        ApiKeySecretGenerator.SecretMaterial material = secrets.create();
        Date now = new Date();
        DataServiceApiKeyPO key = new DataServiceApiKeyPO();
        key.setConsumerId(consumerId);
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
    public DataServiceKeyVO updateKey(long projectCode, long consumerId, long keyId, DataServiceKeyRequest request) {
        requireConsumer(projectCode, consumerId);
        DataServiceApiKeyPO key = requireKey(consumerId, keyId);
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
    public DataServiceKeyVO setKeyEnabled(long projectCode, long consumerId, long keyId, boolean enabled) {
        requireConsumer(projectCode, consumerId);
        DataServiceApiKeyPO key = requireKey(consumerId, keyId);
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
    public CreatedDataServiceKeyVO rotateKey(long projectCode, long consumerId, long keyId) {
        requireConsumer(projectCode, consumerId);
        DataServiceApiKeyPO key = requireKey(consumerId, keyId);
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
    public void deleteKey(long projectCode, long consumerId, long keyId) {
        requireConsumer(projectCode, consumerId);
        requireKey(consumerId, keyId);
        keyDao.deleteById(keyId);
        rateLimiter.invalidate(keyId);
    }

    @Override
    public DataServiceIpAccessPolicyVO getIpAccess(long projectCode, long consumerId) {
        requireConsumer(projectCode, consumerId);
        return consumerIpPolicy(consumerId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceIpAccessPolicyVO setIpAccessMode(long projectCode, long consumerId, String mode) {
        requireConsumer(projectCode, consumerId);
        String normalized = normalizeIpMode(mode);
        DataServiceConsumerIpAccessPolicyPO policy = new DataServiceConsumerIpAccessPolicyPO();
        policy.setConsumerId(consumerId);
        policy.setMode(normalized);
        ipAccessDao.saveConsumerMode(policy);
        return consumerIpPolicy(consumerId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceIpAccessRuleVO createIpAccessRule(long projectCode, long consumerId,
                                                        DataServiceIpAccessRuleRequest request) {
        requireConsumer(projectCode, consumerId);
        ConsumerRuleValues values = normalizeRule(request, null);
        if (ipAccessDao.existsConsumerRule(consumerId, values.ruleType, values.networkCidr, null)) {
            throw new IllegalArgumentException("该名单中已存在相同 IP/CIDR：" + values.networkCidr);
        }
        Date now = new Date();
        DataServiceConsumerIpAccessRulePO rule = new DataServiceConsumerIpAccessRulePO();
        rule.setConsumerId(consumerId);
        rule.setRuleType(values.ruleType);
        rule.setNetworkCidr(values.networkCidr);
        rule.setDescription(values.description);
        rule.setEnabled(values.enabled);
        rule.setExpiresAt(values.expiresAt);
        rule.setCreateTime(now);
        rule.setUpdateTime(now);
        ipAccessDao.insertConsumerRule(rule);
        return toConsumerRuleView(rule);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceIpAccessRuleVO updateIpAccessRule(long projectCode, long consumerId, long ruleId,
                                                        DataServiceIpAccessRuleRequest request) {
        requireConsumer(projectCode, consumerId);
        DataServiceConsumerIpAccessRulePO current = ipAccessDao.queryConsumerRule(consumerId, ruleId);
        if (current == null) {
            throw new DataServiceNotFoundException("IP 访问规则不存在：" + ruleId);
        }
        ConsumerRuleValues values = normalizeRule(request, current);
        if (ipAccessDao.existsConsumerRule(consumerId, values.ruleType, values.networkCidr, ruleId)) {
            throw new IllegalArgumentException("该名单中已存在相同 IP/CIDR：" + values.networkCidr);
        }
        current.setRuleType(values.ruleType);
        current.setNetworkCidr(values.networkCidr);
        current.setDescription(values.description);
        current.setEnabled(values.enabled);
        current.setExpiresAt(values.expiresAt);
        current.setUpdateTime(new Date());
        ipAccessDao.updateConsumerRule(current);
        return toConsumerRuleView(current);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteIpAccessRule(long projectCode, long consumerId, long ruleId) {
        requireConsumer(projectCode, consumerId);
        DataServiceConsumerIpAccessRulePO rule = ipAccessDao.queryConsumerRule(consumerId, ruleId);
        if (rule == null) {
            throw new DataServiceNotFoundException("IP 访问规则不存在：" + ruleId);
        }
        ipAccessDao.deleteConsumerRule(ruleId);
    }

    private void addToBucket(List<MutableBucket> buckets, UsageRange window, Date time,
                             long success, long failure, long duration) {
        if (time == null) {
            return;
        }
        long offset = time.getTime() - window.start.getTime();
        if (offset < 0L) {
            return;
        }
        int index = (int) (offset / (window.bucketMinutes * 60_000L));
        if (index < 0 || index >= buckets.size()) {
            return;
        }
        MutableBucket bucket = buckets.get(index);
        bucket.calls++;
        bucket.successCalls += success;
        bucket.failureCalls += failure;
        bucket.durationMs += duration;
    }

    private long average(long total, long count) {
        return count <= 0L ? 0L : Math.round((double) Math.max(0L, total) / count);
    }

    private double percent(long numerator, long denominator) {
        return denominator <= 0L ? 0D : Math.round(numerator * 1000D / denominator) / 10D;
    }

    private DataServiceConsumerPO requireConsumer(long projectCode, long consumerId) {
        DataServiceConsumerPO consumer = consumerDao.queryByIdAndProject(consumerId, projectCode);
        if (consumer == null) {
            throw new DataServiceNotFoundException("调用方不存在：" + consumerId);
        }
        return consumer;
    }

    private DataServiceApiKeyPO requireKey(long consumerId, long keyId) {
        DataServiceApiKeyPO key = keyDao.queryByConsumerIdAndId(consumerId, keyId);
        if (key == null) {
            throw new DataServiceNotFoundException("API Key 不存在：" + keyId);
        }
        return key;
    }

    private List<Long> allApiIds(long projectCode) {
        List<Long> result = new ArrayList<>();
        for (DataServiceApiPO api : apiDao.queryAllByProject(projectCode)) {
            result.add(api.getId());
        }
        return result;
    }

    private List<Long> coveredApiIds(long projectCode, DataServiceConsumerPO consumer) {
        if ("ALL".equalsIgnoreCase(consumer.getAccessScope())) {
            return allApiIds(projectCode);
        }
        return consumerDao.queryGrantedApiIds(consumer.getId());
    }

    private List<Long> normalizeApiIds(long projectCode, List<Long> apiIds) {
        if (apiIds == null || apiIds.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Long> unique = new LinkedHashSet<>();
        for (Long apiId : apiIds) {
            if (apiId == null || apiId <= 0L) {
                throw new IllegalArgumentException("API ID 必须大于 0");
            }
            if (apiDao.queryByIdAndProject(apiId, projectCode) == null) {
                throw new IllegalArgumentException("API 不存在或不属于当前项目：" + apiId);
            }
            unique.add(apiId);
        }
        return new ArrayList<>(unique);
    }

    private void ensureApiKeyProtection(long projectCode, List<Long> apiIds) {
        if (CollectionUtils.isEmpty(apiIds)) {
            return;
        }
        for (Long apiId : apiIds) {
            DataServiceApiPO api = apiDao.queryByIdAndProject(apiId, projectCode);
            if (api == null) {
                continue;
            }
            if ("API_KEY".equalsIgnoreCase(api.getAuthMode())) {
                continue;
            }
            api.setAuthMode("API_KEY");
            api.setRuntimeGeneration(nextGeneration(api.getRuntimeGeneration()));
            api.setUpdateTime(new Date());
            apiDao.updateById(api);
        }
    }

    private String normalizeName(String value) {
        if (StringUtils.isBlank(value)) {
            throw new IllegalArgumentException("调用方名称不能为空");
        }
        String result = value.trim();
        if (result.length() > 128) {
            throw new IllegalArgumentException("调用方名称不能超过 128 个字符");
        }
        return result;
    }

    private String normalizeDescription(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        String result = value.trim();
        if (result.length() > 500) {
            throw new IllegalArgumentException("调用方说明不能超过 500 个字符");
        }
        return result;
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

    private String normalizeScope(String scope) {
        if (StringUtils.isBlank(scope)) {
            throw new IllegalArgumentException("API 权限范围不能为空");
        }
        String normalized = scope.trim().toUpperCase(Locale.ROOT);
        if (!"ALL".equals(normalized) && !"SELECTED".equals(normalized)) {
            throw new IllegalArgumentException("未知 API 权限范围：" + scope);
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

    private long nextGeneration(Long current) {
        long value = current == null || current <= 0L ? 1L : current;
        return value == Long.MAX_VALUE ? 1L : value + 1L;
    }

    private DataServiceConsumerVO toView(DataServiceConsumerPO consumer, int totalApis) {
        DataServiceConsumerVO vo = new DataServiceConsumerVO();
        vo.setId(consumer.getId());
        vo.setName(consumer.getName());
        vo.setDescription(consumer.getDescription());
        vo.setEnabled(consumer.getEnabled());
        vo.setAccessScope(consumer.getAccessScope());
        List<Long> apiIds = consumerDao.queryGrantedApiIds(consumer.getId());
        vo.setApiIds(apiIds);
        vo.setApiCount("ALL".equalsIgnoreCase(consumer.getAccessScope()) ? totalApis : apiIds.size());
        List<DataServiceApiKeyPO> keys = keyDao.queryByConsumerId(consumer.getId());
        int active = 0;
        Date now = new Date();
        for (DataServiceApiKeyPO key : keys) {
            if (Boolean.TRUE.equals(key.getEnabled())
                    && (key.getExpiresAt() == null || key.getExpiresAt().after(now))) {
                active++;
            }
        }
        vo.setKeyCount(keys.size());
        vo.setActiveKeyCount(active);
        vo.setIpAccessMode(ipAccessDao.queryConsumerMode(consumer.getId()));
        vo.setIpRuleCount(ipAccessDao.queryConsumerRules(consumer.getId()).size());
        vo.setDefaultRateLimitPerMinute(consumer.getDefaultRateLimitPerMinute());
        vo.setCreateTime(consumer.getCreateTime());
        vo.setUpdateTime(consumer.getUpdateTime());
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

    private DataServiceIpAccessPolicyVO consumerIpPolicy(long consumerId) {
        DataServiceIpAccessPolicyVO vo = new DataServiceIpAccessPolicyVO();
        vo.setMode(ipAccessDao.queryConsumerMode(consumerId));
        List<DataServiceIpAccessRuleVO> rules = new ArrayList<>();
        for (DataServiceConsumerIpAccessRulePO rule : ipAccessDao.queryConsumerRules(consumerId)) {
            rules.add(toConsumerRuleView(rule));
        }
        vo.setRules(rules);
        return vo;
    }

    private DataServiceIpAccessRuleVO toConsumerRuleView(DataServiceConsumerIpAccessRulePO rule) {
        DataServiceIpAccessRuleVO vo = new DataServiceIpAccessRuleVO();
        vo.setId(rule.getId());
        vo.setConsumerId(rule.getConsumerId());
        vo.setRuleType(rule.getRuleType());
        vo.setNetworkCidr(rule.getNetworkCidr());
        vo.setDescription(rule.getDescription());
        vo.setEnabled(rule.getEnabled());
        vo.setExpiresAt(rule.getExpiresAt());
        vo.setCreateTime(rule.getCreateTime());
        vo.setUpdateTime(rule.getUpdateTime());
        return vo;
    }

    private ConsumerRuleValues normalizeRule(DataServiceIpAccessRuleRequest input,
                                             DataServiceConsumerIpAccessRulePO current) {
        if (input == null) {
            throw new IllegalArgumentException("IP 访问规则不能为空");
        }
        String ruleType = StringUtils.isBlank(input.getRuleType())
                ? (current == null ? null : current.getRuleType())
                : input.getRuleType().trim().toUpperCase(Locale.ROOT);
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
        Date expiresAt = input.getExpiresAt() == null
                ? (current == null ? null : current.getExpiresAt()) : input.getExpiresAt();
        if (expiresAt != null && !expiresAt.after(new Date())
                && (current == null || !expiresAt.equals(current.getExpiresAt()))) {
            throw new IllegalArgumentException("规则过期时间必须晚于当前时间");
        }
        return new ConsumerRuleValues(ruleType, network, description, enabled, expiresAt);
    }

    private static final class MutableBucket {

        private final String time;
        private long calls;
        private long successCalls;
        private long failureCalls;
        private long durationMs;

        private MutableBucket(String time) {
            this.time = time;
        }
    }

    private static final class MutableApiUsage {

        private final long apiId;
        private long calls;
        private long successCalls;
        private long durationMs;

        private MutableApiUsage(long apiId) {
            this.apiId = apiId;
        }

        private void on(long success, long duration) {
            this.calls++;
            this.successCalls += success;
            this.durationMs += duration;
        }
    }

    private static final class UsageRange {

        private final String range;
        private final Date start;
        private final Date end;
        private final int bucketMinutes;
        private final int bucketCount;
        private final SimpleDateFormat formatter;

        private UsageRange(String range, Date start, Date end, int bucketMinutes,
                           int bucketCount, String pattern) {
            this.range = range;
            this.start = start;
            this.end = end;
            this.bucketMinutes = bucketMinutes;
            this.bucketCount = bucketCount;
            this.formatter = new SimpleDateFormat(pattern);
            this.formatter.setTimeZone(TimeZone.getDefault());
        }

        private static UsageRange of(String raw, Date now) {
            String range = StringUtils.isBlank(raw) ? "24h" : raw.trim().toLowerCase(Locale.ROOT);
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(now);
            if ("24h".equals(range)) {
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                Date end = new Date(calendar.getTime().getTime() + 3600_000L);
                return new UsageRange("24h", new Date(end.getTime() - 24L * 3600_000L),
                        end, 60, 24, "HH:mm");
            }
            if ("7d".equals(range)) {
                int hour = calendar.get(Calendar.HOUR_OF_DAY);
                calendar.set(Calendar.HOUR_OF_DAY, (hour / 6) * 6);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                Date end = new Date(calendar.getTime().getTime() + 6L * 3600_000L);
                return new UsageRange("7d", new Date(end.getTime() - 28L * 6L * 3600_000L),
                        end, 360, 28, "MM-dd HH:mm");
            }
            if ("30d".equals(range)) {
                calendar.set(Calendar.HOUR_OF_DAY, 0);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                Date end = new Date(calendar.getTime().getTime() + 24L * 3600_000L);
                return new UsageRange("30d", new Date(end.getTime() - 30L * 24L * 3600_000L),
                        end, 1440, 30, "MM-dd");
            }
            throw new IllegalArgumentException("调用用量时间范围仅支持 24h、7d、30d");
        }

        private String label(Date time) {
            return formatter.format(time);
        }
    }

    private static final class ConsumerRuleValues {

        private final String ruleType;
        private final String networkCidr;
        private final String description;
        private final boolean enabled;
        private final Date expiresAt;

        private ConsumerRuleValues(String ruleType, String networkCidr, String description,
                                   boolean enabled, Date expiresAt) {
            this.ruleType = ruleType;
            this.networkCidr = networkCidr;
            this.description = description;
            this.enabled = enabled;
            this.expiresAt = expiresAt;
        }
    }
}