package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.datasync.DataSyncPublishRequest;
import io.yak.ops.api.dto.datasync.DataSyncTaskRequest;
import io.yak.ops.api.enums.DataSyncType;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataSyncDefinitionService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.service.WorkflowDefinitionService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataSyncCapabilitiesVO;
import io.yak.ops.api.vo.DataSyncConnectorOptionsVO;
import io.yak.ops.api.vo.DataSyncOverviewVO;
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
import io.yak.ops.dao.AlertDao;
import io.yak.ops.dao.entity.AlertGroup;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.TaskDefinition;
import io.yak.ops.dao.entity.TaskDefinitionLog;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowTaskRelation;
import io.yak.ops.dao.entity.WorkflowTaskRelationLog;
import io.yak.ops.dao.model.DataSyncOverviewTaskRow;
import io.yak.ops.dao.model.DataSyncTaskPageRow;
import io.yak.ops.dao.repository.AlertGroupDao;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.TaskDefinitionDao;
import io.yak.ops.dao.repository.TaskInstanceDao;
import io.yak.ops.dao.repository.WorkflowDefinitionDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.dao.repository.WorkflowTaskRelationDao;
import io.yak.ops.plugin.task.api.enums.TaskExecutionStatus;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorProvider.Direction;
import io.yak.ops.plugin.task.datasync.connector.ConnectorProvider;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Mode;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Scope;
import io.yak.ops.plugin.task.datasync.definition.SyncSnapshot;
import io.yak.ops.plugin.task.datasync.pipeline.SyncCompiler;
import io.yak.ops.plugin.task.datasync.pipeline.SyncDefaults;
import io.yak.ops.spi.enums.DbType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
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
public class DataSyncDefinitionServiceImpl implements DataSyncDefinitionService {

    private static final String TASK_TYPE = "DATA_SYNC";
    private static final int MAX_BATCH_DELETE_TASK_CODES = 100;

    private final ProjectService projectService;
    private final AlertDao alertDao;
    private final AlertGroupDao alertGroupDao;
    private final DataSourceDao dataSourceDao;
    private final TaskDefinitionDao taskDefinitionDao;
    private final TaskInstanceDao taskInstanceDao;
    private final WorkflowDefinitionDao workflowDefinitionDao;
    private final WorkflowInstanceDao workflowInstanceDao;
    private final WorkflowTaskRelationDao workflowTaskRelationDao;
    private final WorkflowDefinitionService workflowDefinitionService;
    private final ConnectorRegistry connectorRegistry = ConnectorRegistry.installed();
    private final SyncCompiler compiler = new SyncCompiler(connectorRegistry);

    @Override
    public PageInfo<DataSyncTaskVO> listTasks(User user, long projectCode,
                                              int pageNo, int pageSize, String keyword, ReleaseState status,
                                              Scope scope, DataSyncType syncType) {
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
        Integer releaseState = null;
        if (status != null) {
            releaseState = status.getCode();
        }
        TaskExecuteType executeType = null;
        if (syncType != null) {
            executeType = syncType.toTaskExecuteType();
        }
        List<Long> taskCodes = null;
        if (scope != null) {
            taskCodes = taskDefinitionDao.queryDataSyncScopeCandidates(
                    projectCode, TASK_TYPE, search, taskCode, releaseState, executeType).stream()
                    .filter(task -> scope == taskScope(parseTaskParameters(task.getTaskParams())))
                    .map(DataSyncOverviewTaskRow::getTaskCode)
                    .collect(Collectors.toList());
            if (taskCodes.isEmpty()) {
                return PageInfo.of(pageNo, pageSize);
            }
        }
        IPage<DataSyncTaskPageRow> page = taskDefinitionDao.queryDataSyncPage(
                new Page<>(pageNo, pageSize), projectCode, TASK_TYPE, search, taskCode, releaseState, taskCodes, executeType);
        List<DataSyncTaskVO> rows = page.getRecords().stream()
                .map(row -> toTaskVO(row, ReleaseState.getEnum(row.getWorkflowReleaseState()),
                        row.getWorkflowCode()))
                .collect(Collectors.toList());
        PageInfo<DataSyncTaskVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) page.getTotal());
        return result;
    }

    @Override
    public DataSyncCapabilitiesVO getCapabilities(User user, long projectCode) {
        authorizeRead(user, projectCode);
        List<DataSyncCapabilitiesVO.Source> sources = connectorRegistry.sourceProviders().stream()
                .map(provider -> DataSyncCapabilitiesVO.Source.builder()
                        .connectorType(provider.getConnectorType())
                        .label(provider.getLabel())
                        .dbTypes(connectorRegistry.supportedSourceTypes(provider.getConnectorType()))
                        .mode(provider.mode())
                        .chunkKeyColumn(provider.supportsChunkKey())
                        .schema(provider.schemaPolicy().name().toLowerCase(Locale.ROOT))
                        .schemaTypes(connectorRegistry.schemaTypes(provider.getConnectorType(), Direction.SOURCE))
                        .defaults(provider.getInitialOptions())
                        .excludeTables(provider.supportsTableExclusions())
                        .schemaEvolution(provider.supportsSchemaEvolution())
                        .build())
                .collect(Collectors.toList());
        List<DataSyncCapabilitiesVO.Sink> sinks = connectorRegistry.sinkProviders().stream()
                .map(provider -> DataSyncCapabilitiesVO.Sink.builder()
                        .connectorType(provider.getConnectorType())
                        .dbTypes(connectorRegistry.supportedSinkTypes(provider.getConnectorType()))
                        .schemaPath(provider.supportsSchemaPath())
                        .schemaTypes(connectorRegistry.schemaTypes(provider.getConnectorType(), Direction.SINK))
                        .build())
                .collect(Collectors.toList());
        return DataSyncCapabilitiesVO.builder()
                .engineDefaults(SyncDefaults.editor())
                .sources(sources)
                .sinks(sinks)
                .realtimeSourceTypes(sourceDatabases(sources, Mode.REALTIME))
                .offlineSourceTypes(sourceDatabases(sources, Mode.OFFLINE))
                .sinkTypes(connectorRegistry.supportedSinkTypes())
                .build();
    }

    private static List<String> sourceDatabases(List<DataSyncCapabilitiesVO.Source> sources, Mode mode) {
        return sources.stream().filter(source -> mode == source.getMode())
                .flatMap(source -> source.getDbTypes().stream()).distinct().sorted().collect(Collectors.toList());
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

        final Direction endpointDirection;
        try {
            endpointDirection = Direction.valueOf(direction.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "direction");
        }
        final ConnectorProvider provider;
        try {
            provider = connectorRegistry.provider(endpointDirection, databaseType, connectorType.trim());
        } catch (IllegalArgumentException error) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "connector: " + (error.getMessage() == null ? "unsupported connector" : error.getMessage()));
        }

        List<DataSyncConnectorOptionsVO.Option> optionVOs = provider.getOptions().stream()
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
                .direction(endpointDirection.name())
                .dbType(databaseType.name())
                .connectorType(connectorType.trim())
                .options(optionVOs)
                .customOptionPrefixes(provider.getCustomOptionPrefixes())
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
        EnumMap<Scope, EnumMap<DataSyncType, Integer>> distribution = new EnumMap<>(Scope.class);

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

            try {
                SyncSnapshot snapshot = new SyncSnapshot(parseTaskParameters(task.getTaskParams()));
                Scope scope = snapshot.scope();
                DataSyncType type = DataSyncType.fromExecution(snapshot.executionMode());
                distribution.computeIfAbsent(scope, ignored -> new EnumMap<>(DataSyncType.class))
                        .merge(type, 1, Integer::sum);
            } catch (IllegalArgumentException invalid) {
                unreadable++;
            }
        }

        List<DataSyncOverviewVO.ScopeCount> types = new ArrayList<>();
        for (Scope scope : Arrays.asList(Scope.DATABASE, Scope.MULTI_TABLE, Scope.SINGLE_TABLE)) {
            EnumMap<DataSyncType, Integer> counts = distribution.getOrDefault(scope, new EnumMap<>(DataSyncType.class));
            int batchCount = counts.getOrDefault(DataSyncType.OFFLINE, 0);
            int streamCount = counts.getOrDefault(DataSyncType.REALTIME, 0);
            types.add(DataSyncOverviewVO.ScopeCount.builder()
                    .scope(scope.name())
                    .offline(batchCount)
                    .realtime(streamCount)
                    .total(batchCount + streamCount)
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

    private static JsonNode parseTaskParameters(String taskParams) {
        try {
            return JSONUtils.parseObject(taskParams);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static Scope taskScope(JsonNode parameters) {
        try {
            return new SyncSnapshot(parameters).scope();
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    @Override
    public DataSyncTaskVO getTask(User user, long projectCode, long taskCode) {
        authorizeRead(user, projectCode);
        TaskDefinition definition = requireTask(projectCode, taskCode);
        DataSyncTaskVO view = toTaskVO(definition, requireWorkflow(projectCode, taskCode));
        JsonNode parameters = view.getParameters();
        Scope scope = taskScope(parameters);
        if (scope != null && !parameters.has("intent")) {
            try {
                JsonNode upgraded = restore(view.getName(), parameters, projectCode)
                        .upgrade(scope);
                view.setParameters(DataSyncAlerts.preserve(upgraded, parameters));
            } catch (IllegalArgumentException | ServiceException unavailable) {
                log.debug("Legacy DATA_SYNC task {} remains read-only", taskCode);
            }
        }
        return view;
    }

    private void validateAlertGroup(Integer warningGroupId) {
        AlertGroup alertGroup = alertGroupDao.queryById(warningGroupId);
        if (alertGroup == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "warningGroupId");
        }
        List<io.yak.ops.dao.entity.AlertPluginInstance> channels =
                alertDao.listInstanceByAlertGroupId(warningGroupId);
        if (channels == null || channels.isEmpty()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "warningGroupId");
        }
    }

    private SyncCompiler.Compiled compile(DataSyncTaskRequest request, long projectCode) {
        requireName(request.getName());
        try {
            return compiler.compile(request.getParameters(), id -> resolveEndpoint(id, projectCode));
        } catch (IllegalArgumentException failure) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, failure.getMessage());
        }
    }

    private SyncCompiler.Compiled restore(String name, JsonNode parameters, long projectCode) {
        requireName(name);
        try {
            return compiler.restore(parameters, id -> resolveEndpoint(id, projectCode));
        } catch (IllegalArgumentException failure) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, failure.getMessage());
        }
    }

    private static void requireName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "name");
        }
    }

    private DataSourceParameters resolveEndpoint(int id, long projectCode) {
        DataSource resource = dataSourceDao.queryByIdAndProjectCode(id, projectCode);
        if (resource == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        return toDataSourceParameters(resource);
    }

    @Override
    public String preview(User user, long projectCode, DataSyncTaskRequest request) {
        authorizeWrite(user, projectCode);
        try {
            return compile(request, projectCode).preview();
        } catch (IllegalArgumentException failure) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, failure.getMessage());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSyncTaskVO createTask(User user, long projectCode, DataSyncTaskRequest request) {
        authorizeWrite(user, projectCode);
        SyncCompiler.Compiled compiled = compile(request, projectCode);
        JsonNode parameters = DataSyncAlerts.merge(compiled.parameters(), null, request, this::validateAlertGroup);
        long taskCode = CodeGenerateUtils.genCode();
        TaskDefinitionLog task = newTask(taskCode, user, projectCode, request, parameters,
                compiled.taskExecuteType());
        WorkflowTaskRelationLog relation = newRelation(taskCode, Constants.VERSION_FIRST, task.getName());
        WorkflowDefinition workflow = workflowDefinitionService.createWorkflowDefinition(
                user, projectCode, "data_sync_" + taskCode, request.getRemark() == null ? "" : request.getRemark(),
                "[]", "[]", 0, JSONUtils.toJsonString(Collections.singletonList(relation)),
                JSONUtils.toJsonString(Collections.singletonList(task)), "{}",
                WorkflowExecutionTypeEnum.SERIAL_DISCARD);
        return toTaskVO(requireTask(projectCode, taskCode), workflow);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSyncTaskVO updateTask(User user, long projectCode, long taskCode, DataSyncTaskRequest request) {
        authorizeWrite(user, projectCode);
        WorkflowDefinition workflow = requireWorkflow(projectCode, taskCode);
        TaskDefinition original = lockTask(projectCode, taskCode);
        boolean alertOnly = request.getParameters() == null && request.getWarningType() != null;
        if (!alertOnly) {
            if (workflow.getReleaseState() == ReleaseState.ONLINE) {
                throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT, workflow.getCode());
            }
            ensureStopped(workflow.getCode());
        }
        if (request.getExpectedRevision() == null || request.getExpectedRevision() != original.getVersion()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "expectedRevision");
        }
        JsonNode previous = JSONUtils.parseObject(original.getTaskParams());
        SyncCompiler.Compiled compiled;
        if (request.getParameters() == null) {
            String name = request.getName();
            if (alertOnly) {
                name = original.getName();
            }
            compiled = restore(name, previous, projectCode);
        } else {
            compiled = compile(request, projectCode);
        }
        JsonNode parameters = DataSyncAlerts.merge(compiled.parameters(), previous, request, this::validateAlertGroup);
        if (alertOnly) {
            original.setTaskParams(JSONUtils.toJsonString(parameters));
            if (!taskDefinitionDao.updateById(original)) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "alertConfiguration");
            }
            return getTask(user, projectCode, taskCode);
        }
        TaskDefinitionLog updated = newTask(taskCode, user, projectCode, request, parameters,
                compiled.taskExecuteType());
        updated.setVersion(original.getVersion());
        if (Objects.equals(original.getName(), updated.getName())
                && Objects.equals(original.getDescription(), updated.getDescription())
                && Objects.equals(previous, parameters)) {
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
        SyncSnapshot oldSnapshot = new SyncSnapshot(previous);
        if (!oldSnapshot.sameSource(compiled.snapshot())) {
            releaseSourceResources(original, workflow, projectCode, previous);
        }
        return getTask(user, projectCode, taskCode);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSyncTaskVO publish(User user, long projectCode, long taskCode, DataSyncPublishRequest request) {
        authorizeWrite(user, projectCode);
        TaskDefinition definition = requireTask(projectCode, taskCode);
        if (request == null || request.getVersion() == null || request.getExpectedRevision() == null
                || request.getVersion() != definition.getVersion()
                || request.getExpectedRevision() != definition.getVersion()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "version");
        }
        restore(definition.getName(), JSONUtils.parseObject(definition.getTaskParams()), projectCode);
        WorkflowDefinition workflow = requireWorkflow(projectCode, taskCode);
        workflowDefinitionService.onlineWorkflowDefinition(user, projectCode, workflow.getCode());
        return getTask(user, projectCode, taskCode);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSyncTaskVO unpublish(User user, long projectCode, long taskCode) {
        authorizeWrite(user, projectCode);
        // Serialize unpublish with instance actions, which lock the same task definition
        // before checking its release state and starting a replacement execution.
        lockTask(projectCode, taskCode);
        WorkflowDefinition workflow = requireWorkflow(projectCode, taskCode);
        ensureStopped(workflow.getCode());
        workflowDefinitionService.offlineWorkflowDefinition(user, projectCode, workflow.getCode());
        return getTask(user, projectCode, taskCode);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTask(User user, long projectCode, long taskCode) {
        authorizeWrite(user, projectCode);
        WorkflowDefinition workflow = requireWorkflow(projectCode, taskCode);
        ensureStopped(workflow.getCode());
        if (workflow.getReleaseState() == ReleaseState.ONLINE) {
            throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT, workflow.getCode());
        }
        TaskDefinition definition = requireTask(projectCode, taskCode);
        workflowDefinitionService.deleteWorkflowDefinitionByCode(user, workflow.getCode());
        releaseSourceResources(definition, workflow, projectCode);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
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

        for (WorkflowDefinition workflow : workflows) {
            workflowDefinitionService.deleteWorkflowDefinitionByCode(user, workflow.getCode());
        }
        for (int i = 0; i < definitions.size(); i++) {
            releaseSourceResources(definitions.get(i), workflows.get(i), projectCode);
        }

        log.info("Batch deleted {} data sync tasks, projectCode: {}", uniqueTaskCodes.size(), projectCode);
    }

    private void releaseSourceResources(
            TaskDefinition definition, WorkflowDefinition workflow, long projectCode) {
        releaseSourceResources(definition, workflow, projectCode, parseTaskParameters(definition.getTaskParams()));
    }

    private void releaseSourceResources(TaskDefinition definition, WorkflowDefinition workflow,
                                        long projectCode, JsonNode parametersNode) {
        try {
            SyncSnapshot snapshot = new SyncSnapshot(parametersNode);
            String connector = snapshot.sourceType();
            if (!connectorRegistry.sourceProfile(connector).hasPersistentResources()) {
                return;
            }
            int datasourceId = snapshot.sourceId();
            DataSource dataSource = dataSourceDao.queryByIdAndProjectCode(datasourceId, projectCode);
            if (dataSource == null) {
                log.warn("Cannot release source resources because datasource is unavailable, "
                                + "taskCode={}, datasourceId={}",
                        definition.getCode(), datasourceId);
                return;
            }
            DataSourceParameters parameters = toDataSourceParameters(dataSource);
            connectorRegistry.source(dataSource.getType(), connector)
                    .releaseResources(parameters, workflow.getCode(), snapshot.sourceDatabase());
        } catch (RuntimeException exception) {
            log.warn("Could not release source resources for DATA_SYNC task, "
                            + "taskCode={}, workflowCode={}",
                    definition.getCode(), workflow.getCode(), exception);
        }
    }

    @Override
    public DataSyncTaskVersionVO getVersion(User user, long projectCode, long taskCode, int version) {
        authorizeRead(user, projectCode);
        requireTask(projectCode, taskCode);
        TaskDefinition historical = taskDefinitionDao.findTaskDefinition(taskCode, version);
        if (historical == null) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, taskCode);
        }
        return toTaskVersionVO(historical);
    }

    private static DataSyncTaskVersionVO toTaskVersionVO(TaskDefinition definition) {
        return DataSyncTaskVersionVO.builder()
                .definitionId(String.valueOf(definition.getCode()))
                .version(definition.getVersion())
                .createBy(String.valueOf(definition.getUserId()))
                .createTime(definition.getCreateTime())
                .parameters(JSONUtils.parseObject(definition.getTaskParams()))
                .build();
    }

    private void authorizeRead(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
    }

    private void authorizeWrite(User user, long projectCode) {
        projectService.checkHasProjectWritePermissionThrowException(user, projectCode);
    }

    private TaskDefinition requireTask(long projectCode, long taskCode) {
        return requireProjectTask(projectCode, taskCode, taskDefinitionDao.queryByCode(taskCode));
    }

    private TaskDefinition lockTask(long projectCode, long taskCode) {
        return requireProjectTask(projectCode, taskCode, taskDefinitionDao.queryByCodeForUpdate(taskCode));
    }

    private static TaskDefinition requireProjectTask(long projectCode, long taskCode, TaskDefinition task) {
        if (task == null || task.getProjectCode() != projectCode || !TASK_TYPE.equals(task.getTaskType())
                || task.getFlag() == Flag.NO) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, taskCode);
        }
        return task;
    }

    private WorkflowDefinition findWorkflow(long projectCode, long taskCode) {
        WorkflowDefinition result = null;
        for (WorkflowTaskRelation relation : workflowTaskRelationDao.queryByTaskCode(taskCode)) {
            if (relation.getProjectCode() != projectCode || relation.getPreTaskCode() != 0
                    || relation.getPostTaskCode() != taskCode) {
                continue;
            }
            WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(
                    relation.getWorkflowDefinitionCode()).orElse(null);
            if (workflow == null || workflow.getProjectCode() != projectCode
                    || workflow.getFlag() == Flag.NO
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
        WorkflowDefinition workflow = findWorkflow(projectCode, taskCode);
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

    private static DataSyncTaskVO toTaskVO(TaskDefinition task, WorkflowDefinition workflow) {
        return toTaskVO(task, workflow.getReleaseState(), workflow.getCode());
    }

    private static DataSyncTaskVO toTaskVO(TaskDefinition task, ReleaseState status, long workflowCode) {
        boolean published = status == ReleaseState.ONLINE;
        JsonNode parameters = parseTaskParameters(task.getTaskParams());
        DataSyncType syncType = null;
        try {
            syncType = DataSyncType.fromExecution(new SyncSnapshot(parameters).executionMode());
        } catch (IllegalArgumentException invalid) {
            log.debug("Unreadable DATA_SYNC execution mode, taskCode={}", task.getCode());
        }
        return DataSyncTaskVO.builder()
                .id(String.valueOf(task.getCode()))
                .name(task.getName())
                .taskType(TASK_TYPE)
                .status(status)
                .workflowCode(String.valueOf(workflowCode))
                .definitionVersion(task.getVersion())
                .revision(task.getVersion())
                .publishedVersion(published ? task.getVersion() : null)
                .parameters(parameters)
                .syncType(syncType)
                .remark(task.getDescription())
                .createTime(task.getCreateTime())
                .updateTime(task.getUpdateTime())
                .updateBy(String.valueOf(task.getUserId()))
                .build();
    }

    private static DataSourceParameters toDataSourceParameters(DataSource dataSource) {
        DataSourceParameters parameters = new DataSourceParameters();
        parameters.setType(dataSource.getType());
        parameters.setConnectionParams(dataSource.getConnectionParams());
        return parameters;
    }

    private static TaskDefinitionLog newTask(long code, User user, long projectCode,
                                             DataSyncTaskRequest request, JsonNode parameters,
                                             TaskExecuteType executeType) {
        TaskDefinitionLog task = new TaskDefinitionLog();
        task.setCode(code);
        task.setName(request.getName().trim());
        task.setDescription(request.getRemark());
        task.setTaskType(TASK_TYPE);
        task.setTaskExecuteType(executeType);
        task.setTaskParams(JSONUtils.toJsonString(parameters));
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
