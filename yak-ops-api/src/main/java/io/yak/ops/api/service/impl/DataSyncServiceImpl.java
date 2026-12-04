package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.datasync.DataSyncPublishRequest;
import io.yak.ops.api.dto.datasync.DataSyncTaskRequest;
import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.api.enums.DataSyncScope;
import io.yak.ops.api.enums.DataSyncType;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataSyncService;
import io.yak.ops.api.service.DataSyncInstanceActionPolicy;
import io.yak.ops.api.service.datasync.lifecycle.DataSyncLifecycleContext;
import io.yak.ops.api.service.datasync.lifecycle.DataSyncLifecycleStrategyResolver;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.service.WorkflowDefinitionService;
import io.yak.ops.api.service.WorkflowInstanceService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataSyncCapabilitiesVO;
import io.yak.ops.api.vo.DataSyncConnectorOptionsVO;
import io.yak.ops.api.vo.DataSyncDefinitionVO;
import io.yak.ops.api.vo.DataSyncExecutionReportVO;
import io.yak.ops.api.vo.DataSyncExecutionStatsVO;
import io.yak.ops.api.vo.DataSyncInstanceVO;
import io.yak.ops.api.vo.DataSyncInstanceActionResultVO;
import io.yak.ops.api.vo.DataSyncMetricsSnapshotVO;
import io.yak.ops.api.vo.DataSyncOffsetPointVO;
import io.yak.ops.api.vo.DataSyncOverviewVO;
import io.yak.ops.api.vo.DataSyncTableReportVO;
import io.yak.ops.api.vo.DataSyncTaskExecutionStateVO;
import io.yak.ops.api.vo.DataSyncTaskVO;
import io.yak.ops.api.vo.DataSyncTaskVersionVO;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.common.enums.Priority;
import io.yak.ops.common.enums.ReleaseState;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.common.enums.TimeoutFlag;
import io.yak.ops.common.enums.WorkflowExecutionStatus;
import io.yak.ops.common.enums.WorkflowExecutionTypeEnum;
import io.yak.ops.common.utils.CodeGenerateUtils;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DataSyncRecoveryPoint;
import io.yak.ops.dao.entity.DataSyncOffsetPoint;
import io.yak.ops.dao.entity.TaskDefinition;
import io.yak.ops.dao.entity.TaskDefinitionLog;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.entity.WorkflowTaskRelation;
import io.yak.ops.dao.entity.WorkflowTaskRelationLog;
import io.yak.ops.dao.model.DataSyncExecutionDailyRow;
import io.yak.ops.dao.model.DataSyncOverviewTaskRow;
import io.yak.ops.dao.model.DataSyncTaskPageRow;
import io.yak.ops.dao.model.DataSyncTaskWorkflowRow;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.DataSyncRecoveryPointDao;
import io.yak.ops.dao.repository.TaskDefinitionDao;
import io.yak.ops.dao.repository.TaskInstanceDao;
import io.yak.ops.dao.repository.WorkflowDefinitionDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.dao.repository.WorkflowTaskRelationDao;
import io.yak.ops.extract.master.transportor.DataSyncExecutionMetrics;
import io.yak.ops.extract.master.transportor.DataSyncTableMetrics;
import io.yak.ops.plugin.task.api.TaskPluginManager;
import io.yak.ops.plugin.task.api.enums.TaskExecutionStatus;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineBuilder;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.plugin.task.datasync.connector.source.SourceProvider;
import io.yak.ops.spi.enums.DbType;
import io.yak.ops.service.datasync.DataSyncExecutionReportService;
import io.yak.ops.service.datasync.model.DataSyncExecutionReportDetail;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataSyncServiceImpl extends BaseServiceImpl implements DataSyncService {

    private static final String TASK_TYPE = "DATA_SYNC";
    private static final int MAX_EXECUTION_STATE_TASK_CODES = 100;
    private static final int MAX_BATCH_DELETE_TASK_CODES = 100;
    private final ProjectService projectService;
    private final DataSourceDao dataSourceDao;
    private final TaskDefinitionDao taskDefinitionDao;
    private final TaskInstanceDao taskInstanceDao;
    private final WorkflowDefinitionDao workflowDefinitionDao;
    private final WorkflowInstanceDao workflowInstanceDao;
    private final WorkflowTaskRelationDao workflowTaskRelationDao;
    private final WorkflowDefinitionService workflowDefinitionService;
    private final WorkflowInstanceService workflowInstanceService;
    private final DataSyncExecutionReportService dataSyncExecutionReportService;
    private final DataSyncRecoveryPointDao dataSyncRecoveryPointDao;
    private final DataSyncLifecycleStrategyResolver lifecycleStrategyResolver;
    private final PipelineBuilder pipelineBuilder = new PipelineBuilder();
    private final ConnectorRegistry connectorRegistry = new ConnectorRegistry();

    @Override
    public PageInfo<DataSyncTaskVO> listTasks(User user, long projectCode,
                                              int pageNo, int pageSize, String keyword, ReleaseState status,
                                              DataSyncScope scope, DataSyncType syncType) {
        authorizeRead(user, projectCode);
        String search = keyword == null ? null : keyword.trim();
        Long taskCode = null;
        if (search != null && !search.isEmpty()) {
            try {
                taskCode = Long.valueOf(search);
            } catch (NumberFormatException ignored) {
                // Search by name when the input is not a task code.
            }
        }
        List<Long> taskCodes = null;
        if (scope != null) {
            taskCodes = taskDefinitionDao.queryDataSyncOverview(projectCode).stream()
                    .filter(task -> scope == taskScope(task.getTaskParams()))
                    .map(DataSyncOverviewTaskRow::getTaskCode)
                    .collect(Collectors.toList());
            if (taskCodes.isEmpty()) {
                return PageInfo.of(pageNo, pageSize);
            }
        }
        Integer releaseState = status == null ? null : status.getCode();
        IPage<DataSyncTaskPageRow> page = taskDefinitionDao.queryDataSyncPage(
                new Page<>(pageNo, pageSize), projectCode, TASK_TYPE, search, taskCode, releaseState, taskCodes,
                syncType == null ? null : syncType.toTaskExecuteType());
        List<DataSyncTaskVO> rows = page.getRecords().stream()
                .map(row -> toTaskVO(row, ReleaseState.getEnum(row.getWorkflowReleaseState()),
                        row.getWorkflowCode(), false))
                .collect(Collectors.toList());
        PageInfo<DataSyncTaskVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) page.getTotal());
        return result;
    }

    @Override
    public DataSyncCapabilitiesVO getCapabilities(User user, long projectCode) {
        authorizeRead(user, projectCode);
        Set<String> realtimeSources = new LinkedHashSet<>(
                connectorRegistry.supportedSourceTypes("mysql"));
        realtimeSources.addAll(connectorRegistry.supportedSourceTypes("postgres"));
        return DataSyncCapabilitiesVO.builder()
                .realtimeSourceTypes(new ArrayList<>(realtimeSources))
                .offlineSourceTypes(connectorRegistry.supportedSourceTypes("jdbc"))
                .sinkTypes(connectorRegistry.supportedSinkTypes())
                .build();
    }

    @Override
    public DataSyncConnectorOptionsVO getConnectorOptions(
            User user, long projectCode, String direction, String dbType, String connectorType) {
        authorizeRead(user, projectCode);
        if (direction == null || dbType == null || connectorType == null
                || connectorType.trim().isEmpty()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "connector options");
        }

        final DbType databaseType;
        try {
            databaseType = DbType.valueOf(dbType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "dbType");
        }

        String endpointDirection = direction.trim().toUpperCase(Locale.ROOT);
        List<ConnectorOption> options;
        List<String> customPrefixes;
        try {
            if ("SOURCE".equals(endpointDirection)) {
                SourceProvider provider = connectorRegistry.source(databaseType, connectorType.trim());
                options = provider.getOptions();
                customPrefixes = provider.getCustomOptionPrefixes();
            } else if ("SINK".equals(endpointDirection)) {
                SinkProvider provider = connectorRegistry.sink(databaseType, connectorType.trim());
                options = provider.getOptions();
                customPrefixes = provider.getCustomOptionPrefixes();
            } else {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "direction");
            }
        } catch (IllegalArgumentException error) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "connector: " + (error.getMessage() == null ? "unsupported connector" : error.getMessage()));
        }

        List<DataSyncConnectorOptionsVO.Option> optionVOs = options.stream()
                .map(option -> DataSyncConnectorOptionsVO.Option.builder()
                        .key(option.getKey())
                        .label(option.getLabel())
                        .description(option.getDescription())
                        .type(option.getType().name())
                        .defaultValue(option.getDefaultValue())
                        .min(option.getMin())
                        .max(option.getMax())
                        .suffix(option.getSuffix())
                        .placeholder(option.getPlaceholder())
                        .group(option.getGroup())
                        .groupLabel(option.getGroupLabel())
                        .required(option.isRequired())
                        .advanced(option.isAdvanced())
                        .build())
                .collect(Collectors.toList());

        return DataSyncConnectorOptionsVO.builder()
                .direction(endpointDirection)
                .dbType(databaseType.name())
                .connectorType(connectorType.trim())
                .options(optionVOs)
                .customOptionPrefixes(customPrefixes)
                .build();
    }

    @Override
    public DataSyncOverviewVO getOverview(User user, long projectCode) {
        authorizeRead(user, projectCode);
        List<DataSyncOverviewTaskRow> tasks = taskDefinitionDao.queryDataSyncOverview(projectCode);
        int online = 0;
        int offline = 0;
        int running = 0;
        int queued = 0;
        int failed = 0;
        int succeeded = 0;
        int stopped = 0;
        int paused = 0;
        int unreadable = 0;
        int[][] distribution = new int[3][2];

        for (DataSyncOverviewTaskRow task : tasks) {
            if (task.getReleaseState() == ReleaseState.ONLINE.getCode()) {
                online++;
            } else {
                offline++;
            }

            Integer state = task.getLatestWorkflowState();
            if (state != null) {
                if (state == WorkflowExecutionStatus.SERIAL_WAIT.getCode()
                        || state == WorkflowExecutionStatus.SUBMITTED_SUCCESS.getCode()
                        || state == WorkflowExecutionStatus.FAILOVER.getCode()) {
                    queued++;
                } else if (state == WorkflowExecutionStatus.RUNNING_EXECUTION.getCode()
                        || state == WorkflowExecutionStatus.READY_PAUSE.getCode()
                        || state == WorkflowExecutionStatus.READY_STOP.getCode()) {
                    running++;
                } else if (state == WorkflowExecutionStatus.FAILURE.getCode()) {
                    failed++;
                } else if (state == WorkflowExecutionStatus.SUCCESS.getCode()) {
                    succeeded++;
                } else if (state == WorkflowExecutionStatus.STOP.getCode()) {
                    stopped++;
                } else if (state == WorkflowExecutionStatus.PAUSE.getCode()) {
                    paused++;
                }
            }

            DataSyncScope scope = taskScope(task.getTaskParams());
            if (scope == null) {
                unreadable++;
                continue;
            }
            int index = scope == DataSyncScope.DATABASE ? 0
                    : scope == DataSyncScope.MULTI_TABLE ? 1 : 2;
            JsonNode definition = JSONUtils.parseObject(task.getTaskParams()).path("definition");
            String mode = definition.path("pipeline").path("execution.runtime-mode").asText("");
            distribution[index]["BATCH".equals(mode) ? 0 : 1]++;
        }

        String[] scopes = {"DATABASE", "MULTI_TABLE", "SINGLE_TABLE"};
        List<DataSyncOverviewVO.ScopeCount> types = new ArrayList<>();
        for (int index = 0; index < scopes.length; index++) {
            types.add(DataSyncOverviewVO.ScopeCount.builder()
                    .scope(scopes[index])
                    .offline(distribution[index][0])
                    .realtime(distribution[index][1])
                    .total(distribution[index][0] + distribution[index][1])
                    .build());
        }

        IPage<TaskInstance> failures = taskInstanceDao.queryByProjectAndTaskType(
                new Page<>(1, 5), projectCode, TASK_TYPE, null,
                new int[]{TaskExecutionStatus.FAILURE.getCode()}, null);
        List<DataSyncOverviewVO.RecentFailure> recentFailures = failures.getRecords().stream()
                .map(instance -> DataSyncOverviewVO.RecentFailure.builder()
                        .instanceId(String.valueOf(instance.getId()))
                        .taskId(String.valueOf(instance.getTaskCode()))
                        .taskName(instance.getName())
                        .failedAt(instance.getEndTime() == null
                                ? instance.getStartTime()
                                : instance.getEndTime())
                        .build())
                .collect(Collectors.toList());

        return DataSyncOverviewVO.builder()
                .dataSourceCount(dataSourceDao.countByProjectCode(projectCode))
                .taskCount(tasks.size())
                .onlineCount(online)
                .offlineCount(offline)
                .runningCount(running)
                .queuedCount(queued)
                .failedCount(failed)
                .succeededCount(succeeded)
                .stoppedCount(stopped)
                .pausedCount(paused)
                .unreadableCount(unreadable)
                .taskTypes(types)
                .recentFailures(recentFailures)
                .build();
    }

    private static DataSyncScope taskScope(String taskParams) {
        try {
            JsonNode parameters = JSONUtils.parseObject(taskParams);
            JsonNode explicitScope = parameters.path("scope");
            if (explicitScope.isTextual()) {
                return DataSyncScope.valueOf(explicitScope.asText());
            }
            JsonNode definition = parameters.path("definition");
            String mode = definition.path("pipeline").path("execution.runtime-mode").asText("");
            String tables = definition.path("source").path("tables").asText("");
            String[] sources = Arrays.stream(tables.split(","))
                    .map(String::trim).filter(value -> !value.isEmpty()).toArray(String[]::new);
            if (sources.length == 0 || (!"BATCH".equals(mode) && !"STREAMING".equals(mode))) {
                return null;
            }
            if (sources.length > 1) {
                return DataSyncScope.MULTI_TABLE;
            }
            return sources[0].endsWith(".\\.*") ? DataSyncScope.DATABASE : DataSyncScope.SINGLE_TABLE;
        } catch (RuntimeException error) {
            return null;
        }
    }

    @Override
    public DataSyncExecutionStatsVO getExecutionStats(User user, long projectCode,
                                                      LocalDate startDate, LocalDate endDate) {
        authorizeRead(user, projectCode);
        if (startDate == null || endDate == null || startDate.isAfter(endDate)
                || endDate.isAfter(LocalDate.now()) || ChronoUnit.DAYS.between(startDate, endDate) > 89) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "dateRange");
        }

        ZoneId zone = ZoneId.systemDefault();
        Date startTime = Date.from(startDate.atStartOfDay(zone).toInstant());
        Date endTime = Date.from(endDate.plusDays(1).atStartOfDay(zone).toInstant());
        Map<String, DataSyncExecutionStatsVO.Daily> days = new LinkedHashMap<>();
        for (DataSyncExecutionDailyRow row : taskInstanceDao.queryDataSyncDailyExecution(
                projectCode, startTime, endTime)) {
            if (row.getBucketDate() == null || row.getExecuteType() == null || row.getState() == null) {
                continue;
            }
            String type = row.getExecuteType() == TaskExecuteType.BATCH.getCode() ? "OFFLINE"
                    : row.getExecuteType() == TaskExecuteType.STREAM.getCode() ? "REALTIME" : "UNKNOWN";
            String key = row.getBucketDate() + ":" + type;
            DataSyncExecutionStatsVO.Daily daily = days.computeIfAbsent(key,
                    ignored -> DataSyncExecutionStatsVO.Daily.builder()
                            .date(row.getBucketDate())
                            .syncType(type)
                            .build());
            long count = row.getInstanceCount();
            daily.setExecutionCount(daily.getExecutionCount() + count);
            TaskExecutionStatus state = TaskExecutionStatus.of(row.getState());
            switch (state) {
                case SUCCESS:
                case FORCED_SUCCESS:
                    daily.setSucceededCount(daily.getSucceededCount() + count);
                    break;
                case FAILURE:
                case NEED_FAULT_TOLERANCE:
                    daily.setFailedCount(daily.getFailedCount() + count);
                    break;
                case KILL:
                    daily.setStoppedCount(daily.getStoppedCount() + count);
                    break;
                case RUNNING_EXECUTION:
                    daily.setRunningCount(daily.getRunningCount() + count);
                    break;
                case PAUSE:
                    daily.setPausedCount(daily.getPausedCount() + count);
                    break;
                default:
                    daily.setQueuedCount(daily.getQueuedCount() + count);
                    break;
            }
        }
        List<DataSyncExecutionStatsVO.Daily> rows = new ArrayList<>(days.values());
        rows.sort(Comparator.comparing(DataSyncExecutionStatsVO.Daily::getDate)
                .thenComparing(DataSyncExecutionStatsVO.Daily::getSyncType));
        return DataSyncExecutionStatsVO.builder()
                .startDate(startDate.toString())
                .endDate(endDate.toString())
                .days(rows)
                .build();
    }

    @Override
    public DataSyncTaskVO getTask(User user, long projectCode, long taskCode) {
        authorizeRead(user, projectCode);
        TaskDefinition definition = requireTask(projectCode, taskCode, true);
        return toTaskVO(definition, requireWorkflow(projectCode, taskCode, true));
    }

    @Override
    public String preview(User user, long projectCode, DataSyncTaskRequest request) {
        authorizeWrite(user, projectCode);
        DataSource[] dataSources = validate(request.getName(), request.getParameters(), projectCode);
        return pipelineBuilder.preview(
                request.getParameters().path("definition"),
                toDataSourceParameters(dataSources[0]),
                toDataSourceParameters(dataSources[1]));
    }

    @Override
    @Transactional
    public DataSyncTaskVO createTask(User user, long projectCode, DataSyncTaskRequest request) {
        authorizeWrite(user, projectCode);
        validate(request.getName(), request.getParameters(), projectCode);
        long taskCode = CodeGenerateUtils.genCode();
        TaskDefinitionLog task = newTask(taskCode, user, projectCode, request);
        WorkflowTaskRelationLog relation = newRelation(taskCode, Constants.VERSION_FIRST, task.getName());
        WorkflowDefinition workflow = workflowDefinitionService.createWorkflowDefinition(
                user, projectCode, "data_sync_" + taskCode, request.getRemark() == null ? "" : request.getRemark(),
                "[]", "[]", 0, JSONUtils.toJsonString(Collections.singletonList(relation)),
                JSONUtils.toJsonString(Collections.singletonList(task)), "{}",
                WorkflowExecutionTypeEnum.SERIAL_DISCARD);
        return toTaskVO(requireTask(projectCode, taskCode), workflow);
    }

    @Override
    @Transactional
    public DataSyncTaskVO updateTask(User user, long projectCode, long taskCode, DataSyncTaskRequest request) {
        authorizeWrite(user, projectCode);
        WorkflowDefinition workflow = requireWorkflow(projectCode, taskCode);
        TaskDefinition original = requireTask(projectCode, taskCode);
        if (workflow.getReleaseState() == ReleaseState.ONLINE) {
            throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT, workflow.getCode());
        }
        ensureStopped(workflow.getCode());
        if (request.getExpectedRevision() == null || request.getExpectedRevision() != original.getVersion()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "expectedRevision");
        }
        JsonNode parameters = request.getParameters() == null
                ? JSONUtils.parseObject(original.getTaskParams())
                : request.getParameters();
        validate(request.getName(), parameters, projectCode);
        DataSyncTaskRequest effective = new DataSyncTaskRequest();
        effective.setName(request.getName());
        effective.setRemark(request.getRemark());
        effective.setParameters(parameters);
        TaskDefinitionLog updated = newTask(taskCode, user, projectCode, effective);
        updated.setVersion(original.getVersion());
        if (Objects.equals(original.getName(), updated.getName())
                && Objects.equals(original.getDescription(), updated.getDescription())
                && Objects.equals(JSONUtils.parseObject(original.getTaskParams()), parameters)) {
            return getTask(user, projectCode, taskCode);
        }
        if (!taskDefinitionDao.compareAndSetDataSyncRevision(projectCode, taskCode, original.getVersion())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "expectedRevision");
        }
        WorkflowTaskRelationLog relation = newRelation(taskCode, original.getVersion(), updated.getName());
        workflowDefinitionService.updateWorkflowDefinition(user, projectCode, workflow.getName(),
                workflow.getCode(), request.getRemark() == null ? "" : request.getRemark(),
                "[]", "[]", 0, JSONUtils.toJsonString(Collections.singletonList(relation)),
                JSONUtils.toJsonString(Collections.singletonList(updated)), WorkflowExecutionTypeEnum.SERIAL_DISCARD);
        if (isPostgresSourceChanged(original, parameters)) {
            releasePostgresReplicationSlot(original, workflow, projectCode);
        }
        return getTask(user, projectCode, taskCode);
    }

    @Override
    @Transactional
    public DataSyncTaskVO publish(User user, long projectCode, long taskCode, DataSyncPublishRequest request) {
        authorizeWrite(user, projectCode);
        TaskDefinition definition = requireTask(projectCode, taskCode);
        if (request == null || request.getVersion() == null || request.getExpectedRevision() == null
                || request.getVersion() != definition.getVersion()
                || request.getExpectedRevision() != definition.getVersion()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "version");
        }
        validate(definition.getName(), JSONUtils.parseObject(definition.getTaskParams()), projectCode);
        WorkflowDefinition workflow = requireWorkflow(projectCode, taskCode);
        workflowDefinitionService.onlineWorkflowDefinition(user, projectCode, workflow.getCode());
        return getTask(user, projectCode, taskCode);
    }

    @Override
    @Transactional
    public DataSyncTaskVO unpublish(User user, long projectCode, long taskCode) {
        authorizeWrite(user, projectCode);
        // Serialize unpublish with instance actions, which lock the same task definition
        // before checking its release state and starting a replacement execution.
        TaskDefinition definition = taskDefinitionDao.queryByCodeForUpdate(taskCode);
        if (definition == null || definition.getProjectCode() != projectCode
                || !TASK_TYPE.equals(definition.getTaskType()) || definition.getFlag() == Flag.NO) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, taskCode);
        }
        WorkflowDefinition workflow = requireWorkflow(projectCode, taskCode);
        ensureStopped(workflow.getCode());
        workflowDefinitionService.offlineWorkflowDefinition(user, projectCode, workflow.getCode());
        return getTask(user, projectCode, taskCode);
    }

    @Override
    @Transactional
    public void deleteTask(User user, long projectCode, long taskCode) {
        authorizeWrite(user, projectCode);
        WorkflowDefinition workflow = requireWorkflow(projectCode, taskCode);
        ensureStopped(workflow.getCode());
        if (workflow.getReleaseState() == ReleaseState.ONLINE) {
            throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT, workflow.getCode());
        }
        TaskDefinition definition = requireTask(projectCode, taskCode);
        releasePostgresReplicationSlot(definition, workflow, projectCode);
        archiveTask(definition, workflow);
    }

    @Override
    @Transactional
    public void deleteTasks(User user, long projectCode, String taskCodes) {
        authorizeWrite(user, projectCode);
        if (taskCodes == null || taskCodes.trim().isEmpty()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "taskCodes");
        }

        List<Long> parsedTaskCodes;
        try {
            parsedTaskCodes = Arrays.stream(taskCodes.split(",", -1))
                    .map(String::trim)
                    .map(Long::valueOf)
                    .collect(Collectors.toList());
        } catch (NumberFormatException error) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "taskCodes");
        }
        if (parsedTaskCodes.isEmpty() || parsedTaskCodes.size() > MAX_BATCH_DELETE_TASK_CODES
                || parsedTaskCodes.stream().anyMatch(code -> code <= 0)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "taskCodes");
        }

        List<Long> uniqueTaskCodes = new ArrayList<>(new LinkedHashSet<>(parsedTaskCodes));
        List<TaskDefinition> definitions = new ArrayList<>(uniqueTaskCodes.size());
        List<WorkflowDefinition> workflows = new ArrayList<>(uniqueTaskCodes.size());

        // Validate every task before changing any definition, so the batch is all-or-nothing.
        for (Long taskCode : uniqueTaskCodes) {
            WorkflowDefinition workflow = requireWorkflow(projectCode, taskCode);
            ensureStopped(workflow.getCode());
            if (workflow.getReleaseState() == ReleaseState.ONLINE) {
                throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT, workflow.getCode());
            }
            definitions.add(requireTask(projectCode, taskCode));
            workflows.add(workflow);
        }

        for (int i = 0; i < definitions.size(); i++) {
            releasePostgresReplicationSlot(definitions.get(i), workflows.get(i), projectCode);
            archiveTask(definitions.get(i), workflows.get(i));
        }

        log.info("Batch deleted {} data sync tasks, projectCode: {}", uniqueTaskCodes.size(), projectCode);
    }

    private void releasePostgresReplicationSlot(
            TaskDefinition definition, WorkflowDefinition workflow, long projectCode) {
        try {
            JsonNode source = JSONUtils.parseObject(definition.getTaskParams())
                    .path("definition").path("source");
            if (!"postgres".equalsIgnoreCase(source.path("type").asText())) {
                return;
            }
            int datasourceId = Integer.parseInt(source.path("datasource-id").asText());
            DataSource dataSource = dataSourceDao.queryByIdAndProjectCode(datasourceId, projectCode);
            if (dataSource == null) {
                log.warn("Cannot release PostgreSQL replication slot because datasource is unavailable, "
                                + "taskCode={}, datasourceId={}",
                        definition.getCode(), datasourceId);
                return;
            }
            DataSourceParameters parameters = toDataSourceParameters(dataSource);
            connectorRegistry.source(dataSource.getType(), "postgres")
                    .releaseResources(parameters, workflow.getCode(), sourceDatabase(source));
        } catch (RuntimeException exception) {
            // Archiving the task must not be blocked by an unavailable PostgreSQL server.
            // The stable slot name is logged so an administrator can remove it manually if needed.
            log.warn("Could not release PostgreSQL replication slot for archived DATA_SYNC task, "
                            + "taskCode={}, workflowCode={}",
                    definition.getCode(), workflow.getCode(), exception);
        }
    }

    private static boolean isPostgresSourceChanged(
            TaskDefinition original, JsonNode updatedParameters) {
        JsonNode originalSource = JSONUtils.parseObject(original.getTaskParams())
                .path("definition").path("source");
        if (!"postgres".equalsIgnoreCase(originalSource.path("type").asText())) {
            return false;
        }
        JsonNode updatedSource = updatedParameters == null
                ? null
                : updatedParameters.path("definition").path("source");
        return updatedSource == null
                || !"postgres".equalsIgnoreCase(updatedSource.path("type").asText())
                || !originalSource.path("datasource-id").asText()
                        .equals(updatedSource.path("datasource-id").asText())
                || !sourceDatabase(originalSource).equals(sourceDatabase(updatedSource));
    }

    private static String sourceDatabase(JsonNode source) {
        String tables = source == null ? "" : source.path("tables").asText();
        int comma = tables.indexOf(',');
        if (comma >= 0) {
            tables = tables.substring(0, comma);
        }
        int separator = tables.indexOf('.');
        return separator > 0 ? tables.substring(0, separator) : "";
    }

    private void archiveTask(TaskDefinition definition, WorkflowDefinition workflow) {
        workflowInstanceService.deleteWorkflowInstanceByWorkflowDefinitionCode(workflow.getCode());
        definition.setFlag(Flag.NO);
        workflow.setFlag(Flag.NO);
        if (!taskDefinitionDao.updateById(definition)) {
            throw new ServiceException(Status.UPDATE_TASK_DEFINITION_ERROR);
        }
        if (!workflowDefinitionDao.updateById(workflow)) {
            throw new ServiceException(Status.UPDATE_WORKFLOW_DEFINITION_ERROR);
        }
    }

    @Override
    public DataSyncTaskVersionVO getVersion(User user, long projectCode, long taskCode, int version) {
        authorizeRead(user, projectCode);
        requireTask(projectCode, taskCode, true);
        TaskDefinition historical = taskDefinitionDao.findTaskDefinition(taskCode, version);
        if (historical == null) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, taskCode);
        }
        return toTaskVersionVO(historical);
    }

    private static DataSyncTaskVersionVO toTaskVersionSummary(TaskDefinition definition) {
        return DataSyncTaskVersionVO.builder()
                .definitionId(String.valueOf(definition.getCode()))
                .version(definition.getVersion())
                .createBy(String.valueOf(definition.getUserId()))
                .createTime(definition.getCreateTime())
                .build();
    }

    private static DataSyncTaskVersionVO toTaskVersionVO(TaskDefinition definition) {
        DataSyncTaskVersionVO result = toTaskVersionSummary(definition);
        result.setParameters(JSONUtils.parseObject(definition.getTaskParams()));
        return result;
    }

    @Override
    public PageInfo<DataSyncInstanceVO> listInstances(
                                                      User user, long projectCode, int pageNo, int pageSize,
                                                      Long taskCode, TaskExecutionStatus status,
                                                      DataSyncType syncType) {
        authorizeRead(user, projectCode);
        if (taskCode != null) {
            requireTask(projectCode, taskCode, true);
        }
        IPage<TaskInstance> instances = taskInstanceDao.queryByProjectAndTaskType(
                new Page<>(pageNo, pageSize), projectCode, TASK_TYPE, taskCode,
                status == null ? null : new int[]{status.getCode()},
                syncType == null ? null : syncType.toTaskExecuteType());
        List<DataSyncInstanceVO> rows = toInstanceVOs(instances.getRecords());
        PageInfo<DataSyncInstanceVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) instances.getTotal());
        return result;
    }

    @Override
    public List<DataSyncInstanceVO> latestInstances(User user, long projectCode,
                                                    List<Long> taskCodes, boolean activeOnly) {
        authorizeRead(user, projectCode);
        if (taskCodes == null || taskCodes.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> requested = new HashSet<>(taskCodes);
        if (requested.contains(null)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "taskCodes");
        }
        List<TaskDefinition> definitions = taskDefinitionDao.queryByCodes(requested);
        if (definitions.size() != requested.size() || definitions.stream()
                .anyMatch(definition -> definition.getProjectCode() != projectCode
                        || !TASK_TYPE.equals(definition.getTaskType()))) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        int[] states = activeOnly ? new int[]{
                TaskExecutionStatus.SUBMITTED_SUCCESS.getCode(),
                TaskExecutionStatus.DISPATCH.getCode(),
                TaskExecutionStatus.RUNNING_EXECUTION.getCode(),
                TaskExecutionStatus.DELAY_EXECUTION.getCode()} : null;
        return toInstanceVOs(taskInstanceDao.queryLatestByTaskCodes(
                projectCode, TASK_TYPE, new ArrayList<>(requested), states));
    }

    @Override
    public List<DataSyncTaskExecutionStateVO> latestExecutionStates(User user, long projectCode,
                                                                    List<Long> taskCodes) {
        authorizeRead(user, projectCode);
        if (taskCodes == null || taskCodes.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> requested = new LinkedHashSet<>(taskCodes);
        if (requested.contains(null) || requested.size() > MAX_EXECUTION_STATE_TASK_CODES) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "taskCodes");
        }
        List<Long> requestedCodes = new ArrayList<>(requested);

        // Resolve and validate the task-to-workflow relationship in one project-scoped query.
        List<DataSyncTaskWorkflowRow> mappings =
                taskDefinitionDao.queryDataSyncWorkflowCodes(projectCode, TASK_TYPE, requestedCodes);
        Map<Long, Long> workflowCodeByTask = new LinkedHashMap<>();
        for (DataSyncTaskWorkflowRow mapping : mappings) {
            if (mapping == null || mapping.getTaskCode() == null || mapping.getWorkflowCode() == null
                    || !requested.contains(mapping.getTaskCode())
                    || workflowCodeByTask.putIfAbsent(mapping.getTaskCode(), mapping.getWorkflowCode()) != null) {
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
        }
        if (workflowCodeByTask.size() != requested.size()) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }

        List<Long> workflowCodes = new ArrayList<>(new LinkedHashSet<>(workflowCodeByTask.values()));
        List<TaskInstance> latestTaskInstances = taskInstanceDao.queryLatestByTaskCodes(
                projectCode, TASK_TYPE, requestedCodes, null);

        // Reuse the batch projection so every instance receives its actual Workflow and
        // RecoveryPoint metadata. This keeps the list endpoint aligned with instance detail
        // without introducing per-row queries.
        Map<Long, DataSyncInstanceVO> taskInstancesByCode = toInstanceVOs(latestTaskInstances).stream()
                .collect(Collectors.toMap(
                        instance -> Long.valueOf(instance.getDefinitionId()),
                        Function.identity()));

        List<WorkflowInstance> latestWorkflows =
                workflowInstanceDao.queryLatestByWorkflowDefinitionCodes(projectCode, workflowCodes);
        Map<Long, WorkflowInstance> latestWorkflowByCode = latestWorkflows.stream()
                .collect(Collectors.toMap(
                        WorkflowInstance::getWorkflowDefinitionCode,
                        Function.identity()));
        Map<Long, DataSyncTaskExecutionStateVO.WorkflowState> workflowsByCode = latestWorkflows.stream()
                .collect(Collectors.toMap(
                        WorkflowInstance::getWorkflowDefinitionCode,
                        workflow -> DataSyncTaskExecutionStateVO.WorkflowState.builder()
                                .id(workflow.getId())
                                .workflowDefinitionCode(workflow.getWorkflowDefinitionCode())
                                .state(workflow.getState())
                                .startTime(workflow.getStartTime())
                                .endTime(workflow.getEndTime())
                                .build()));

        List<DataSyncTaskExecutionStateVO> result = new ArrayList<>(requestedCodes.size());
        for (Long taskCode : requestedCodes) {
            Long workflowCode = workflowCodeByTask.get(taskCode);
            DataSyncInstanceVO taskInstance = taskInstancesByCode.get(taskCode);
            WorkflowInstance latestWorkflow = latestWorkflowByCode.get(workflowCode);

            // A newer workflow may have been submitted before its TaskInstance exists.
            // Never expose operations from the previous execution in that transition window.
            if (taskInstance != null
                    && (latestWorkflow == null
                            || !Objects.equals(taskInstance.getWorkflowInstanceId(), latestWorkflow.getId()))) {
                taskInstance.setAvailableActions(Collections.emptyList());
            }

            result.add(DataSyncTaskExecutionStateVO.builder()
                    .taskCode(String.valueOf(taskCode))
                    .workflow(workflowsByCode.get(workflowCode))
                    .taskInstance(taskInstance)
                    .build());
        }
        return result;
    }

    @Override
    public DataSyncInstanceVO getInstance(User user, long projectCode, int instanceId) {
        TaskInstance instance = requireInstance(user, projectCode, instanceId);
        return toInstanceVOs(Collections.singletonList(instance)).get(0);
    }


    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSyncInstanceActionResultVO performInstanceAction(
            User user, long projectCode, int instanceId, DataSyncInstanceAction action) {
        return performInstanceAction(user, projectCode, instanceId, action, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSyncInstanceActionResultVO performInstanceAction(
            User user, long projectCode, int instanceId, DataSyncInstanceAction action, boolean savepoint) {
        authorizeWrite(user, projectCode);
        if (action == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "action");
        }

        TaskInstance instance = taskInstanceDao.queryByIdForUpdate(instanceId);
        if (instance == null || instance.getProjectCode() != projectCode || !TASK_TYPE.equals(instance.getTaskType())
                ) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        TaskDefinition lockedDefinition = taskDefinitionDao.queryByCodeForUpdate(instance.getTaskCode());
        if (lockedDefinition == null || lockedDefinition.getProjectCode() != projectCode
                || !TASK_TYPE.equals(lockedDefinition.getTaskType())) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        WorkflowInstance workflow = instance.getWorkflowInstanceId() > 0
                ? workflowInstanceDao.queryById(instance.getWorkflowInstanceId())
                : null;
        WorkflowDefinition taskWorkflow = workflow == null ? null
                : workflowDefinitionDao.queryByCode(workflow.getWorkflowDefinitionCode()).orElse(null);
        ReleaseState taskReleaseState = lockedDefinition.getFlag() != Flag.YES
                || taskWorkflow == null
                || taskWorkflow.getFlag() != Flag.YES
                || taskWorkflow.getProjectCode() != projectCode
                || !("data_sync_" + lockedDefinition.getCode()).equals(taskWorkflow.getName())
                ? null
                : taskWorkflow.getReleaseState();
        DataSyncRecoveryPoint recoveryPoint = instance.getTaskExecuteType() == TaskExecuteType.STREAM
                ? dataSyncRecoveryPointDao.queryByTaskInstanceId(instanceId)
                : null;
        boolean recoveryPointAvailable = hasUsableRecoveryPoint(recoveryPoint);

        List<DataSyncInstanceAction> availableActions = DataSyncInstanceActionPolicy.availableActions(
                instance, workflow, taskReleaseState, recoveryPointAvailable);
        if (!availableActions.contains(action)) {
            String message = action != DataSyncInstanceAction.STOP && taskReleaseState != ReleaseState.ONLINE
                    ? "任务已下线，不能执行恢复或重新运行操作，请先上线"
                    : "当前实例状态不允许执行操作：" + action;
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, message);
        }

        Integer newWorkflowInstanceId = lifecycleStrategyResolver
                .resolve(instance.getTaskExecuteType())
                .execute(
                        DataSyncLifecycleContext.builder()
                                .user(user)
                                .projectCode(projectCode)
                                .taskInstance(instance)
                                .workflowInstance(workflow)
                                .recoveryPoint(recoveryPoint)
                                .savepointEnabled(savepoint)
                                .build(),
                        action);

        return DataSyncInstanceActionResultVO.builder()
                .action(action)
                .sourceInstanceId(instanceId)
                .newWorkflowInstanceId(newWorkflowInstanceId)
                .build();
    }


    @Override
    public DataSyncExecutionReportVO getInstanceReport(User user, long projectCode, int instanceId) {
        requireInstance(user, projectCode, instanceId);
        DataSyncExecutionReportDetail report = dataSyncExecutionReportService.getLatestReport(instanceId);
        return toExecutionReportVO(report);
    }

    private static DataSyncExecutionReportVO toExecutionReportVO(DataSyncExecutionReportDetail report) {
        if (report == null) {
            return null;
        }
        List<DataSyncTableReportVO> tables = report.getTables() == null
                ? Collections.emptyList()
                : report.getTables().stream().map(DataSyncServiceImpl::toTableReportVO)
                        .collect(Collectors.toList());
        return DataSyncExecutionReportVO.builder()
                .executionId(report.getExecutionId())
                .jobId(report.getJobId())
                .deploymentMode(report.getDeploymentMode())
                .clusterId(report.getClusterId())
                .executionState(report.getExecutionState())
                .metricsState(report.getMetricsState())
                .latestSequence(report.getLatestSequence())
                .finalSequence(report.getFinalSequence())
                .latestCollectedAt(report.getLatestCollectedAt())
                .finalCollectedAt(report.getFinalCollectedAt())
                .finalized(report.isFinalized())
                .metricsError(report.getMetricsError())
                .latestSnapshot(toMetricsSnapshotVO(report.getLatestSnapshot()))
                .finalSnapshot(toMetricsSnapshotVO(report.getFinalSnapshot()))
                .tables(tables)
                .offsetPoints(toOffsetPointVO(report.getOffsetPoints()))
                .build();
    }

    private static List<DataSyncOffsetPointVO> toOffsetPointVO(List<DataSyncOffsetPoint> points) {
        if (points == null || points.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, BigDecimal> initialPositions = new LinkedHashMap<>();
        List<DataSyncOffsetPointVO> result = new ArrayList<>(points.size());
        for (DataSyncOffsetPoint point : points) {
            if (point == null || point.getPositionValue() == null) {
                continue;
            }
            String sourceKey = point.getSourceKey() == null ? "default" : point.getSourceKey();
            BigDecimal initial = initialPositions.computeIfAbsent(sourceKey, key -> point.getPositionValue());
            BigDecimal position = point.getPositionValue();
            result.add(DataSyncOffsetPointVO.builder()
                    .sourceKey(sourceKey)
                    .offsetType(point.getOffsetType())
                    .displayValue(point.getDisplayValue())
                    .positionValue(position.toPlainString())
                    .positionDelta(position.subtract(initial).toPlainString())
                    .unit(point.getPositionUnit())
                    .sequence(point.getSequence())
                    .collectedAt(point.getCollectedAt())
                    .build());
        }
        return result;
    }

    private static DataSyncMetricsSnapshotVO toMetricsSnapshotVO(DataSyncExecutionMetrics metrics) {
        if (metrics == null) {
            return null;
        }
        return DataSyncMetricsSnapshotVO.builder()
                .readRecords(metrics.getReadRecords())
                .snapshotRecords(metrics.getSnapshotRecords())
                .incrementalRecords(metrics.getIncrementalRecords())
                .insertRecords(metrics.getInsertRecords())
                .updateRecords(metrics.getUpdateRecords())
                .deleteRecords(metrics.getDeleteRecords())
                .committedRecords(metrics.getCommittedRecords())
                .ddlEvents(metrics.getDdlEvents())
                .errorRecords(metrics.getErrorRecords())
                .build();
    }

    private static DataSyncTableReportVO toTableReportVO(DataSyncTableMetrics metrics) {
        return DataSyncTableReportVO.builder()
                .sourceTable(metrics.getSourceTable())
                .sinkTable(metrics.getSinkTable())
                .metricsState(metrics.getMetricsState())
                .readRecords(metrics.getReadRecords())
                .snapshotRecords(metrics.getSnapshotRecords())
                .incrementalRecords(metrics.getIncrementalRecords())
                .insertRecords(metrics.getInsertRecords())
                .updateRecords(metrics.getUpdateRecords())
                .deleteRecords(metrics.getDeleteRecords())
                .committedRecords(metrics.getCommittedRecords())
                .ddlEvents(metrics.getDdlEvents())
                .build();
    }

    @Override
    public DataSyncDefinitionVO getInstanceDefinition(User user, long projectCode, int instanceId) {
        TaskInstance instance = requireInstance(user, projectCode, instanceId);
        TaskDefinition definition = taskDefinitionDao.findTaskDefinition(
                instance.getTaskCode(), instance.getTaskDefinitionVersion());
        if (definition == null) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, instance.getTaskCode());
        }
        return new DataSyncDefinitionVO(String.valueOf(definition.getCode()), definition.getVersion(),
                definition.getName(), definition.getTaskType(),
                JSONUtils.parseObject(definition.getTaskParams()));
    }

    private void authorizeRead(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
    }

    private void authorizeWrite(User user, long projectCode) {
        projectService.checkHasProjectWritePermissionThrowException(user, projectCode);
    }

    private TaskDefinition requireTask(long projectCode, long taskCode) {
        return requireTask(projectCode, taskCode, false);
    }

    private TaskDefinition requireTask(long projectCode, long taskCode, boolean includeArchived) {
        TaskDefinition task = taskDefinitionDao.queryByCode(taskCode);
        if (task == null || task.getProjectCode() != projectCode || !TASK_TYPE.equals(task.getTaskType())
                || (!includeArchived && task.getFlag() == Flag.NO)) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, taskCode);
        }
        return task;
    }

    private WorkflowDefinition findWorkflow(long projectCode, long taskCode, boolean includeArchived) {
        WorkflowDefinition result = null;
        for (WorkflowTaskRelation relation : workflowTaskRelationDao.queryByTaskCode(taskCode)) {
            if (relation.getProjectCode() != projectCode || relation.getPreTaskCode() != 0
                    || relation.getPostTaskCode() != taskCode) {
                continue;
            }
            WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(
                    relation.getWorkflowDefinitionCode()).orElse(null);
            if (workflow == null || workflow.getProjectCode() != projectCode
                    || (!includeArchived && workflow.getFlag() == Flag.NO)
                    || !("data_sync_" + taskCode).equals(workflow.getName())) {
                continue;
            }
            List<WorkflowTaskRelation> relations =
                    workflowTaskRelationDao.queryByWorkflowDefinitionCode(workflow.getCode());
            if (relations.size() != 1 || relations.get(0).getPostTaskCode() != taskCode) {
                continue;
            }
            if (result != null && result.getCode() != workflow.getCode()) {
                throw new ServiceException(Status.WORKFLOW_TASK_RELATION_NOT_EXIST, taskCode);
            }
            result = workflow;
        }
        return result;
    }

    private WorkflowDefinition requireWorkflow(long projectCode, long taskCode) {
        return requireWorkflow(projectCode, taskCode, false);
    }

    private WorkflowDefinition requireWorkflow(long projectCode, long taskCode, boolean includeArchived) {
        WorkflowDefinition workflow = findWorkflow(projectCode, taskCode, includeArchived);
        if (workflow == null) {
            throw new ServiceException(Status.WORKFLOW_TASK_RELATION_NOT_EXIST, taskCode);
        }
        return workflow;
    }

    private void ensureStopped(long workflowCode) {
        if (!workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(
                workflowCode, WorkflowExecutionStatus.NOT_TERMINAL_STATES).isEmpty()) {
            throw new ServiceException(Status.WORKFLOW_INSTANCE_EXIST, workflowCode);
        }
    }

    private TaskInstance requireInstance(User user, long projectCode, int instanceId) {
        authorizeRead(user, projectCode);
        TaskInstance instance = taskInstanceDao.queryById(instanceId);
        if (instance == null || !Objects.equals(instance.getProjectCode(), projectCode)
                || !TASK_TYPE.equals(instance.getTaskType())) {
            throw new ServiceException(Status.TASK_INSTANCE_NOT_EXISTS, instanceId);
        }
        return instance;
    }

    private static DataSyncTaskVO toTaskVO(TaskDefinition task, WorkflowDefinition workflow) {
        return toTaskVO(task, workflow.getReleaseState(), workflow.getCode(),
                task.getFlag() == Flag.NO || workflow.getFlag() == Flag.NO);
    }

    private static DataSyncTaskVO toTaskVO(TaskDefinition task, ReleaseState status, long workflowCode,
                                           boolean archived) {
        boolean published = status == ReleaseState.ONLINE;
        return DataSyncTaskVO.builder()
                .id(String.valueOf(task.getCode()))
                .name(task.getName())
                .taskType(TASK_TYPE)
                .status(status)
                .workflowCode(String.valueOf(workflowCode))
                .archived(archived)
                .definitionVersion(task.getVersion())
                .revision(task.getVersion())
                .publishedVersion(published ? task.getVersion() : null)
                .parameters(JSONUtils.parseObject(task.getTaskParams()))
                .remark(task.getDescription())
                .createTime(task.getCreateTime())
                .updateTime(task.getUpdateTime())
                .updateBy(String.valueOf(task.getUserId()))
                .build();
    }

    private List<DataSyncInstanceVO> toInstanceVOs(List<TaskInstance> instances) {
        Set<Integer> workflowIds = instances.stream()
                .map(TaskInstance::getWorkflowInstanceId)
                .filter(id -> id > 0)
                .collect(Collectors.toSet());
        Map<Integer, WorkflowInstance> workflows = workflowIds.isEmpty() ? Collections.emptyMap()
                : workflowInstanceDao.queryByIds(workflowIds).stream()
                        .collect(Collectors.toMap(WorkflowInstance::getId, Function.identity()));
        Set<Long> workflowDefinitionCodes = workflows.values().stream()
                .map(WorkflowInstance::getWorkflowDefinitionCode)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, WorkflowDefinition> workflowDefinitions = workflowDefinitionCodes.isEmpty()
                ? Collections.emptyMap()
                : workflowDefinitionDao.queryByCodes(workflowDefinitionCodes).stream()
                        .collect(Collectors.toMap(WorkflowDefinition::getCode, Function.identity()));

        List<Integer> instanceIds = instances.stream()
                .map(TaskInstance::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        Map<Integer, DataSyncRecoveryPoint> recoveryPoints = new java.util.HashMap<>();
        if (!instanceIds.isEmpty()) {
            dataSyncRecoveryPointDao.queryByTaskInstanceIds(instanceIds).forEach(point -> {
                DataSyncRecoveryPoint existing = recoveryPoints.get(point.getTaskInstanceId());
                if (existing == null
                        || (hasUsableRecoveryPoint(point) && !hasUsableRecoveryPoint(existing))) {
                    recoveryPoints.put(point.getTaskInstanceId(), point);
                }
            });
        }
        Map<Integer, String> executionReports = dataSyncExecutionReportService
                .getLatestExecutionReports(instanceIds);
        if (executionReports == null) {
            executionReports = Collections.emptyMap();
        }
        final Map<Integer, String> executionReportByInstance = executionReports;

        return instances.stream()
                .map(instance -> {
                    WorkflowInstance workflow = workflows.get(instance.getWorkflowInstanceId());
                    WorkflowDefinition taskWorkflow = workflow == null
                            ? null : workflowDefinitions.get(workflow.getWorkflowDefinitionCode());
                    if (taskWorkflow != null
                            && (taskWorkflow.getProjectCode() != instance.getProjectCode()
                                    || taskWorkflow.getFlag() != Flag.YES
                                    || !("data_sync_" + instance.getTaskCode()).equals(taskWorkflow.getName()))) {
                        taskWorkflow = null;
                    }
                    return toInstanceVO(
                            instance,
                            workflow,
                            taskWorkflow,
                            recoveryPoints.get(instance.getId()),
                            executionReportByInstance.get(instance.getId()));
                })
                .collect(Collectors.toList());
    }

    private DataSyncInstanceVO toInstanceVO(
            TaskInstance instance,
            WorkflowInstance workflow,
            WorkflowDefinition taskWorkflow,
            DataSyncRecoveryPoint recoveryPoint,
            String executionReport) {
        boolean stream = instance.getTaskExecuteType() == TaskExecuteType.STREAM;
        boolean recoveryRequired = stream && (instance.getState() == TaskExecutionStatus.KILL
                || instance.getState() == TaskExecutionStatus.PAUSE
                || instance.getState() == TaskExecutionStatus.FAILURE
                || instance.getState() == TaskExecutionStatus.NEED_FAULT_TOLERANCE);
        ReleaseState taskReleaseState = taskWorkflow == null ? null : taskWorkflow.getReleaseState();
        List<DataSyncInstanceAction> availableActions = DataSyncInstanceActionPolicy.availableActions(
                instance, workflow, taskReleaseState, hasUsableRecoveryPoint(recoveryPoint));
        return DataSyncInstanceVO.builder()
                .id(String.valueOf(instance.getId()))
                .definitionId(String.valueOf(instance.getTaskCode()))
                .taskName(instance.getName())
                .definitionVersion(instance.getTaskDefinitionVersion())
                .taskType(TASK_TYPE)
                .executeType(instance.getTaskExecuteType())
                .triggerType(workflow == null
                        ? (stream ? "MANUAL" : null)
                        : (workflow.getCommandType() == null ? null : workflow.getCommandType().name()))
                .status(instance.getState())
                .workflowStatus(workflow == null ? null : workflow.getState())
                .availableActions(availableActions)
                .recoveryPointAvailable(hasUsableRecoveryPoint(recoveryPoint))
                .recoveryPointTime(recoveryPoint == null
                        ? null
                        : (recoveryPoint.getCompletedAt() == null
                                ? recoveryPoint.getCreatedAt() : recoveryPoint.getCompletedAt()))
                .recoveryPointUsedByWorkflowInstanceId(recoveryPoint == null
                        ? null : recoveryPoint.getUsedByWorkflowInstanceId())
                .recoveryPointUsedByInstanceId(recoveryPoint == null
                        ? null : recoveryPoint.getUsedByInstanceId())
                .recoveryUnavailableReason(recoveryUnavailableReason(recoveryRequired, recoveryPoint))
                .executionReport(executionReport)
                .createTime(instance.getFirstSubmitTime())
                .startTime(instance.getStartTime())
                .endTime(instance.getEndTime())
                .runtimeEngine("FLINK")
                .runtimeId(instance.getAppLink())
                .host(instance.getHost())
                .workflowInstanceId(instance.getWorkflowInstanceId() > 0
                        ? instance.getWorkflowInstanceId()
                        : null)
                .build();
    }

    private static boolean hasUsableRecoveryPoint(DataSyncRecoveryPoint recoveryPoint) {
        return recoveryPoint != null
                && "AVAILABLE".equals(recoveryPoint.getState())
                && recoveryPoint.getRestorePath() != null
                && !recoveryPoint.getRestorePath().trim().isEmpty();
    }

    private static String recoveryUnavailableReason(
            boolean recoveryRequired, DataSyncRecoveryPoint recoveryPoint) {
        if (!recoveryRequired) {
            return null;
        }
        if (recoveryPoint == null) {
            return "当前实例没有可用恢复点";
        }
        if ("CREATING".equals(recoveryPoint.getState())) {
            return "恢复点正在生成";
        }
        if ("FAILED".equals(recoveryPoint.getState())) {
            return "恢复点生成失败";
        }
        if ("USED".equals(recoveryPoint.getState())) {
            return "恢复点已使用";
        }
        if ("SUPERSEDED".equals(recoveryPoint.getState())) {
            return "恢复点已被新实例替代";
        }
        if ("EXPIRED".equals(recoveryPoint.getState())) {
            return "恢复点已过期";
        }
        if ("AVAILABLE".equals(recoveryPoint.getState()) && !hasUsableRecoveryPoint(recoveryPoint)) {
            return "恢复点路径不可用";
        }
        return "当前实例没有可用恢复点";
    }

    private DataSource[] validate(String name, JsonNode parameters, long projectCode) {
        if (name == null || name.trim().isEmpty()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "name");
        }
        if (parameters == null || !parameters.isObject()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "parameters");
        }
        try {
            DataSyncParameters params = (DataSyncParameters) TaskPluginManager.parseTaskParameters(
                    TASK_TYPE, JSONUtils.toJsonString(parameters));
            params.validate();
        } catch (IllegalArgumentException | ClassCastException e) {
            String reason = e.getMessage();
            if (reason == null || reason.trim().isEmpty()) {
                reason = "invalid pipeline definition";
            }
            log.warn("Invalid DATA_SYNC parameters: {}", reason);
            throw new ServiceException(
                    Status.REQUEST_PARAMS_NOT_VALID_ERROR, "parameters: " + reason);
        }
        JsonNode definition = parameters.path("definition");
        int sourceId = definition.path("source").path("datasource-id").asInt();
        int targetId = definition.path("sink").path("datasource-id").asInt();
        DataSource source = dataSourceDao.queryByIdAndProjectCode(sourceId, projectCode);
        DataSource sink = dataSourceDao.queryByIdAndProjectCode(targetId, projectCode);
        if (source == null || sink == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        try {
            DataSourceParameters sourceParameters = toDataSourceParameters(source);
            DataSourceParameters sinkParameters = toDataSourceParameters(sink);
            connectorRegistry.validateConnectors(definition, sourceParameters, sinkParameters);
            connectorRegistry.validateConnectorOptions(definition, sourceParameters, sinkParameters);
        } catch (RuntimeException error) {
            String reason = error.getMessage();
            log.warn("Unsupported DATA_SYNC datasource connector: {}", reason);
            throw new ServiceException(
                    Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "datasource type: " + (reason == null ? "unsupported connector" : reason));
        }
        return new DataSource[]{source, sink};
    }

    private static DataSourceParameters toDataSourceParameters(DataSource dataSource) {
        DataSourceParameters parameters = new DataSourceParameters();
        parameters.setType(dataSource.getType());
        parameters.setConnectionParams(dataSource.getConnectionParams());
        return parameters;
    }

    private static TaskExecuteType taskExecuteType(JsonNode parameters) {
        String runtimeMode = parameters.path("definition").path("pipeline")
                .path("execution.runtime-mode").asText();
        return "BATCH".equalsIgnoreCase(runtimeMode) ? TaskExecuteType.BATCH : TaskExecuteType.STREAM;
    }

    private static TaskDefinitionLog newTask(long code, User user, long projectCode, DataSyncTaskRequest request) {
        TaskDefinitionLog task = new TaskDefinitionLog();
        task.setCode(code);
        task.setName(request.getName().trim());
        task.setDescription(request.getRemark());
        task.setTaskType(TASK_TYPE);
        task.setTaskExecuteType(taskExecuteType(request.getParameters()));
        task.setTaskParams(JSONUtils.toJsonString(request.getParameters()));
        task.setProjectCode(projectCode);
        task.setUserId(user.getId());
        task.setWorkerGroup("default");
        task.setEnvironmentCode(-1L);
        task.setTaskPriority(Priority.MEDIUM);
        task.setTimeoutFlag(TimeoutFlag.CLOSE);
        task.setFlag(Flag.YES);
        task.setFailRetryTimes(0);
        return task;
    }

    private static WorkflowTaskRelationLog newRelation(long code, int version, String name) {
        WorkflowTaskRelationLog relation = new WorkflowTaskRelationLog();
        relation.setPreTaskCode(0);
        relation.setPostTaskCode(code);
        relation.setPostTaskVersion(version);
        relation.setName(name);
        return relation;
    }
}
