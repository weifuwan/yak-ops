package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.dao.entity.DataServiceAlertEventPO;
import io.yak.ops.dao.entity.DataServiceAlertRulePO;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.repository.dataservice.DataServiceAlertEventDao;
import io.yak.ops.dao.repository.dataservice.DataServiceAlertRuleDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceCallLogDao;
import io.yak.ops.dataservice.api.dto.DataServiceAlertEventQuery;
import io.yak.ops.dataservice.api.dto.DataServiceAlertRuleRequest;
import io.yak.ops.dataservice.api.vo.DataServiceAlertEventVO;
import io.yak.ops.dataservice.api.vo.DataServiceAlertRuleVO;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.execution.DataServiceAlertNotifier;
import io.yak.ops.dataservice.service.DataServiceAlertService;

import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataServiceAlertServiceImpl extends BaseServiceImpl implements DataServiceAlertService {

    private static final Logger LOG = LoggerFactory.getLogger(DataServiceAlertServiceImpl.class);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final DataServiceApiDao apiDao;
    private final DataServiceAlertRuleDao alertRuleDao;
    private final DataServiceAlertEventDao alertEventDao;
    private final DataServiceCallLogDao callLogDao;
    private final DataServiceAlertNotifier alertNotifier;

    @Override
    public List<DataServiceAlertRuleVO> listRules(long projectCode, long apiId) {
        requireApi(projectCode, apiId);
        List<DataServiceAlertRulePO> rows = alertRuleDao.queryByApi(projectCode, apiId);
        List<DataServiceAlertRuleVO> result = new ArrayList<>(rows.size());
        for (DataServiceAlertRulePO row : rows) {
            result.add(toRuleView(row));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceAlertRuleVO createRule(long projectCode, long apiId,
                                             DataServiceAlertRuleRequest request) {
        requireApi(projectCode, apiId);
        DataServiceAlertRulePO po = new DataServiceAlertRulePO();
        po.setProjectCode(projectCode);
        po.setApiId(apiId);
        apply(po, request);
        Date now = new Date();
        po.setCreateTime(now);
        po.setUpdateTime(now);
        alertRuleDao.insert(po);
        return toRuleView(po);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceAlertRuleVO updateRule(long projectCode, long apiId, long ruleId,
                                             DataServiceAlertRuleRequest request) {
        requireApi(projectCode, apiId);
        DataServiceAlertRulePO existing = alertRuleDao.queryByIdAndApi(ruleId, apiId);
        if (existing == null) {
            throw new DataServiceNotFoundException("告警规则不存在：" + ruleId);
        }
        apply(existing, request);
        existing.setUpdateTime(new Date());
        alertRuleDao.updateById(existing);
        return toRuleView(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRule(long projectCode, long apiId, long ruleId) {
        requireApi(projectCode, apiId);
        DataServiceAlertRulePO existing = alertRuleDao.queryByIdAndApi(ruleId, apiId);
        if (existing == null) {
            throw new DataServiceNotFoundException("告警规则不存在：" + ruleId);
        }
        alertRuleDao.deleteById(ruleId);
    }

    @Override
    public IPage<DataServiceAlertEventVO> pageEvents(long projectCode, DataServiceAlertEventQuery query) {
        DataServiceAlertEventQuery values = query == null ? new DataServiceAlertEventQuery() : query;
        if (values.getApiId() != null) {
            requireApi(projectCode, values.getApiId());
        }
        int pageNo = Math.max(1, values.getPageNo());
        int pageSize = Math.max(1, Math.min(200, values.getPageSize()));
        IPage<DataServiceAlertEventPO> page = alertEventDao.queryPage(
                new Page<DataServiceAlertEventPO>(pageNo, pageSize),
                projectCode, values.getApiId(), values.getAcknowledged());
        Map<Long, DataServiceApiPO> apiCache = new HashMap<>();
        Page<DataServiceAlertEventVO> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        List<DataServiceAlertEventVO> records = new ArrayList<>(page.getRecords().size());
        for (DataServiceAlertEventPO row : page.getRecords()) {
            DataServiceApiPO api = apiCache.computeIfAbsent(row.getApiId(),
                    id -> apiDao.queryByIdAndProject(id, projectCode));
            records.add(toEventView(row, api));
        }
        result.setRecords(records);
        return result;
    }

    @Override
    public long unreadCount(long projectCode, Long apiId) {
        if (apiId != null) {
            requireApi(projectCode, apiId);
        }
        return alertEventDao.countUnread(projectCode, apiId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean acknowledgeEvent(long projectCode, long eventId) {
        DataServiceAlertEventPO event = alertEventDao.queryByIdAndProject(eventId, projectCode);
        if (event == null) {
            throw new DataServiceNotFoundException("告警事件不存在：" + eventId);
        }
        if (Boolean.TRUE.equals(event.getAcknowledged())) {
            return true;
        }
        if (alertEventDao.acknowledge(eventId, projectCode, new Date()) > 0) {
            return true;
        }
        DataServiceAlertEventPO latest = alertEventDao.queryByIdAndProject(eventId, projectCode);
        return latest != null && Boolean.TRUE.equals(latest.getAcknowledged());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int acknowledgeAll(long projectCode, Long apiId) {
        if (apiId != null) {
            requireApi(projectCode, apiId);
        }
        return alertEventDao.acknowledgeAll(projectCode, apiId, new Date());
    }

    @Override
    public void evaluate(DataServiceApiPO definition) {
        List<DataServiceAlertRulePO> rules =
                alertRuleDao.queryEnabledByApi(definition.getProjectCode(), definition.getId());
        if (rules.isEmpty()) {
            return;
        }
        Date now = new Date();
        for (DataServiceAlertRulePO rule : rules) {
            try {
                evaluateRule(definition, rule, now);
            } catch (RuntimeException exception) {
                LOG.warn("Data Service alert evaluation failed: apiId={}, ruleId={}, cause={}",
                        definition.getId(), rule.getId(), exception.getMessage());
            }
        }
    }

    private void evaluateRule(DataServiceApiPO definition, DataServiceAlertRulePO rule, Date now) {
        int windowMinutes = rule.getWindowMinutes() == null || rule.getWindowMinutes() <= 0
                ? 5
                : rule.getWindowMinutes();
        int minSamples = rule.getMinSamples() == null || rule.getMinSamples() <= 0
                ? 5
                : rule.getMinSamples();
        Date since = new Date(now.getTime() - windowMinutes * 60_000L);
        long total = callLogDao.countByApiSince(
                definition.getProjectCode(), definition.getId(), since);
        if (total < minSamples) {
            return;
        }
        BigDecimal observed;
        boolean triggered;
        String metricLabel;
        String unit;
        if (DataServiceAlertRulePO.METRIC_FAILURE_RATE.equalsIgnoreCase(rule.getMetric())
                || DataServiceAlertRulePO.METRIC_SERVER_ERROR_RATE.equalsIgnoreCase(rule.getMetric())) {
            boolean serverOnly = DataServiceAlertRulePO.METRIC_SERVER_ERROR_RATE
                    .equalsIgnoreCase(rule.getMetric());
            metricLabel = serverOnly ? "服务端错误率" : "失败率";
            unit = "%";
            long failures = serverOnly
                    ? callLogDao.countServerFailuresByApiSince(
                            definition.getProjectCode(), definition.getId(), since)
                    : callLogDao.countFailuresByApiSince(
                            definition.getProjectCode(), definition.getId(), since);
            observed = BigDecimal.valueOf(failures).multiply(HUNDRED)
                    .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
            triggered = observed.compareTo(rule.getThresholdValue()) >= 0;
        } else if (DataServiceAlertRulePO.METRIC_AVG_DURATION_MS.equalsIgnoreCase(rule.getMetric())) {
            metricLabel = "平均耗时";
            unit = " ms";
            Double average = callLogDao.averageDurationMsSince(
                    definition.getProjectCode(), definition.getId(), since);
            if (average == null) {
                return;
            }
            observed = BigDecimal.valueOf(average).setScale(2, RoundingMode.HALF_UP);
            triggered = observed.compareTo(rule.getThresholdValue()) >= 0;
        } else {
            return;
        }
        if (!triggered) {
            return;
        }
        int cooldownSeconds = rule.getCooldownSeconds() == null || rule.getCooldownSeconds() < 0
                ? 0
                : rule.getCooldownSeconds();
        Date cooldownCutoff = new Date(now.getTime() - cooldownSeconds * 1000L);
        if (alertRuleDao.markTriggeredIfReady(rule.getId(), now, cooldownCutoff) == 0) {
            return;
        }
        String message = String.format(Locale.ROOT,
                "服务「%s」近 %d 分钟%s %s%s 达到阈值 %s%s（样本 %d 次）",
                definition.getName(), windowMinutes, metricLabel,
                observed.toPlainString(), unit, rule.getThresholdValue().toPlainString(), unit, total);
        DataServiceAlertEventPO event = new DataServiceAlertEventPO();
        event.setProjectCode(definition.getProjectCode());
        event.setApiId(definition.getId());
        event.setRuleId(rule.getId());
        event.setRuleName(rule.getName());
        event.setMetric(rule.getMetric());
        event.setThresholdValue(rule.getThresholdValue());
        event.setObservedValue(observed);
        event.setSampleCount((int) Math.min(Integer.MAX_VALUE, total));
        event.setWindowMinutes(windowMinutes);
        event.setMessage(message.length() > 1000 ? message.substring(0, 1000) : message);
        boolean webhookConfigured = StringUtils.isNotBlank(rule.getWebhookUrl());
        event.setWebhookStatus(webhookConfigured ? "PENDING" : DataServiceAlertEventPO.WEBHOOK_SKIPPED);
        event.setAcknowledged(!Boolean.TRUE.equals(rule.getNotifyInSite()));
        event.setCreateTime(now);
        alertEventDao.insert(event);
        if (webhookConfigured) {
            alertNotifier.notify(definition, rule, event);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteForApi(long apiId) {
        alertRuleDao.deleteByApiId(apiId);
        alertEventDao.deleteByApiId(apiId);
    }

    private void apply(DataServiceAlertRulePO po, DataServiceAlertRuleRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("告警规则配置不能为空");
        }
        String name = StringUtils.trimToNull(request.getName());
        if (name == null) {
            throw new IllegalArgumentException("告警规则名称不能为空");
        }
        if (name.length() > 128) {
            throw new IllegalArgumentException("告警规则名称不能超过 128 个字符");
        }
        String metric = StringUtils.defaultIfBlank(request.getMetric(), DataServiceAlertRulePO.METRIC_FAILURE_RATE)
                .trim().toUpperCase(Locale.ROOT);
        if (!DataServiceAlertRulePO.METRIC_FAILURE_RATE.equals(metric)
                && !DataServiceAlertRulePO.METRIC_SERVER_ERROR_RATE.equals(metric)
                && !DataServiceAlertRulePO.METRIC_AVG_DURATION_MS.equals(metric)) {
            throw new IllegalArgumentException("不支持的告警指标：" + metric);
        }
        BigDecimal threshold = request.getThresholdValue();
        if (threshold == null) {
            throw new IllegalArgumentException("告警阈值不能为空");
        }
        if (DataServiceAlertRulePO.METRIC_FAILURE_RATE.equals(metric)
                || DataServiceAlertRulePO.METRIC_SERVER_ERROR_RATE.equals(metric)) {
            if (threshold.compareTo(BigDecimal.ZERO) <= 0 || threshold.compareTo(HUNDRED) > 0) {
                throw new IllegalArgumentException("失败率阈值必须在 0~100 之间");
            }
        } else if (threshold.compareTo(BigDecimal.ZERO) <= 0
                || threshold.compareTo(BigDecimal.valueOf(3_600_000L)) > 0) {
            throw new IllegalArgumentException("耗时阈值必须大于 0 且不超过 3600000 毫秒");
        }
        int windowMinutes = request.getWindowMinutes() == null ? 5 : request.getWindowMinutes();
        if (windowMinutes < 1 || windowMinutes > 1440) {
            throw new IllegalArgumentException("统计窗口必须在 1~1440 分钟之间");
        }
        int minSamples = request.getMinSamples() == null ? 5 : request.getMinSamples();
        if (minSamples < 1 || minSamples > 100000) {
            throw new IllegalArgumentException("最小样本数必须在 1~100000 之间");
        }
        int cooldownSeconds = request.getCooldownSeconds() == null ? 300 : request.getCooldownSeconds();
        if (cooldownSeconds < 0 || cooldownSeconds > 86400) {
            throw new IllegalArgumentException("冷却时间必须在 0~86400 秒之间");
        }
        boolean notifyInSite = request.getNotifyInSite() == null || request.getNotifyInSite();
        String webhookUrl = normalizeWebhook(request.getWebhookUrl());
        if (!notifyInSite && webhookUrl == null) {
            throw new IllegalArgumentException("站内通知与 Webhook 至少启用一种");
        }
        po.setName(name);
        po.setMetric(metric);
        po.setThresholdValue(threshold.setScale(2, RoundingMode.HALF_UP));
        po.setWindowMinutes(windowMinutes);
        po.setMinSamples(minSamples);
        po.setCooldownSeconds(cooldownSeconds);
        po.setNotifyInSite(notifyInSite);
        po.setWebhookUrl(webhookUrl);
        po.setEnabled(request.getEnabled() == null || request.getEnabled());
    }

    private String normalizeWebhook(String raw) {
        String value = StringUtils.trimToNull(raw);
        if (value == null) {
            return null;
        }
        if (value.length() > 500) {
            throw new IllegalArgumentException("Webhook 地址不能超过 500 个字符");
        }
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            if (scheme == null || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    || StringUtils.isBlank(uri.getHost())) {
                throw new IllegalArgumentException("Webhook 地址必须是有效的 http/https URL");
            }
            return value;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Webhook 地址必须是有效的 http/https URL");
        }
    }

    private DataServiceApiPO requireApi(long projectCode, long apiId) {
        DataServiceApiPO api = apiDao.queryByIdAndProject(apiId, projectCode);
        if (api == null) {
            throw new DataServiceNotFoundException("数据服务不存在：" + apiId);
        }
        return api;
    }

    private DataServiceAlertRuleVO toRuleView(DataServiceAlertRulePO po) {
        DataServiceAlertRuleVO vo = new DataServiceAlertRuleVO();
        vo.setId(po.getId());
        vo.setProjectCode(po.getProjectCode());
        vo.setApiId(po.getApiId());
        vo.setName(po.getName());
        vo.setMetric(po.getMetric());
        vo.setThresholdValue(po.getThresholdValue());
        vo.setWindowMinutes(po.getWindowMinutes());
        vo.setMinSamples(po.getMinSamples());
        vo.setCooldownSeconds(po.getCooldownSeconds());
        vo.setNotifyInSite(po.getNotifyInSite());
        vo.setWebhookUrl(po.getWebhookUrl());
        vo.setEnabled(po.getEnabled());
        vo.setLastTriggeredAt(po.getLastTriggeredAt());
        vo.setCreateTime(po.getCreateTime());
        vo.setUpdateTime(po.getUpdateTime());
        return vo;
    }

    private DataServiceAlertEventVO toEventView(DataServiceAlertEventPO po, DataServiceApiPO api) {
        DataServiceAlertEventVO vo = new DataServiceAlertEventVO();
        vo.setId(po.getId());
        vo.setProjectCode(po.getProjectCode());
        vo.setApiId(po.getApiId());
        vo.setApiName(api == null ? null : api.getName());
        vo.setApiPath(api == null ? null : api.getPath());
        vo.setRuleId(po.getRuleId());
        vo.setRuleName(po.getRuleName());
        vo.setMetric(po.getMetric());
        vo.setThresholdValue(po.getThresholdValue());
        vo.setObservedValue(po.getObservedValue());
        vo.setSampleCount(po.getSampleCount());
        vo.setWindowMinutes(po.getWindowMinutes());
        vo.setMessage(po.getMessage());
        vo.setWebhookStatus(po.getWebhookStatus());
        vo.setWebhookError(po.getWebhookError());
        vo.setAcknowledged(po.getAcknowledged());
        vo.setAcknowledgedAt(po.getAcknowledgedAt());
        vo.setCreateTime(po.getCreateTime());
        return vo;
    }
}
