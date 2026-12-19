package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.datasync.DataSyncPublishRequest;
import io.yak.ops.api.dto.datasync.DataSyncTaskRequest;
import io.yak.ops.api.enums.DataSyncScope;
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
import io.yak.ops.plugin.task.api.TaskPluginManager;
import io.yak.ops.plugin.task.api.enums.TaskExecutionStatus;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.plugin.task.datasync.connector.source.SourceProvider;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineBuilder;
import io.yak.ops.plugin.task.datasync.definition.LegacySyncDefinition;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;
import io.yak.ops.plugin.task.datasync.planner.SyncPlan;
import io.yak.ops.plugin.task.datasync.planner.SyncPlanner;
import io.yak.ops.spi.enums.DbType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
import com.fasterxml.jackson.databind.node.ObjectNode;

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
    private final PipelineBuilder pipelineBuilder = new PipelineBuilder(connectorRegistry);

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
                    .filter(task -> scope == taskScope(parseTaskParameters(task.getTaskParams())))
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
                        .mode(provider.mode().name())
                        .chunkKeyColumn(provider.supportsChunkKey())
                        .schema(provider.schemaPolicy())
                        .schemaTypes(connectorRegistry.schemaTypes(provider.getConnectorType(), true))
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
                        .schemaTypes(connectorRegistry.schemaTypes(provider.getConnectorType(), false))
                        .build())
                .collect(Collectors.toList());
        return DataSyncCapabilitiesVO.builder()
                .sources(sources)
                .sinks(sinks)
                .realtimeSourceTypes(sourceDatabases(sources, "REALTIME"))
                .offlineSourceTypes(sourceDatabases(sources, "OFFLINE"))
                .sinkTypes(connectorRegistry.supportedSinkTypes())
                .build();
    }

    private static List<String> sourceDatabases(List<DataSyncCapabilitiesVO.Source> sources, String mode) {
        return sources.stream().filter(source -> mode.equals(source.getMode()))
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

            JsonNode parameters = parseTaskParameters(task.getTaskParams());
            DataSyncScope scope = taskScope(parameters);
            if (scope == null) {
                unreadable++;
                continue;
            }
            int index = scope == DataSyncScope.DATABASE ? 0
                    : scope == DataSyncScope.MULTI_TABLE ? 1 : 2;
            JsonNode definition = parameters.path("definition");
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

    private static JsonNode parseTaskParameters(String taskParams) {
        try {
            return JSONUtils.parseObject(taskParams);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static DataSyncScope taskScope(JsonNode parameters) {
        if (parameters == null) {
            return null;
        }
        try {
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
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Override
    public DataSyncTaskVO getTask(User user, long projectCode, long taskCode) {
        authorizeRead(user, projectCode);
        TaskDefinition definition = requireTask(projectCode, taskCode);
        DataSyncTaskVO view = toTaskVO(definition, requireWorkflow(projectCode, taskCode));
        JsonNode parameters = view.getParameters();
        DataSyncScope scope = taskScope(parameters);
        if (scope != null && !parameters.has("intent")) {
            try {
                DataSources resources = resolveDataSources(view.getName(), parameters, projectCode);
                JsonNode upgraded = LegacySyncDefinition.upgrade(parameters, SyncDefinition.Scope.valueOf(scope.name()),
                        connectorRegistry, resources.source, resources.sink);
                ObjectNode merged = upgraded.deepCopy();
                if (parameters.has("warningType")) {
                    merged.set("warningType", parameters.get("warningType"));
                }
                if (parameters.has("warningGroupId")) {
                    merged.set("warningGroupId", parameters.get("warningGroupId"));
                }
                if (parameters.has("alertRevision")) {
                    merged.set("alertRevision", parameters.get("alertRevision"));
                }
                view.setParameters(merged);
            } catch (IllegalArgumentException | ServiceException unavailable) {
                log.debug("Legacy DATA_SYNC task {} remains read-only", taskCode);
            }
        }
        return view;
    }

    private static JsonNode preserveAlertOptions(JsonNode source, String existingTaskParams) {
        JsonNode previous = JSONUtils.parseObject(existingTaskParams);
        ObjectNode result = source.deepCopy();
        if (previous.has("warningType")) {
            result.set("warningType", previous.get("warningType"));
        }
        if (previous.has("warningGroupId")) {
            result.set("warningGroupId", previous.get("warningGroupId"));
        }
        if (previous.has("alertRevision")) {
            result.set("alertRevision", previous.get("alertRevision"));
        }
        return result;
    }

    private JsonNode applyAlertOptions(JsonNode source, DataSyncTaskRequest request) {
        if (request.getWarningType() == null) {
            return source;
        }
        String warningType = request.getWarningType().trim().toUpperCase(Locale.ROOT);
        if (!Arrays.asList("NONE", "FAILURE", "SUCCESS", "ALL").contains(warningType)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "warningType");
        }
        if (warningType.equals("NONE") && request.getWarningGroupId() != null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "warningGroupId");
        }
        if (!warningType.equals("NONE")
                && (request.getWarningGroupId() == null || request.getWarningGroupId() <= 0)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "warningGroupId");
        }
        if (!warningType.equals("NONE")) {
            validateAlertGroup(request.getWarningGroupId());
        }
        ObjectNode result = source.deepCopy();
        result.put("warningType", warningType);
        if (warningType.equals("NONE")) {
            result.remove("warningGroupId");
        } else {
            result.put("warningGroupId", request.getWarningGroupId());
        }
        return result;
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

    private PreparedRequest prepareRequest(DataSyncTaskRequest request, long projectCode) {
        SyncDefinition input = request.getParameters();
        if (input == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "parameters");
        }
        if (input.intent() == null) {
            JsonNode legacy = input.toParameters();
            return new PreparedRequest(legacy, resolveDataSources(request.getName(), legacy, projectCode));
        }
        try {
            DataSourceParameters source = resolveEndpoint(input.intent().source(), projectCode);
            DataSourceParameters sink = resolveEndpoint(input.intent().sink(), projectCode);
            SyncPlan plan = new SyncPlanner(connectorRegistry).plan(input, source, sink);
            JsonNode compiled = pipelineBuilder.build(plan);
            validateParameters(request.getName(), compiled);
            return new PreparedRequest(compiled, new DataSources(source, sink));
        } catch (IllegalArgumentException failure) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, failure.getMessage());
        }
    }

    private DataSourceParameters resolveEndpoint(SyncDefinition.Endpoint endpoint, long projectCode) {
        if (endpoint == null || endpoint.datasourceId() == null || !endpoint.datasourceId().matches("[1-9][0-9]*")) {
            throw new IllegalArgumentException("请选择有效的数据源");
        }
        int id = Integer.parseInt(endpoint.datasourceId());
        DataSource resource = dataSourceDao.queryByIdAndProjectCode(id, projectCode);
        if (resource == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        return toDataSourceParameters(resource);
    }

    private static final class PreparedRequest {
        private final JsonNode parameters;
        private final DataSources resources;

        private PreparedRequest(JsonNode parameters, DataSources resources) {
            this.parameters = parameters;
            this.resources = resources;
        }
    }

    @Override
    public String preview(User user, long projectCode, DataSyncTaskRequest request) {
        authorizeWrite(user, projectCode);
        PreparedRequest prepared = prepareRequest(request, projectCode);
        return pipelineBuilder.preview(prepared.parameters.path("definition"),
                prepared.resources.source, prepared.resources.sink);
    }

    @Override
    @Transactional
    public DataSyncTaskVO createTask(User user, long projectCode, DataSyncTaskRequest request) {
        authorizeWrite(user, projectCode);
        JsonNode parameters = applyAlertOptions(validateRequest(request, projectCode), request);
        long taskCode = CodeGenerateUtils.genCode();
        TaskDefinitionLog task = newTask(taskCode, user, projectCode, request, parameters);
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
        if (request.getParameters() == null && request.getWarningType() != null) {
            TaskDefinition original = taskDefinitionDao.queryByCodeForUpdate(taskCode);
            if (original == null || original.getProjectCode() != projectCode
                    || !TASK_TYPE.equals(original.getTaskType()) || original.getFlag() == Flag.NO) {
                throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, taskCode);
            }
            if (request.getExpectedRevision() == null
                    || request.getExpectedRevision() != original.getVersion()) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "expectedRevision");
            }
            JsonNode currentParameters = JSONUtils.parseObject(original.getTaskParams());
            int alertRevision = currentParameters.path("alertRevision").asInt(0);
            if (request.getExpectedAlertRevision() == null
                    || request.getExpectedAlertRevision() != alertRevision) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "expectedAlertRevision");
            }
            validateAndResolveDataSources(original.getName(), currentParameters, projectCode);
            ObjectNode updatedParameters = applyAlertOptions(currentParameters, request).deepCopy();
            updatedParameters.put("alertRevision", alertRevision + 1);
            original.setTaskParams(JSONUtils.toJsonString(updatedParameters));
            if (!taskDefinitionDao.updateById(original)) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "alertConfiguration");
            }
            return getTask(user, projectCode, taskCode);
        }
        TaskDefinition original = taskDefinitionDao.queryByCodeForUpdate(taskCode);
        if (original == null || original.getProjectCode() != projectCode
                || !TASK_TYPE.equals(original.getTaskType()) || original.getFlag() == Flag.NO) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, taskCode);
        }
        if (workflow.getReleaseState() == ReleaseState.ONLINE) {
            throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT, workflow.getCode());
        }
        ensureStopped(workflow.getCode());
        if (request.getExpectedRevision() == null || request.getExpectedRevision() != original.getVersion()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "expectedRevision");
        }
        JsonNode parameters;
        if (request.getParameters() == null) {
            parameters = JSONUtils.parseObject(original.getTaskParams());
            validateAndResolveDataSources(request.getName(), parameters, projectCode);
        } else {
            parameters = validateRequest(request, projectCode);
        }
        parameters = applyAlertOptions(parameters, request);
        if (request.getWarningType() == null) {
            parameters = preserveAlertOptions(parameters, original.getTaskParams());
        }
        TaskDefinitionLog updated = newTask(taskCode, user, projectCode, request, parameters);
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
        if (isSourceChanged(original, parameters)) {
            releaseSourceResources(original, workflow, projectCode);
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
        validateAndResolveDataSources(definition.getName(), JSONUtils.parseObject(definition.getTaskParams()), projectCode);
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
        try {
            JsonNode source = JSONUtils.parseObject(definition.getTaskParams())
                    .path("definition").path("source");
            String connector = source.path("type").asText();
            if (!connectorRegistry.sourceProfile(connector).hasPersistentResources()) {
                return;
            }
            int datasourceId = Integer.parseInt(source.path("datasource-id").asText());
            DataSource dataSource = dataSourceDao.queryByIdAndProjectCode(datasourceId, projectCode);
            if (dataSource == null) {
                log.warn("Cannot release source resources because datasource is unavailable, "
                                + "taskCode={}, datasourceId={}",
                        definition.getCode(), datasourceId);
                return;
            }
            DataSourceParameters parameters = toDataSourceParameters(dataSource);
            connectorRegistry.source(dataSource.getType(), connector)
                    .releaseResources(parameters, workflow.getCode(), sourceDatabase(source));
        } catch (RuntimeException exception) {
            log.warn("Could not release source resources for DATA_SYNC task, "
                            + "taskCode={}, workflowCode={}",
                    definition.getCode(), workflow.getCode(), exception);
        }
    }

    private static boolean isSourceChanged(
            TaskDefinition original, JsonNode updatedParameters) {
        JsonNode originalSource = JSONUtils.parseObject(original.getTaskParams())
                .path("definition").path("source");
        JsonNode updatedSource = updatedParameters == null
                ? null
                : updatedParameters.path("definition").path("source");
        return updatedSource == null
                || !originalSource.path("type").asText().equalsIgnoreCase(updatedSource.path("type").asText())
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
        TaskDefinition task = taskDefinitionDao.queryByCode(taskCode);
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
        return DataSyncTaskVO.builder()
                .id(String.valueOf(task.getCode()))
                .name(task.getName())
                .taskType(TASK_TYPE)
                .status(status)
                .workflowCode(String.valueOf(workflowCode))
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

    private JsonNode validateRequest(DataSyncTaskRequest request, long projectCode) {
        PreparedRequest prepared = prepareRequest(request, projectCode);
        validateConnectors(prepared.parameters, prepared.resources);
        return prepared.parameters;
    }

    private void validateAndResolveDataSources(
            String name, JsonNode parameters, long projectCode) {
        validateConnectors(parameters, resolveDataSources(name, parameters, projectCode));
    }

    private void validateConnectors(JsonNode parameters, DataSources dataSources) {
        JsonNode definition = parameters.path("definition");
        try {
            pipelineBuilder.validateTarget(definition, dataSources.source, dataSources.sink);
        } catch (IllegalArgumentException error) {
            String reason = error.getMessage();
            log.warn("Invalid DATA_SYNC connector configuration: {}", reason);
            throw new ServiceException(
                    Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "datasource type: " + (reason == null ? "unsupported connector" : reason));
        }
    }

    private void validateParameters(String name, JsonNode parameters) {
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
        } catch (IllegalArgumentException | ClassCastException error) {
            String reason = error.getMessage();
            if (reason == null || reason.trim().isEmpty()) {
                reason = "invalid pipeline definition";
            }
            log.warn("Invalid DATA_SYNC parameters: {}", reason);
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "parameters: " + reason);
        }
    }

    private DataSources resolveDataSources(String name, JsonNode parameters, long projectCode) {
        validateParameters(name, parameters);
        JsonNode definition = parameters.path("definition");
        int sourceId = definition.path("source").path("datasource-id").asInt();
        int targetId = definition.path("sink").path("datasource-id").asInt();
        DataSource source = dataSourceDao.queryByIdAndProjectCode(sourceId, projectCode);
        DataSource sink = dataSourceDao.queryByIdAndProjectCode(targetId, projectCode);
        if (source == null || sink == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }

        return new DataSources(toDataSourceParameters(source), toDataSourceParameters(sink));
    }

    private static final class DataSources {
        private final DataSourceParameters source;
        private final DataSourceParameters sink;

        private DataSources(DataSourceParameters source, DataSourceParameters sink) {
            this.source = source;
            this.sink = sink;
        }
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

    private static TaskDefinitionLog newTask(long code, User user, long projectCode,
                                             DataSyncTaskRequest request, JsonNode parameters) {
        TaskDefinitionLog task = new TaskDefinitionLog();
        task.setCode(code);
        task.setName(request.getName().trim());
        task.setDescription(request.getRemark());
        task.setTaskType(TASK_TYPE);
        task.setTaskExecuteType(taskExecuteType(parameters));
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
