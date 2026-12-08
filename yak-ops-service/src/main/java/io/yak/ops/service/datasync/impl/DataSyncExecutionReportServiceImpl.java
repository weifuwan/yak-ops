package io.yak.ops.service.datasync.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataSyncExecutionReport;
import io.yak.ops.dao.entity.DataSyncTableReport;
import io.yak.ops.dao.entity.DataSyncOffsetPoint;
import io.yak.ops.dao.entity.DataSyncRecoveryPoint;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.dao.repository.DataSyncExecutionReportDao;
import io.yak.ops.dao.repository.DataSyncTableReportDao;
import io.yak.ops.dao.repository.DataSyncOffsetPointDao;
import io.yak.ops.dao.repository.DataSyncRecoveryPointDao;
import io.yak.ops.dao.repository.TaskInstanceDao;
import io.yak.ops.extract.master.transportor.DataSyncExecutionMetrics;
import io.yak.ops.extract.master.transportor.DataSyncReportAck;
import io.yak.ops.extract.master.transportor.DataSyncReportRequest;
import io.yak.ops.extract.master.transportor.DataSyncRecoveryPointReport;
import io.yak.ops.extract.master.transportor.DataSyncTableMetrics;
import io.yak.ops.extract.master.transportor.DataSyncSourceOffset;
import io.yak.ops.service.datasync.DataSyncExecutionReportService;
import io.yak.ops.service.datasync.model.DataSyncExecutionReportDetail;

import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataSyncExecutionReportServiceImpl extends BaseServiceImpl
        implements DataSyncExecutionReportService {

    private static final int SUPPORTED_PROTOCOL_VERSION = 1;
    private static final String TASK_TYPE = "DATA_SYNC";

    private final DataSyncExecutionReportDao executionReportDao;
    private final DataSyncTableReportDao tableReportDao;
    private final DataSyncOffsetPointDao offsetPointDao;
    private final TaskInstanceDao taskInstanceDao;
    private final DataSyncRecoveryPointDao recoveryPointDao;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSyncReportAck acceptReport(DataSyncReportRequest request) {
        String validationError = validate(request);
        if (validationError != null) {
            log.warn(
                    "Rejected invalid data sync report, executionId={}, taskInstanceId={}, sequence={}, reason={}",
                    request == null ? null : request.getExecutionId(),
                    request == null ? null : request.getTaskInstanceId(),
                    request == null ? null : request.getSequence(),
                    validationError);
            return DataSyncReportAck.rejected("REJECTED", 0L, validationError);
        }
        log.info(
                "Received data sync report for persistence, executionId={}, taskInstanceId={}, jobId={}, sequence={}, reportType={}, executionState={}, metricsState={}, readRecords={}, snapshotRecords={}, incrementalRecords={}, committedRecords={}, tableCount={}, tables={}",
                request.getExecutionId(),
                request.getTaskInstanceId(),
                request.getJobId(),
                request.getSequence(),
                request.getReportType(),
                request.getExecutionState(),
                request.getMetricsState(),
                request.getSummary().getReadRecords(),
                request.getSummary().getSnapshotRecords(),
                request.getSummary().getIncrementalRecords(),
                request.getSummary().getCommittedRecords(),
                request.getTables() == null ? 0 : request.getTables().size(),
                request.getTables());

        TaskInstance taskInstance = taskInstanceDao.queryByIdForUpdate(request.getTaskInstanceId());
        if (taskInstance == null || !TASK_TYPE.equals(taskInstance.getTaskType())) {
            return DataSyncReportAck.rejected("REJECTED", 0L, "Task instance is not a DATA_SYNC task");
        }

        log.info(
                "Loaded task instance for data sync report, taskInstanceId={}, taskType={}, executeType={}, projectCode={}",
                taskInstance.getId(),
                taskInstance.getTaskType(),
                taskInstance.getTaskExecuteType(),
                taskInstance.getProjectCode());
        DataSyncExecutionReport report = executionReportDao.queryByExecutionId(request.getExecutionId());
        log.info(
                "Loaded existing data sync report row, executionId={}, rowFound={}, rowId={}, latestSequence={}, finalized={}",
                request.getExecutionId(),
                report != null,
                report == null ? null : report.getId(),
                report == null ? null : report.getLatestSequence(),
                report == null ? null : report.getFinalized());
        if (report != null
                && (!Objects.equals(report.getTaskInstanceId(), request.getTaskInstanceId())
                        || !Objects.equals(report.getJobId(), request.getJobId()))) {
            return DataSyncReportAck.rejected(
                    "REJECTED", valueOrZero(report.getLatestSequence()), "Execution identity cannot be changed");
        }
        if (report != null && Boolean.TRUE.equals(report.getFinalized())) {
            return DataSyncReportAck.accepted("FINAL_ALREADY_ACCEPTED", valueOrZero(report.getLatestSequence()));
        }

        long latestSequence = report == null ? 0L : valueOrZero(report.getLatestSequence());
        long incomingSequence = request.getSequence();
        boolean finalReport = "FINAL".equals(request.getReportType());
        if (incomingSequence < latestSequence) {
            return DataSyncReportAck.rejected("STALE", latestSequence, "Report sequence is older than latest");
        }
        if (incomingSequence == latestSequence && !(finalReport && report != null)) {
            return DataSyncReportAck.accepted("DUPLICATE", latestSequence);
        }

        Date now = new Date();
        long collectedAt = request.getCollectedAt() == null ? now.getTime() : request.getCollectedAt();
        String summaryJson = JSONUtils.toJsonString(request.getSummary());
        if (report == null) {
            report = DataSyncExecutionReport.builder()
                    .executionId(request.getExecutionId())
                    .taskInstanceId(request.getTaskInstanceId())
                    .submittedAt(request.getSubmittedAt() == null ? now.getTime() : request.getSubmittedAt())
                    .jobId(request.getJobId())
                    .deploymentMode(request.getDeploymentMode())
                    .clusterId(request.getClusterId())
                    .reportVersion(request.getProtocolVersion())
                    .createTime(now)
                    .build();
        }

        report.setExecutionState(request.getExecutionState());
        report.setMetricsState(request.getMetricsState());
        report.setLatestSequence(incomingSequence);
        report.setLatestCollectedAt(collectedAt);
        report.setLatestSnapshotJson(summaryJson);
        report.setLastMetricsError(request.getMetricsError());
        report.setUpdateTime(now);

        if (finalReport) {
            report.setFinalSequence(incomingSequence);
            report.setFinalCollectedAt(collectedAt);
            report.setFinalSnapshotJson(summaryJson);
            report.setFinalized(true);
        } else if (report.getFinalized() == null) {
            report.setFinalized(false);
        }

        boolean reportWriteSucceeded;
        String reportWriteOperation;
        if (report.getId() == null) {
            reportWriteSucceeded = executionReportDao.insert(report) > 0;
            reportWriteOperation = "INSERT";
        } else {
            reportWriteSucceeded = executionReportDao.updateById(report);
            reportWriteOperation = "UPDATE";
        }
        log.info(
                "Wrote data sync execution report row, operation={}, writeSucceeded={}, rowId={}, executionId={}, taskInstanceId={}, sequence={}, reportType={}, metricsState={}, summaryJsonLength={}",
                reportWriteOperation,
                reportWriteSucceeded,
                report.getId(),
                request.getExecutionId(),
                request.getTaskInstanceId(),
                incomingSequence,
                request.getReportType(),
                request.getMetricsState(),
                summaryJson.length());

        upsertTableReports(request, collectedAt, now, finalReport);
        if (incomingSequence > latestSequence) {
            persistOffsetPoints(request, taskInstance, collectedAt, now);
        }
        persistRecoveryPoint(request, taskInstance, now);
        linkRecoveredExecution(request, taskInstance);
        if (finalReport) {
            DataSyncExecutionReport persisted = executionReportDao.queryByExecutionId(request.getExecutionId());
            List<DataSyncTableReport> persistedTables =
                    tableReportDao.queryByExecutionId(request.getExecutionId());
            DataSyncExecutionMetrics persistedSummary = persisted == null
                    ? null
                    : JSONUtils.parseObject(persisted.getFinalSnapshotJson(), DataSyncExecutionMetrics.class);
            log.info(
                    "Verified final data sync report in database, executionId={}, rowFound={}, rowId={}, finalized={}, finalSequence={}, persistedSummary={}, tableRows={}",
                    request.getExecutionId(),
                    persisted != null,
                    persisted == null ? null : persisted.getId(),
                    persisted == null ? null : persisted.getFinalized(),
                    persisted == null ? null : persisted.getFinalSequence(),
                    persistedSummary,
                    persistedTables == null ? 0 : persistedTables.size());
        }
        return DataSyncReportAck.accepted("ACCEPTED", incomingSequence);
    }

    @Override
    public DataSyncExecutionReportDetail getLatestReport(int taskInstanceId) {
        DataSyncExecutionReport report = executionReportDao.queryLatestByTaskInstanceId(taskInstanceId);
        if (report == null) {
            log.info("No persisted data sync execution report found, taskInstanceId={}", taskInstanceId);
            return null;
        }

        boolean finalized = Boolean.TRUE.equals(report.getFinalized());
        DataSyncExecutionMetrics latestSnapshot = JSONUtils.parseObject(
                report.getLatestSnapshotJson(), DataSyncExecutionMetrics.class);
        DataSyncExecutionMetrics finalSnapshot = JSONUtils.parseObject(
                report.getFinalSnapshotJson(), DataSyncExecutionMetrics.class);
        log.info(
                "Read data sync execution report from database, taskInstanceId={}, executionId={}, rowId={}, executionState={}, metricsState={}, latestSequence={}, finalSequence={}, finalized={}, latestSnapshot={}, finalSnapshot={}",
                taskInstanceId,
                report.getExecutionId(),
                report.getId(),
                report.getExecutionState(),
                report.getMetricsState(),
                report.getLatestSequence(),
                report.getFinalSequence(),
                finalized,
                latestSnapshot,
                finalSnapshot);

        List<DataSyncTableMetrics> tables = new ArrayList<>();
        List<DataSyncTableReport> persistedTableRows =
                tableReportDao.queryByExecutionId(report.getExecutionId());
        log.info(
                "Read data sync table report rows from database, taskInstanceId={}, executionId={}, rowCount={}, selectedMetrics={}",
                taskInstanceId,
                report.getExecutionId(),
                persistedTableRows == null ? 0 : persistedTableRows.size(),
                finalized ? "FINAL" : "LATEST");
        List<DataSyncOffsetPoint> latestOffsetPoints =
                offsetPointDao.queryLatestByExecutionId(report.getExecutionId(), 300);
        List<DataSyncOffsetPoint> offsetPoints = latestOffsetPoints == null
                ? new ArrayList<>()
                : new ArrayList<>(latestOffsetPoints);
        Collections.reverse(offsetPoints);
        log.info(
                "Read data sync offset points from database, executionId={}, pointCount={}",
                report.getExecutionId(),
                offsetPoints.size());
        for (DataSyncTableReport tableReport : persistedTableRows) {
            String metricsJson = finalized
                    ? tableReport.getFinalMetricsJson()
                    : tableReport.getLatestMetricsJson();
            if (StringUtils.isBlank(metricsJson)) {
                log.warn(
                        "Data sync table report row has no selected metrics JSON, executionId={}, rowId={}, tableKey={}, selectedMetrics={}",
                        report.getExecutionId(),
                        tableReport.getId(),
                        tableReport.getTableKey(),
                        finalized ? "FINAL" : "LATEST");
                continue;
            }
            DataSyncTableMetrics metrics = JSONUtils.parseObject(metricsJson, DataSyncTableMetrics.class);
            if (metrics != null) {
                tables.add(metrics);
                log.info(
                        "Read data sync table metrics from database, executionId={}, rowId={}, sourceTable={}, sinkTable={}, metricsState={}, readRecords={}, snapshotRecords={}, incrementalRecords={}, committedRecords={}, selectedMetrics={}",
                        report.getExecutionId(),
                        tableReport.getId(),
                        metrics.getSourceTable(),
                        metrics.getSinkTable(),
                        metrics.getMetricsState(),
                        metrics.getReadRecords(),
                        metrics.getSnapshotRecords(),
                        metrics.getIncrementalRecords(),
                        metrics.getCommittedRecords(),
                        finalized ? "FINAL" : "LATEST");
            }
        }

        return DataSyncExecutionReportDetail.builder()
                .executionId(report.getExecutionId())
                .taskInstanceId(report.getTaskInstanceId())
                .jobId(report.getJobId())
                .deploymentMode(report.getDeploymentMode())
                .clusterId(report.getClusterId())
                .executionState(report.getExecutionState())
                .metricsState(report.getMetricsState())
                .latestSequence(report.getLatestSequence())
                .finalSequence(report.getFinalSequence())
                .latestCollectedAt(report.getLatestCollectedAt())
                .finalCollectedAt(report.getFinalCollectedAt())
                .finalized(Boolean.TRUE.equals(report.getFinalized()))
                .metricsError(report.getLastMetricsError())
                .latestSnapshot(JSONUtils.parseObject(
                        report.getLatestSnapshotJson(), DataSyncExecutionMetrics.class))
                .finalSnapshot(JSONUtils.parseObject(
                        report.getFinalSnapshotJson(), DataSyncExecutionMetrics.class))
                .tables(tables)
                .offsetPoints(offsetPoints)
                .build();
    }

    @Override
    public Map<Integer, String> getLatestExecutionReports(List<Integer> taskInstanceIds) {
        if (taskInstanceIds == null || taskInstanceIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Integer> requestedIds = taskInstanceIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(java.util.stream.Collectors.toList());
        if (requestedIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Integer, String> reports = new LinkedHashMap<>();
        Set<Integer> seenTaskInstances = new HashSet<>();
        for (DataSyncExecutionReport report : executionReportDao.queryByTaskInstanceIds(requestedIds)) {
            if (report == null || report.getTaskInstanceId() == null
                    || !seenTaskInstances.add(report.getTaskInstanceId())) {
                continue;
            }
            String snapshotJson = StringUtils.isNotBlank(report.getLatestSnapshotJson())
                    ? report.getLatestSnapshotJson()
                    : report.getFinalSnapshotJson();
            if (StringUtils.isBlank(snapshotJson)) {
                continue;
            }
            DataSyncExecutionMetrics snapshot =
                    JSONUtils.parseObject(snapshotJson, DataSyncExecutionMetrics.class);
            if (snapshot != null) {
                if (snapshot.getBatchReport() != null) {
                    reports.put(
                            report.getTaskInstanceId(),
                            JSONUtils.toJsonString(snapshot.getBatchReport()));
                } else if (snapshot.getExecutionSummary() != null) {
                    reports.put(
                            report.getTaskInstanceId(),
                            JSONUtils.toJsonString(snapshot.getExecutionSummary()));
                }
            }
        }
        return reports;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteByTaskInstanceIds(List<Integer> taskInstanceIds) {
        if (taskInstanceIds == null || taskInstanceIds.isEmpty()) {
            return;
        }

        List<Integer> instanceIds = taskInstanceIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(java.util.stream.Collectors.toList());
        if (instanceIds.isEmpty()) {
            return;
        }

        List<DataSyncExecutionReport> reports = executionReportDao.queryByTaskInstanceIds(instanceIds);
        List<String> executionIds = reports.stream()
                .map(DataSyncExecutionReport::getExecutionId)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .collect(java.util.stream.Collectors.toList());

        int deletedTableReports = 0;
        int deletedOffsetPoints = 0;
        if (!executionIds.isEmpty()) {
            deletedTableReports = tableReportDao.deleteByWrapper(
                    new QueryWrapper<DataSyncTableReport>().in("execution_id", executionIds));
            deletedOffsetPoints = offsetPointDao.deleteByWrapper(
                    new QueryWrapper<DataSyncOffsetPoint>().in("execution_id", executionIds));
        }

        int deletedRecoveryPoints = recoveryPointDao.deleteByWrapper(
                new QueryWrapper<DataSyncRecoveryPoint>().in("task_instance_id", instanceIds));
        int deletedExecutionReports = executionReportDao.deleteByWrapper(
                new QueryWrapper<DataSyncExecutionReport>().in("task_instance_id", instanceIds));

        log.info(
                "Deleted data sync execution history, taskInstanceCount={}, executionCount={}, "
                        + "executionReports={}, tableReports={}, offsetPoints={}, recoveryPoints={}",
                instanceIds.size(), executionIds.size(), deletedExecutionReports,
                deletedTableReports, deletedOffsetPoints, deletedRecoveryPoints);
    }

    private void persistOffsetPoints(
            DataSyncReportRequest request, TaskInstance taskInstance, long collectedAt, Date now) {
        if (taskInstance.getTaskExecuteType() != TaskExecuteType.STREAM
                || request.getOffsets() == null || request.getOffsets().isEmpty()) {
            return;
        }

        Set<String> seenSourceKeys = new HashSet<>();
        for (DataSyncSourceOffset offset : request.getOffsets()) {
            if (offset == null
                    || StringUtils.isBlank(offset.getSourceKey())
                    || StringUtils.isBlank(offset.getOffsetType())
                    || StringUtils.isBlank(offset.getDisplayValue())
                    || StringUtils.isBlank(offset.getPositionValue())) {
                continue;
            }
            String sourceKey = offset.getSourceKey().trim();
            if (sourceKey.length() > 256 || offset.getOffsetType().length() > 32
                    || offset.getDisplayValue().length() > 512
                    || (offset.getUnit() != null && offset.getUnit().length() > 32)
                    || !seenSourceKeys.add(sourceKey)) {
                continue;
            }

            BigDecimal position;
            try {
                position = new BigDecimal(offset.getPositionValue()).setScale(0, RoundingMode.UNNECESSARY);
            } catch (NumberFormatException | ArithmeticException exception) {
                log.warn("Ignoring invalid source offset position, executionId={}, sourceKey={}",
                        request.getExecutionId(), sourceKey);
                continue;
            }
            if (position.signum() < 0 || position.precision() > 38) {
                log.warn("Ignoring out-of-range source offset position, executionId={}, sourceKey={}",
                        request.getExecutionId(), sourceKey);
                continue;
            }

            DataSyncOffsetPoint point = DataSyncOffsetPoint.builder()
                    .executionId(request.getExecutionId())
                    .sourceKey(sourceKey)
                    .sequence(request.getSequence())
                    .collectedAt(collectedAt)
                    .offsetType(offset.getOffsetType())
                    .displayValue(offset.getDisplayValue())
                    .positionValue(position)
                    .positionUnit(offset.getUnit())
                    .createTime(now)
                    .build();
            offsetPointDao.insert(point);
        }
    }

    private void persistRecoveryPoint(DataSyncReportRequest request, TaskInstance taskInstance, Date now) {
        if (taskInstance.getTaskExecuteType() != TaskExecuteType.STREAM) {
            if (request.getRecoveryPoint() != null) {
                log.warn("Ignoring recovery point report for BATCH DATA_SYNC instance, taskInstanceId={}",
                        taskInstance.getId());
            }
            return;
        }
        DataSyncRecoveryPointReport report = request.getRecoveryPoint();
        if (report == null) {
            return;
        }
        if (!"CHECKPOINT".equals(report.getRecoveryType())
                || StringUtils.isBlank(report.getRecoveryPointId())
                || StringUtils.isBlank(report.getRestorePath())
                || report.getCompletedAt() == null
                || report.getCompletedAt() <= 0L) {
            log.warn("Ignoring invalid Flink recovery point report, executionId={}", request.getExecutionId());
            return;
        }

        Date completedAt = new Date(report.getCompletedAt());
        DataSyncRecoveryPoint point = DataSyncRecoveryPoint.builder()
                .taskInstanceId(taskInstance.getId())
                .projectCode(taskInstance.getProjectCode())
                .taskCode(taskInstance.getTaskCode())
                .taskDefinitionVersion(taskInstance.getTaskDefinitionVersion())
                .executionId(request.getExecutionId())
                .jobId(request.getJobId())
                .recoveryPointId(report.getRecoveryPointId())
                .checkpointId(report.getCheckpointId())
                .runtimeMode(request.getDeploymentMode())
                .recoveryType(report.getRecoveryType())
                .restorePath(report.getRestorePath())
                .state("AVAILABLE")
                .createdAt(completedAt == null ? now : completedAt)
                .completedAt(completedAt)
                .build();
        recoveryPointDao.saveCheckpointIfAbsent(point);
    }

    private void linkRecoveredExecution(DataSyncReportRequest request, TaskInstance taskInstance) {
        if (StringUtils.isBlank(request.getRecoveredFromRecoveryPointId())
                || taskInstance.getWorkflowInstanceId() <= 0) {
            return;
        }
        boolean linked = recoveryPointDao.markUsedByInstance(
                request.getRecoveredFromRecoveryPointId(),
                taskInstance.getId(),
                taskInstance.getWorkflowInstanceId());
        if (!linked) {
            log.warn("Could not link recovered CDC execution to recovery point, recoveryPointId={}, taskInstanceId={}",
                    request.getRecoveredFromRecoveryPointId(), taskInstance.getId());
        }
    }

    private void upsertTableReports(
            DataSyncReportRequest request, long collectedAt, Date now, boolean finalReport) {
        List<DataSyncTableReport> existingReports =
                tableReportDao.queryByExecutionId(request.getExecutionId());
        log.info(
                "Loaded existing table report rows before persistence, executionId={}, sequence={}, existingRows={}, incomingRows={}",
                request.getExecutionId(),
                request.getSequence(),
                existingReports == null ? 0 : existingReports.size(),
                request.getTables() == null ? 0 : request.getTables().size());
        int clearedCount = 0;
        for (DataSyncTableReport existing : existingReports) {
            clearedCount += tableReportDao.clearSnapshotFields(
                    existing.getId(), request.getSequence(), collectedAt, now, finalReport);
        }

        int upsertedCount = 0;
        List<DataSyncTableMetrics> incomingTables = request.getTables();
        if (incomingTables != null) {
            for (DataSyncTableMetrics metrics : incomingTables) {
                if (metrics == null || (StringUtils.isBlank(metrics.getSourceTable())
                        && StringUtils.isBlank(metrics.getSinkTable()))) {
                    continue;
                }
                String tableKey = tableKey(metrics.getSourceTable(), metrics.getSinkTable());
                DataSyncTableReport report = tableReportDao.queryByExecutionIdAndTableKey(
                        request.getExecutionId(), tableKey);
                if (report == null) {
                    report = tableReportDao.queryByExecutionIdAndPartialTableMapping(
                            request.getExecutionId(), metrics.getSourceTable(), metrics.getSinkTable());
                }
                if (report == null) {
                    report = DataSyncTableReport.builder()
                            .executionId(request.getExecutionId())
                            .tableKey(tableKey)
                            .sourceTable(metrics.getSourceTable())
                            .sinkTable(metrics.getSinkTable())
                            .createTime(now)
                            .build();
                } else {
                    // Route metadata is authoritative; it can fill names that were previously
                    // absent when older collectors only reported the Sink metric group.
                    report.setSourceTable(metrics.getSourceTable());
                    report.setSinkTable(metrics.getSinkTable());
                    report.setTableKey(tableKey);
                }
                report.setLatestMetricsJson(JSONUtils.toJsonString(metrics));
                report.setLatestSequence(request.getSequence());
                report.setLatestCollectedAt(collectedAt);
                report.setUpdateTime(now);
                if (finalReport) {
                    report.setFinalMetricsJson(JSONUtils.toJsonString(metrics));
                    report.setFinalCollectedAt(collectedAt);
                }
                boolean writeSucceeded;
                String operation;
                if (report.getId() == null) {
                    writeSucceeded = tableReportDao.insert(report) > 0;
                    operation = "INSERT";
                } else {
                    writeSucceeded = tableReportDao.updateById(report);
                    operation = "UPDATE";
                }
                log.info(
                        "Wrote data sync table metrics row, operation={}, writeSucceeded={}, rowId={}, executionId={}, sequence={}, reportType={}, sourceTable={}, sinkTable={}, metricsState={}, readRecords={}, snapshotRecords={}, incrementalRecords={}, committedRecords={}",
                        operation,
                        writeSucceeded,
                        report.getId(),
                        request.getExecutionId(),
                        request.getSequence(),
                        request.getReportType(),
                        metrics.getSourceTable(),
                        metrics.getSinkTable(),
                        metrics.getMetricsState(),
                        metrics.getReadRecords(),
                        metrics.getSnapshotRecords(),
                        metrics.getIncrementalRecords(),
                        metrics.getCommittedRecords());
                upsertedCount++;
            }
        }

        log.info(
                "Persisted CDC table report snapshot, executionId={}, sequence={}, reportType={}, "
                        + "incomingTables={}, existingTables={}, clearedTables={}, upsertedTables={}",
                request.getExecutionId(),
                request.getSequence(),
                request.getReportType(),
                incomingTables == null ? 0 : incomingTables.size(),
                existingReports.size(),
                clearedCount,
                upsertedCount);
        if (clearedCount < existingReports.size()) {
            log.warn(
                    "CDC table report snapshot sequence was not applied to every existing row, "
                            + "executionId={}, sequence={}, existingTables={}, clearedTables={}",
                    request.getExecutionId(),
                    request.getSequence(),
                    existingReports.size(),
                    clearedCount);
        }
    }

    private static String validate(DataSyncReportRequest request) {
        if (request == null) {
            return "Report is required";
        }
        if (!Integer.valueOf(SUPPORTED_PROTOCOL_VERSION).equals(request.getProtocolVersion())) {
            return "Unsupported report protocol version";
        }
        if (StringUtils.isBlank(request.getExecutionId()) || request.getTaskInstanceId() == null
                || request.getTaskInstanceId() <= 0 || StringUtils.isBlank(request.getJobId())) {
            return "Execution identity is incomplete";
        }
        if (request.getSequence() == null || request.getSequence() <= 0) {
            return "Report sequence must be positive";
        }
        if (!"SNAPSHOT".equals(request.getReportType()) && !"FINAL".equals(request.getReportType())) {
            return "Unsupported report type";
        }
        if (StringUtils.isBlank(request.getDeploymentMode())
                || StringUtils.isBlank(request.getExecutionState())
                || StringUtils.isBlank(request.getMetricsState())
                || request.getSummary() == null) {
            return "Deployment mode, execution state, metrics state and summary are required";
        }
        return null;
    }

    private static long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }

    private static String tableKey(String sourceTable, String sinkTable) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(((sourceTable == null ? "" : sourceTable) + "\u001f"
                            + (sinkTable == null ? "" : sinkTable)).getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                result.append(String.format("%02x", value & 0xff));
            }
            return result.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to build CDC table report key", exception);
        }
    }
}
