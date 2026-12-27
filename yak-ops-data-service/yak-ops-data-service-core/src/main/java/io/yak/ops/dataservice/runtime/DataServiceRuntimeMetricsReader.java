package io.yak.ops.dataservice.runtime;

import io.yak.ops.dao.entity.DataServiceCallLogHourlyPO;
import io.yak.ops.dao.entity.DataServiceCallLogPO;
import io.yak.ops.dao.repository.dataservice.DataServiceCallLogDao;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Component;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;

/** Loads cluster-wide invocation evidence from raw audit rows and hourly rollups. */
@Component
@RequiredArgsConstructor
public class DataServiceRuntimeMetricsReader {

    private final DataServiceCallLogDao callLogDao;

    public ClusterMetrics load(long projectCode, long apiId) {
        Date start = new Date(0L);
        Date end = new Date(System.currentTimeMillis() + 60_000L);
        List<DataServiceCallLogPO> raw = callLogDao.queryRawBetween(projectCode, apiId, start, end);
        List<DataServiceCallLogHourlyPO> hourly = callLogDao.queryHourlyBetween(projectCode, apiId, start, end);
        long total = 0L;
        long success = 0L;
        long failure = 0L;
        long clientError = 0L;
        long serverFailure = 0L;
        long totalDuration = 0L;
        Date lastSuccess = null;
        Date lastFailure = null;
        List<Long> durations = new ArrayList<>();
        for (DataServiceCallLogHourlyPO row : hourly) {
            long rowTotal = value(row.getTotalCalls());
            total += rowTotal;
            success += value(row.getSuccessCalls());
            long rowFailure = value(row.getFailureCalls());
            failure += rowFailure;
            serverFailure += rowFailure;
            totalDuration += value(row.getTotalDurationMs());
            lastSuccess = maxDate(lastSuccess, row.getLastSuccessAt());
            lastFailure = maxDate(lastFailure, row.getLastFailureAt());
        }
        for (DataServiceCallLogPO row : raw) {
            total++;
            long duration = value(row.getDurationMs());
            totalDuration += duration;
            durations.add(duration);
            if (Boolean.TRUE.equals(row.getSuccess())) {
                success++;
                lastSuccess = maxDate(lastSuccess, row.getCreateTime());
            } else {
                failure++;
                Integer status = row.getHttpStatus();
                if (status != null && status >= 400 && status < 500) {
                    clientError++;
                } else {
                    serverFailure++;
                }
                lastFailure = maxDate(lastFailure, row.getCreateTime());
            }
        }
        Collections.sort(durations);
        long p95 = durations.isEmpty() ? 0L
                : durations.get(Math.min(durations.size() - 1, (int) Math.ceil(durations.size() * 0.95D) - 1));
        long average = total == 0L ? 0L : totalDuration / total;
        double successRate = total == 0L ? 0D : Math.round(success * 1000D / total) / 10D;
        return new ClusterMetrics(total, success, failure, clientError, serverFailure,
                totalDuration, average, p95, successRate, lastSuccess, lastFailure);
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

    @Data
    @AllArgsConstructor
    public static class ClusterMetrics {

        private long totalCalls;

        private long successCalls;

        private long failureCalls;

        private long clientErrorCalls;

        private long serverFailureCalls;

        private long totalDurationMs;

        private long averageDurationMs;

        private long p95DurationMs;

        private double successRate;

        private Date lastSuccessAt;

        private Date lastFailureAt;
    }
}
