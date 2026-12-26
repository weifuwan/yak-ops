package io.yak.ops.server.master.runner;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.Environment;
import io.yak.ops.dao.entity.Project;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.TaskDefinition;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.repository.IEnvironmentDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.utils.EnvironmentUtils;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.TaskPluginManager;
import io.yak.ops.plugin.task.api.enums.DataType;
import io.yak.ops.plugin.task.api.enums.Direct;
import io.yak.ops.plugin.task.api.model.Property;
import io.yak.ops.plugin.task.api.parameters.AbstractParameters;
import io.yak.ops.plugin.task.api.parameters.resource.AbstractResourceParameters;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.api.parameters.resource.ResourceParametersHelper;
import io.yak.ops.plugin.task.api.utils.MapUtils;
import io.yak.ops.plugin.task.api.utils.VarPoolUtils;
import io.yak.ops.server.master.config.MasterConfig;
import io.yak.ops.server.master.engine.graph.IWorkflowExecutionGraph;
import io.yak.ops.server.master.engine.task.execution.ITaskExecution;
import io.yak.ops.server.master.engine.task.execution.TaskExecutionContextBuilder;
import io.yak.ops.server.master.engine.task.execution.TaskExecutionContextCreateRequest;
import io.yak.ops.service.dataquality.DataQualityMonitorExecutionService;
import io.yak.ops.service.expand.CuringParamsService;
import io.yak.ops.service.process.ProcessService;

import org.apache.commons.lang3.StringUtils;

import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class TaskExecutionContextFactory {

    @Autowired
    private ProcessService processService;

    @Autowired
    private CuringParamsService curingParamsService;

    @Autowired
    private MasterConfig masterConfig;

    @Autowired
    private IEnvironmentDao environmentDao;

    @Autowired
    private QualityExecutionDao qualityExecutionDao;

    @Autowired
    private DataQualityMonitorExecutionService qualityMonitorExecutionService;

    public TaskExecutionContext createTaskExecutionContext(TaskExecutionContextCreateRequest request) {
        final TaskInstance taskInstance = request.getTaskInstance();
        final WorkflowInstance workflowInstance = request.getWorkflowInstance();
        final WorkflowDefinition workflowDefinition = request.getWorkflowDefinition();
        final Project project = request.getProject();

        final List<Property> varPools =
                generateTaskInstanceVarPool(workflowInstance, request.getTaskDefinition(),
                        request.getWorkflowExecutionGraph());
        taskInstance.setVarPool(VarPoolUtils.serializeVarPool(varPools));
        final Map<String, Property> rawPrepareParams =
                getPrepareParams(taskInstance, workflowInstance, workflowDefinition, project);
        final Map<String, Property> prepareParams =
                rawPrepareParams == null ? new HashMap<>() : new HashMap<>(rawPrepareParams);
        final String effectiveTaskParams = resolveTaskParams(taskInstance, workflowInstance,
                workflowDefinition, prepareParams);

        TaskExecutionContext context = TaskExecutionContextBuilder.get()
                .buildWorkflowInstanceHost(masterConfig.getMasterAddress())
                .buildTaskInstanceRelatedInfo(taskInstance)
                .buildEnvironmentConfig(getEnvironmentConfigFromDB(taskInstance).orElse(null))
                .buildTaskDefinitionRelatedInfo(request.getTaskDefinition())
                .buildProcessInstanceRelatedInfo(request.getWorkflowInstance())
                .buildResourceParameters(getResourceParameters(taskInstance, effectiveTaskParams))
                // todo: use TaskRuntimeParameters to replace Map<String, Property> in TaskExecutionContext
                .buildPrepareParams(prepareParams)
                .create();
        context.setTaskParams(effectiveTaskParams);
        return context;
    }

    private String resolveTaskParams(final TaskInstance taskInstance, final WorkflowInstance workflowInstance,
                                     final WorkflowDefinition workflowDefinition,
                                     final Map<String, Property> prepareParams) {
        if (!"DATA_QUALITY".equals(taskInstance.getTaskType())) {
            return taskInstance.getTaskParams();
        }
        Property executionNo = prepareParams.get("qualityExecutionNo");
        if (executionNo != null && StringUtils.isNotBlank(executionNo.getValue())) {
            String snapshot = qualityExecutionDao.queryTaskParamsSnapshotByExecutionNo(
                    executionNo.getValue().trim(), taskInstance.getProjectCode());
            return StringUtils.isBlank(snapshot) ? taskInstance.getTaskParams() : snapshot;
        }
        Long monitorId = extractMonitorId(taskInstance.getTaskParams());
        if (monitorId == null || taskInstance.getProjectCode() == null) {
            return taskInstance.getTaskParams();
        }
        Date businessDate = workflowInstance.getScheduleTime() == null
                ? new Date()
                : workflowInstance.getScheduleTime();
        String operatorName = StringUtils.defaultIfBlank(workflowInstance.getExecutorName(), "workflow");
        QualityExecutionPO execution = qualityMonitorExecutionService.prepareWorkflowTaskExecution(
                taskInstance.getProjectCode(), monitorId, workflowDefinition.getCode(),
                taskInstance.getTaskCode(), workflowInstance.getId(), taskInstance.getId(),
                businessDate, operatorName);
        prepareParams.put("qualityExecutionNo", new Property("qualityExecutionNo", Direct.IN,
                DataType.VARCHAR, execution.getExecutionNo()));
        String snapshot = execution.getTaskParamsSnapshot();
        return StringUtils.isBlank(snapshot) ? taskInstance.getTaskParams() : snapshot;
    }

    private Long extractMonitorId(final String taskParams) {
        if (StringUtils.isBlank(taskParams)) {
            return null;
        }
        try {
            JsonNode root = JSONUtils.parseObject(taskParams);
            if (root == null || !root.isObject()) {
                return null;
            }
            JsonNode rules = root.get("rules");
            if (rules != null && rules.isArray() && rules.size() > 0) {
                return null;
            }
            if (root.hasNonNull("datasource") || root.hasNonNull("table")) {
                return null;
            }
            JsonNode monitorId = root.get("monitorId");
            if (monitorId == null || monitorId.isNull()) {
                return null;
            }
            if (monitorId.isNumber()) {
                long value = monitorId.asLong();
                return value > 0 ? value : null;
            }
            String text = monitorId.asText("").trim();
            if (text.isEmpty()) {
                return null;
            }
            long value = Long.parseLong(text);
            return value > 0 ? value : null;
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private ResourceParametersHelper getResourceParameters(final TaskInstance taskInstance,
                                                           final String taskParams) {
        final ResourceParametersHelper resourceParameters = TaskPluginManager.getTaskChannel(taskInstance.getTaskType())
                .parseParameters(taskParams)
                .getResources();
        if (resourceParameters != null) {
            // todo: add DataSourceParametersAssembler to assemble DataSourceParameters
            resourceParameters.getResourceMap().forEach((type, map) -> {
                switch (type) {
                    case DATASOURCE:
                        assembleDataSourceParameters(map);
                        break;
                    default:
                        break;
                }
            });
        }
        return resourceParameters;
    }

    private void assembleDataSourceParameters(Map<Integer, AbstractResourceParameters> map) {
        if (MapUtils.isEmpty(map)) {
            return;
        }

        map.forEach((code, parameters) -> {
            DataSource datasource = processService.findDataSourceById(code);
            if (Objects.isNull(datasource)) {
                return;
            }
            DataSourceParameters dataSourceParameters = new DataSourceParameters();
            dataSourceParameters.setType(datasource.getType());
            dataSourceParameters.setConnectionParams(datasource.getConnectionParams());
            map.put(code, dataSourceParameters);
        });
    }

    private Map<String, Property> getPrepareParams(final TaskInstance taskInstance,
                                                   final WorkflowInstance workflowInstance,
                                                   final WorkflowDefinition workflowDefinition,
                                                   final Project project) {
        final AbstractParameters baseParam = TaskPluginManager.parseTaskParameters(
                taskInstance.getTaskType(),
                taskInstance.getTaskParams());

        return curingParamsService.paramParsingPreparation(
                taskInstance,
                baseParam,
                workflowInstance,
                project.getName(),
                workflowDefinition.getName());
    }

    private Optional<String> getEnvironmentConfigFromDB(final TaskInstance taskInstance) {
        if (EnvironmentUtils.isEnvironmentCodeEmpty(taskInstance.getEnvironmentCode())) {
            return Optional.empty();
        }
        final Optional<Environment> environmentOptional =
                environmentDao.queryByEnvironmentCode(taskInstance.getEnvironmentCode());
        if (!environmentOptional.isPresent()) {
            throw new IllegalArgumentException("Cannot find the environment: " + taskInstance.getEnvironmentCode());
        }
        return Optional.ofNullable(environmentOptional.get().getConfig());
    }

    // The predecessors of the task instance will be used to generate the var pool.
    // In execute-task(TASK_ONLY) scenario, the predecessor might be outside current execution sub-graph.
    // For this case, fallback to workflow varPool to keep compatibility with historical behavior.
    private List<Property> generateTaskInstanceVarPool(WorkflowInstance workflowInstance,
                                                       TaskDefinition taskDefinition,
                                                       IWorkflowExecutionGraph workflowExecutionGraph) {
        final boolean isStartNode = workflowExecutionGraph.getStartNodes()
                .stream()
                .anyMatch(node -> node.getTaskDefinition().getCode() == taskDefinition.getCode());
        if (isStartNode) {
            return VarPoolUtils.deserializeVarPool(workflowInstance.getVarPool());
        }

        List<String> varPoolsFromPredecessors = workflowExecutionGraph.getPredecessors(taskDefinition.getName())
                .stream()
                .filter(ITaskExecution::isTaskInstanceInitialized)
                .map(ITaskExecution::getTaskInstance)
                .sorted(Comparator.comparing(TaskInstance::getEndTime, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(TaskInstance::getVarPool)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toList());
        return VarPoolUtils.mergeVarPoolJsonString(varPoolsFromPredecessors);
    }

}
