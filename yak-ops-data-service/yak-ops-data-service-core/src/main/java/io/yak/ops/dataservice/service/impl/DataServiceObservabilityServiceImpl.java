package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.common.utils.DateUtils;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceCallLogHourlyPO;
import io.yak.ops.dao.entity.DataServiceCallLogPO;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceCallLogDao;
import io.yak.ops.dao.repository.dataservice.DataServiceRateWindowDao;
import io.yak.ops.dataservice.api.dto.DataServiceLogQuery;
import io.yak.ops.dataservice.api.vo.DataServiceInvocationRecordVO;
import io.yak.ops.dataservice.api.vo.DataServiceOverviewVO;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.service.DataServiceObservabilityService;

import org.apache.commons.lang3.StringUtils;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class DataServiceObservabilityServiceImpl extends BaseServiceImpl
        implements
            DataServiceObservabilityService {

    private static final int HOT_API_LIMIT = 8;
    private static final int FAILURE_LIMIT = 8;

    private final DataServiceApiDao apiDao;
    private final DataServiceCallLogDao callLogDao;
    private final DataServiceRateWindowDao rateWindowDao;
    private final TransactionTemplate transactionTemplate;
    private final int rawRetentionDays;
    private final int rollupRetentionDays;
    private final int maxHourlyBucketsPerRun;

    public DataServiceObservabilityServiceImpl(
                                               DataServiceApiDao apiDao,
                                               DataServiceCallLogDao callLogDao,
                                               DataServiceRateWindowDao rateWindowDao,
                                               PlatformTransactionManager transactionManager,
                                               @Value("${data-service.observability.raw-retention-days:30}") int rawRetentionDays,
                                               @Value("${data-service.observability.rollup-retention-days:365}") int rollupRetentionDays,
                                               @Value("${data-service.observability.max-hourly-buckets-per-run:168}") int maxHourlyBucketsPerRun) {
        this.apiDao = apiDao;
        this.callLogDao = callLogDao;
        this.rateWindowDao = rateWindowDao;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.rawRetentionDays = Math.max(1, rawRetentionDays);
        this.rollupRetentionDays = Math.max(this.rawRetentionDays, rollupRetentionDays);
        this.maxHourlyBucketsPerRun = Math.max(1, Math.min(744, maxHourlyBucketsPerRun));
    }

    @Override
    public List<DataServiceInvocationRecordVO> recentLogs(long projectCode, Long apiId, int limit) {
        if (apiId != null && apiDao.queryByIdAndProject(apiId, projectCode) == null) {
            throw new DataServiceNotFoundException("数据服务不存在：" + apiId);
        }
        int bounded = Math.max(1, Math.min(200, limit));
        List<DataServiceCallLogPO> rows = callLogDao.queryRecent(projectCode, apiId, bounded);
        List<DataServiceInvocationRecordVO> result = new ArrayList<>(rows.size());
        for (DataServiceCallLogPO row : rows) {
            result.add(toRecordView(row));
        }
        return result;
    }

    @Override
    public IPage<DataServiceInvocationRecordVO> pageLogs(long projectCode, DataServiceLogQuery query) {
        DataServiceLogQuery values = query == null ? new DataServiceLogQuery() : query;
        if (values.getApiId() != null && apiDao.queryByIdAndProject(values.getApiId(), projectCode) == null) {
            throw new DataServiceNotFoundException("数据服务不存在：" + values.getApiId());
        }
        int pageNo = Math.max(1, values.getPageNo());
        int pageSize = Math.max(1, Math.min(200, values.getPageSize()));
        Date start = parseDate(values.getStartDate(), "开始日期");
        String endDate = StringUtils.trimToNull(values.getEndDate());
        Date end = parseDate(endDate, "结束日期");
        if (end != null && endDate.length() <= 10) {
            end = new Date(end.getTime() + 24L * 3600L * 1000L);
        }
        if (start != null && end != null && !start.before(end)) {
            throw new IllegalArgumentException("开始日期必须早于结束日期");
        }
        IPage<DataServiceCallLogPO> page = callLogDao.queryPageByProject(
                new Page<DataServiceCallLogPO>(pageNo, pageSize), projectCode,
                values.getApiId(), values.getConsumerId(),
                StringUtils.trimToNull(values.getCallerType()), values.getSuccess(),
                StringUtils.trimToNull(values.getKeyword()), values.getMinDurationMs(), start, end);
        Page<DataServiceInvocationRecordVO> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        List<DataServiceInvocationRecordVO> records = new ArrayList<>(page.getRecords().size());
        for (DataServiceCallLogPO row : page.getRecords()) {
            records.add(toRecordView(row));
        }
        result.setRecords(records);
        return result;
    }

    @Override
    public DataServiceOverviewVO overview(long projectCode, String range) {
        return buildOverview(projectCode, null, range);
    }

    @Override
    public DataServiceOverviewVO apiOverview(long projectCode, long apiId, String range) {
        return buildOverview(projectCode, apiId, range);
    }

    private DataServiceOverviewVO buildOverview(long projectCode, Long apiId, String range) {
        RangeWindow window = RangeWindow.of(range, new Date());
        List<DataServiceApiPO> apis;
        if (apiId == null) {
            apis = apiDao.queryAllByProject(projectCode);
        } else {
            DataServiceApiPO api = apiDao.queryByIdAndProject(apiId, projectCode);
            if (api == null) {
                throw new DataServiceNotFoundException("数据服务不存在：" + apiId);
            }
            apis = Collections.singletonList(api);
        }
        long running = 0L;
        Map<Long, DataServiceApiPO> apiById = new HashMap<>();
        for (DataServiceApiPO api : apis) {
            apiById.put(api.getId(), api);
            if (Boolean.TRUE.equals(api.getEnabled())) {
                running++;
            }
        }
        List<DataServiceCallLogPO> raw = callLogDao.queryRawBetween(
                projectCode, apiId, window.start, window.end);
        List<DataServiceCallLogHourlyPO> hourly = callLogDao.queryHourlyBetween(
                projectCode, apiId, window.start, window.end);
        Map<Integer, Long> statusCounts = new LinkedHashMap<>();
        Map<String, Long> errorCounts = new LinkedHashMap<>();
        Map<String, Integer> errorStatuses = new LinkedHashMap<>();

        List<MutableBucket> buckets = new ArrayList<>(window.bucketCount);
        for (int i = 0; i < window.bucketCount; i++) {
            Date bucketStart = new Date(window.start.getTime() + (long) i * window.bucketMinutes * 60_000L);
            buckets.add(new MutableBucket(window.label(bucketStart)));
        }
        long totalCalls = 0L;
        long successCalls = 0L;
        long failureCalls = 0L;
        long clientErrorCalls = 0L;
        long serverFailureCalls = 0L;
        long totalDuration = 0L;
        long totalRows = 0L;
        Map<Long, MutableHotApi> hotMap = new LinkedHashMap<>();
        for (DataServiceCallLogHourlyPO row : hourly) {
            long calls = value(row.getTotalCalls());
            long success = value(row.getSuccessCalls());
            long failure = value(row.getFailureCalls());
            long duration = value(row.getTotalDurationMs());
            long rows = value(row.getTotalRows());
            totalCalls += calls;
            successCalls += success;
            failureCalls += failure;
            serverFailureCalls += failure;
            totalDuration += duration;
            totalRows += rows;
            Date time = row.getBucketHour();
            addToBucket(buckets, window, time, calls, success, failure, duration);
            if (row.getApiId() != null) {
                MutableHotApi hot = hotMap.get(row.getApiId());
                if (hot == null) {
                    hot = new MutableHotApi(row.getApiId());
                    hotMap.put(row.getApiId(), hot);
                }
                hot.on(calls, success, duration);
            }
        }
        List<DataServiceCallLogPO> failures = new ArrayList<>();
        for (DataServiceCallLogPO row : raw) {
            long calls = 1L;
            long success = Boolean.TRUE.equals(row.getSuccess()) ? 1L : 0L;
            long failure = success == 0L ? 1L : 0L;
            long duration = row.getDurationMs() == null ? 0L : row.getDurationMs();
            long rows = row.getRowCount() == null ? 0L : row.getRowCount();
            totalCalls += calls;
            successCalls += success;
            failureCalls += failure;
            totalDuration += duration;
            totalRows += rows;
            addToBucket(buckets, window, row.getCreateTime(), calls, success, failure, duration);
            if (row.getApiId() != null) {
                MutableHotApi hot = hotMap.get(row.getApiId());
                if (hot == null) {
                    hot = new MutableHotApi(row.getApiId());
                    hotMap.put(row.getApiId(), hot);
                }
                hot.on(calls, success, duration);
            }
            int status = row.getHttpStatus() != null ? row.getHttpStatus()
                    : (success == 1L ? 200 : 500);
            increment(statusCounts, status);
            if (failure == 1L) {
                failures.add(row);
                if (status >= 400 && status < 500) {
                    clientErrorCalls++;
                } else {
                    serverFailureCalls++;
                }
                String code = StringUtils.defaultIfBlank(row.getErrorCode(), String.valueOf(status));
                increment(errorCounts, code);
                if (!errorStatuses.containsKey(code)) {
                    errorStatuses.put(code, status);
                }
            }
        }
        Collections.sort(failures, new Comparator<DataServiceCallLogPO>() {

            @Override
            public int compare(DataServiceCallLogPO left, DataServiceCallLogPO right) {
                return right.getCreateTime().compareTo(left.getCreateTime());
            }
        });

        DataServiceOverviewVO vo = new DataServiceOverviewVO();
        vo.setRange(window.range);
        vo.setStartTime(window.start);
        vo.setEndTime(window.end);
        vo.setApiTotal((long) apis.size());
        vo.setRunningApis(running);
        vo.setStoppedApis(Math.max(0L, apis.size() - running));
        vo.setTotalCalls(totalCalls);
        vo.setSuccessCalls(successCalls);
        vo.setFailureCalls(failureCalls);
        vo.setClientErrorCalls(clientErrorCalls);
        vo.setServerFailureCalls(serverFailureCalls);
        vo.setSuccessRate(percent(successCalls, totalCalls));
        vo.setAverageDurationMs(average(totalDuration, totalCalls));
        vo.setTotalRows(totalRows);
        List<DataServiceOverviewVO.TrendPoint> trend = new ArrayList<>(buckets.size());
        for (MutableBucket bucket : buckets) {
            DataServiceOverviewVO.TrendPoint point = new DataServiceOverviewVO.TrendPoint();
            point.setTime(bucket.time);
            point.setCalls(bucket.calls);
            point.setSuccessCalls(bucket.successCalls);
            point.setFailureCalls(bucket.failureCalls);
            point.setAverageDurationMs(average(bucket.durationMs, bucket.calls));
            trend.add(point);
        }
        vo.setTrend(trend);
        List<MutableHotApi> hotList = new ArrayList<>(hotMap.values());
        Collections.sort(hotList, new Comparator<MutableHotApi>() {

            @Override
            public int compare(MutableHotApi left, MutableHotApi right) {
                int byCalls = Long.compare(right.calls, left.calls);
                return byCalls != 0 ? byCalls : Long.compare(left.apiId, right.apiId);
            }
        });
        List<DataServiceOverviewVO.HotApi> hotApis = new ArrayList<>();
        for (int i = 0; i < Math.min(HOT_API_LIMIT, hotList.size()); i++) {
            MutableHotApi hot = hotList.get(i);
            DataServiceApiPO api = apiById.get(hot.apiId);
            DataServiceOverviewVO.HotApi item = new DataServiceOverviewVO.HotApi();
            item.setApiId(hot.apiId);
            item.setName(api == null ? "API #" + hot.apiId : api.getName());
            item.setPath(api == null ? "" : api.getPath());
            item.setCalls(hot.calls);
            item.setSuccessRate(percent(hot.successCalls, hot.calls));
            item.setAverageDurationMs(average(hot.durationMs, hot.calls));
            hotApis.add(item);
        }
        vo.setHotApis(hotApis);
        List<DataServiceOverviewVO.FailureItem> recentFailures = new ArrayList<>();
        for (int i = 0; i < Math.min(FAILURE_LIMIT, failures.size()); i++) {
            DataServiceCallLogPO row = failures.get(i);
            DataServiceOverviewVO.FailureItem item = new DataServiceOverviewVO.FailureItem();
            item.setId(row.getId());
            item.setApiId(row.getApiId());
            item.setServiceName(row.getServiceName());
            item.setServicePath(row.getServicePath());
            item.setRequestId(row.getRequestId());
            item.setHttpStatus(row.getHttpStatus());
            item.setErrorCode(row.getErrorCode());
            item.setDurationMs(row.getDurationMs());
            item.setErrorMessage(row.getErrorMessage());
            item.setCreateTime(row.getCreateTime());
            recentFailures.add(item);
        }
        vo.setRecentFailures(recentFailures);
        List<Integer> statuses = new ArrayList<>(statusCounts.keySet());
        Collections.sort(statuses);
        List<DataServiceOverviewVO.StatusStat> statusStats = new ArrayList<>(statuses.size());
        for (Integer status : statuses) {
            DataServiceOverviewVO.StatusStat stat = new DataServiceOverviewVO.StatusStat();
            stat.setStatus(status);
            stat.setCalls(statusCounts.get(status));
            statusStats.add(stat);
        }
        vo.setStatusDistribution(statusStats);
        List<Map.Entry<String, Long>> errors = new ArrayList<>(errorCounts.entrySet());
        Collections.sort(errors, new Comparator<Map.Entry<String, Long>>() {

            @Override
            public int compare(Map.Entry<String, Long> left, Map.Entry<String, Long> right) {
                int byCalls = Long.compare(right.getValue(), left.getValue());
                return byCalls != 0 ? byCalls : left.getKey().compareTo(right.getKey());
            }
        });
        List<DataServiceOverviewVO.ErrorStat> errorStats = new ArrayList<>(errors.size());
        for (Map.Entry<String, Long> entry : errors) {
            DataServiceOverviewVO.ErrorStat stat = new DataServiceOverviewVO.ErrorStat();
            stat.setCode(entry.getKey());
            stat.setCalls(entry.getValue());
            stat.setHttpStatus(errorStatuses.get(entry.getKey()));
            errorStats.add(stat);
        }
        vo.setErrorDistribution(errorStats);
        return vo;
    }

    private <K> void increment(Map<K, Long> counts, K key) {
        Long current = counts.get(key);
        counts.put(key, current == null ? 1L : current + 1L);
    }

    @Override
    public void maintain() {
        maintainAt(new Date());
    }

    @Override
    public void maintainAt(Date now) {
        Date rawCutoff = truncateHour(new Date(now.getTime() - rawRetentionDays * 24L * 3600L * 1000L));
        int buckets = 0;
        while (buckets < maxHourlyBucketsPerRun) {
            Date oldest = callLogDao.queryOldestRawTime(null);
            if (oldest == null) {
                break;
            }
            Date hourStart = truncateHour(oldest);
            Date hourEnd = new Date(hourStart.getTime() + 3600_000L);
            if (!hourEnd.before(rawCutoff) && !hourEnd.equals(rawCutoff)) {
                break;
            }
            final Date start = hourStart;
            final Date end = hourEnd;
            try {
                Boolean processed = transactionTemplate.execute(status -> {
                    rollupHour(start, end);
                    return Boolean.TRUE;
                });
                if (!Boolean.TRUE.equals(processed)) {
                    break;
                }
                buckets++;
            } catch (RuntimeException exception) {
                log.warn("Data Service rollup failed for hour {}: {}", start, exception.getMessage());
                break;
            }
        }
        Date rollupCutoff = new Date(now.getTime() - rollupRetentionDays * 24L * 3600L * 1000L);
        int expiredRollups = callLogDao.deleteHourlyBefore(rollupCutoff);
        long currentMinute = now.getTime() / 60_000L;
        int expiredWindows = rateWindowDao.deleteBefore(currentMinute - 2L);
        if (buckets > 0 || expiredRollups > 0 || expiredWindows > 0) {
            log.info(
                    "Data Service observability maintenance complete: hourlyBuckets={}, expiredRollups={}, expiredRateWindows={}",
                    buckets, expiredRollups, expiredWindows);
        }
    }

    private void rollupHour(Date hourStart, Date hourEnd) {
        List<DataServiceCallLogPO> rows = callLogDao.queryRawHour(hourStart, hourEnd);
        Map<String, DataServiceCallLogHourlyPO> aggregates = new LinkedHashMap<>();
        for (DataServiceCallLogPO row : rows) {
            String key = row.getProjectCode() + ":" + row.getApiId();
            DataServiceCallLogHourlyPO aggregate = aggregates.get(key);
            if (aggregate == null) {
                aggregate = new DataServiceCallLogHourlyPO();
                aggregate.setProjectCode(row.getProjectCode());
                aggregate.setApiId(row.getApiId());
                aggregate.setBucketHour(hourStart);
                aggregate.setServiceName(row.getServiceName());
                aggregate.setServicePath(row.getServicePath());
                aggregate.setTotalCalls(0L);
                aggregate.setSuccessCalls(0L);
                aggregate.setFailureCalls(0L);
                aggregate.setTotalDurationMs(0L);
                aggregate.setTotalRows(0L);
                aggregates.put(key, aggregate);
            }
            aggregate.setTotalCalls(aggregate.getTotalCalls() + 1L);
            if (Boolean.TRUE.equals(row.getSuccess())) {
                aggregate.setSuccessCalls(aggregate.getSuccessCalls() + 1L);
                aggregate.setLastSuccessAt(maxDate(aggregate.getLastSuccessAt(), row.getCreateTime()));
            } else {
                aggregate.setFailureCalls(aggregate.getFailureCalls() + 1L);
                aggregate.setLastFailureAt(maxDate(aggregate.getLastFailureAt(), row.getCreateTime()));
            }
            aggregate.setTotalDurationMs(aggregate.getTotalDurationMs()
                    + (row.getDurationMs() == null ? 0L : row.getDurationMs()));
            aggregate.setTotalRows(aggregate.getTotalRows()
                    + (row.getRowCount() == null ? 0L : row.getRowCount()));
            aggregate.setFirstCallAt(minDate(aggregate.getFirstCallAt(), row.getCreateTime()));
            aggregate.setLastCallAt(maxDate(aggregate.getLastCallAt(), row.getCreateTime()));
        }
        Date now = new Date();
        for (DataServiceCallLogHourlyPO aggregate : aggregates.values()) {
            DataServiceCallLogHourlyPO existing = callLogDao.queryHourly(
                    aggregate.getProjectCode(), aggregate.getApiId(), hourStart);
            if (existing != null) {
                aggregate.setTotalCalls(aggregate.getTotalCalls() + value(existing.getTotalCalls()));
                aggregate.setSuccessCalls(aggregate.getSuccessCalls() + value(existing.getSuccessCalls()));
                aggregate.setFailureCalls(aggregate.getFailureCalls() + value(existing.getFailureCalls()));
                aggregate.setTotalDurationMs(aggregate.getTotalDurationMs() + value(existing.getTotalDurationMs()));
                aggregate.setTotalRows(aggregate.getTotalRows() + value(existing.getTotalRows()));
                aggregate.setFirstCallAt(minDate(existing.getFirstCallAt(), aggregate.getFirstCallAt()));
                aggregate.setLastCallAt(maxDate(existing.getLastCallAt(), aggregate.getLastCallAt()));
                aggregate.setLastSuccessAt(maxDate(existing.getLastSuccessAt(), aggregate.getLastSuccessAt()));
                aggregate.setLastFailureAt(maxDate(existing.getLastFailureAt(), aggregate.getLastFailureAt()));
            }
            aggregate.setUpdateTime(now);
            callLogDao.saveHourly(aggregate);
        }
        callLogDao.deleteRawHour(hourStart, hourEnd);
    }

    private void addToBucket(List<MutableBucket> buckets, RangeWindow window, Date time,
                             long calls, long success, long failure, long duration) {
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
        bucket.calls += calls;
        bucket.successCalls += success;
        bucket.failureCalls += failure;
        bucket.durationMs += duration;
    }

    private DataServiceInvocationRecordVO toRecordView(DataServiceCallLogPO po) {
        DataServiceInvocationRecordVO vo = new DataServiceInvocationRecordVO();
        vo.setId(po.getId());
        vo.setProjectCode(po.getProjectCode());
        vo.setApiId(po.getApiId());
        vo.setServiceName(po.getServiceName());
        vo.setServicePath(po.getServicePath());
        vo.setRequestId(po.getRequestId());
        vo.setCallerType(po.getCallerType());
        vo.setApiKeyId(po.getApiKeyId());
        vo.setApiKeyName(po.getApiKeyName());
        vo.setApiKeyPrefix(po.getApiKeyPrefix());
        vo.setConsumerId(po.getConsumerId());
        vo.setClientIp(po.getClientIp());
        vo.setParamsJson(po.getParamsJson());
        vo.setSuccess(po.getSuccess());
        vo.setHttpStatus(po.getHttpStatus());
        vo.setErrorCode(po.getErrorCode());
        vo.setDurationMs(po.getDurationMs());
        vo.setRowCount(po.getRowCount());
        vo.setErrorMessage(po.getErrorMessage());
        vo.setCreateTime(po.getCreateTime());
        return vo;
    }

    private Date parseDate(String raw, String label) {
        String value = StringUtils.trimToNull(raw);
        if (value == null) {
            return null;
        }
        String normalized = value.length() <= 10 ? value + " 00:00:00" : value;
        Date parsed = DateUtils.parse(normalized, "yyyy-MM-dd HH:mm:ss", null);
        if (parsed == null) {
            throw new IllegalArgumentException(label + "格式应为 yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss");
        }
        return parsed;
    }

    private Date truncateHour(Date time) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(time);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTime();
    }

    private long value(Long value) {
        return value == null ? 0L : value;
    }

    private Date maxDate(Date left, Date right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.after(right) ? left : right;
    }

    private Date minDate(Date left, Date right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.before(right) ? left : right;
    }

    private long average(long total, long count) {
        return count <= 0L ? 0L : Math.round((double) Math.max(0L, total) / count);
    }

    private double percent(long numerator, long denominator) {
        return denominator <= 0L ? 0D : Math.round(numerator * 1000D / denominator) / 10D;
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

    private static final class MutableHotApi {

        private final long apiId;
        private long calls;
        private long successCalls;
        private long durationMs;

        private MutableHotApi(long apiId) {
            this.apiId = apiId;
        }

        private void on(long calls, long success, long duration) {
            this.calls += calls;
            this.successCalls += success;
            this.durationMs += duration;
        }
    }

    private static final class RangeWindow {

        private final String range;
        private final Date start;
        private final Date end;
        private final int bucketMinutes;
        private final int bucketCount;
        private final SimpleDateFormat formatter;

        private RangeWindow(String range, Date start, Date end, int bucketMinutes, int bucketCount,
                            String pattern) {
            this.range = range;
            this.start = start;
            this.end = end;
            this.bucketMinutes = bucketMinutes;
            this.bucketCount = bucketCount;
            this.formatter = new SimpleDateFormat(pattern);
            this.formatter.setTimeZone(TimeZone.getDefault());
        }

        private static RangeWindow of(String raw, Date now) {
            String range = StringUtils.isBlank(raw) ? "24h" : raw.trim().toLowerCase();
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(now);
            if ("24h".equals(range)) {
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                Date end = new Date(calendar.getTime().getTime() + 3600_000L);
                return new RangeWindow("24h", new Date(end.getTime() - 24L * 3600_000L),
                        end, 60, 24, "HH:mm");
            }
            if ("7d".equals(range)) {
                int hour = calendar.get(Calendar.HOUR_OF_DAY);
                calendar.set(Calendar.HOUR_OF_DAY, (hour / 6) * 6);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                Date end = new Date(calendar.getTime().getTime() + 6L * 3600_000L);
                return new RangeWindow("7d", new Date(end.getTime() - 28L * 6L * 3600_000L),
                        end, 360, 28, "MM-dd HH:mm");
            }
            if ("30d".equals(range)) {
                calendar.set(Calendar.HOUR_OF_DAY, 0);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                Date end = new Date(calendar.getTime().getTime() + 24L * 3600_000L);
                return new RangeWindow("30d", new Date(end.getTime() - 30L * 24L * 3600_000L),
                        end, 1440, 30, "MM-dd");
            }
            throw new IllegalArgumentException("运行概览时间范围仅支持 24h、7d、30d");
        }

        private String label(Date time) {
            return formatter.format(time);
        }
    }
}
