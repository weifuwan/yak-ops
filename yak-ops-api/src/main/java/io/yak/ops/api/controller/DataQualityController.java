package io.yak.ops.api.controller;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.dto.dataquality.DataQualityIssueHandlingRequest;
import io.yak.ops.api.dto.dataquality.DataQualityMonitorRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleBatchGenerateRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleBatchStatusRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleRequest;
import io.yak.ops.api.dto.dataquality.DataQualityTagAssignmentRequest;
import io.yak.ops.api.dto.dataquality.DataQualityTagRequest;
import io.yak.ops.api.service.DataQualityExecutionService;
import io.yak.ops.api.service.DataQualityIssueHandlingService;
import io.yak.ops.api.service.DataQualityMetadataService;
import io.yak.ops.api.service.DataQualityMonitorService;
import io.yak.ops.api.service.DataQualityRuleService;
import io.yak.ops.api.service.DataQualityTagService;
import io.yak.ops.api.service.DataQualityTemplateService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.utils.Result;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityIssueHandlingVO;
import io.yak.ops.api.vo.DataQualityMonitorVO;
import io.yak.ops.api.vo.DataQualityOverviewVO;
import io.yak.ops.api.vo.DataQualityRuleExecutionVO;
import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.api.vo.DataQualityRuleVO;
import io.yak.ops.api.vo.DataQualityRunRecordVO;
import io.yak.ops.api.vo.DataQualityTableVO;
import io.yak.ops.api.vo.DataQualityTagVO;
import io.yak.ops.api.vo.DataSourceSimpleInfoVO;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.User;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/projects/{projectCode}/data-quality")
public class DataQualityController extends BaseController {

    private final DataQualityMetadataService metadataService;
    private final DataQualityTemplateService templateService;
    private final DataQualityRuleService ruleService;
    private final DataQualityMonitorService monitorService;
    private final DataQualityExecutionService executionService;
    private final DataQualityIssueHandlingService issueHandlingService;
    private final DataQualityTagService tagService;

    @GetMapping("/tags")
    public Result<List<DataQualityTagVO>> listTags(
                                                   @RequestAttribute(Constants.SESSION_USER) User user,
                                                   @PathVariable long projectCode) {
        return Result.success(tagService.listTags(user, projectCode));
    }

    @PostMapping("/tags")
    @Operation(summary = "createDataQualityTag", description = "Create a data quality tag")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_TAG_CREATE)
    public Result<DataQualityTagVO> createTag(
                                              @RequestAttribute(Constants.SESSION_USER) User user,
                                              @PathVariable long projectCode,
                                              @RequestBody DataQualityTagRequest request) {
        return Result.success(tagService.createTag(user, projectCode, request));
    }

    @DeleteMapping("/tags/{id}")
    @Operation(summary = "deleteDataQualityTag", description = "Delete a data quality tag")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_TAG_DELETE)
    public Result<Void> deleteTag(
                                  @RequestAttribute(Constants.SESSION_USER) User user,
                                  @PathVariable long projectCode,
                                  @PathVariable long id) {
        tagService.deleteTag(user, projectCode, id);
        return Result.success();
    }

    @Operation(summary = "查询已成功发布模型表的 Doris 数据源")
    @GetMapping("/datasources")
    public Result<List<DataSourceSimpleInfoVO>> listPublishedDataSources(
                                                                        @RequestAttribute(Constants.SESSION_USER) User user,
                                                                        @PathVariable long projectCode) {
        return Result.success(metadataService.listPublishedDataSources(user, projectCode));
    }

    @GetMapping("/tables")
    public Result<PageInfo<DataQualityTableVO>> listTables(
                                                           @RequestAttribute(Constants.SESSION_USER) User user,
                                                           @PathVariable long projectCode,
                                                           @RequestParam(defaultValue = "1") int pageNo,
                                                           @RequestParam(defaultValue = "20") int pageSize,
                                                           @RequestParam(required = false) String keyword,
                                                           @RequestParam(required = false) Integer datasourceId,
                                                           @RequestParam(required = false) String owner,
                                                           @RequestParam(required = false) Boolean unconfiguredOnly,
                                                           @RequestParam(required = false) Boolean unenabledRuleOnly,
                                                           @RequestParam(required = false) Boolean monitorMissingOnly) {
        checkPageParams(pageNo, pageSize);
        return Result.success(metadataService.listPublishedTables(
                user, projectCode, pageNo, pageSize, keyword, datasourceId, owner,
                unconfiguredOnly, unenabledRuleOnly, monitorMissingOnly));
    }

    @GetMapping("/tables/{dimensionTableId}")
    public Result<DataQualityTableVO> getTable(
                                               @RequestAttribute(Constants.SESSION_USER) User user,
                                               @PathVariable long projectCode,
                                               @PathVariable String dimensionTableId) {
        return Result.success(metadataService.getPublishedTable(user, projectCode, dimensionTableId));
    }

    @GetMapping("/rule-templates")
    public Result<List<DataQualityRuleTemplateVO>> listRuleTemplates(
                                                                     @RequestAttribute(Constants.SESSION_USER) User user,
                                                                     @PathVariable long projectCode) {
        return Result.success(templateService.listTemplates(user, projectCode));
    }

    @GetMapping("/rules")
    public Result<PageInfo<DataQualityRuleVO>> listRules(
                                                         @RequestAttribute(Constants.SESSION_USER) User user,
                                                         @PathVariable long projectCode,
                                                         @RequestParam(defaultValue = "1") int pageNo,
                                                         @RequestParam(defaultValue = "20") int pageSize,
                                                         @RequestParam(required = false) String keyword,
                                                         @RequestParam(required = false) String tableKeyword,
                                                         @RequestParam(required = false) String templateCode,
                                                         @RequestParam(required = false) DataQualityRuleScope ruleScope,
                                                         @RequestParam(required = false) DataQualitySeverity severity,
                                                         @RequestParam(required = false) DataQualityQualityDimension qualityDimension,
                                                         @RequestParam(required = false) Boolean enabled,
                                                         @RequestParam(required = false) Integer datasourceId,
                                                         @RequestParam(required = false) String dimensionTableId,
                                                         @RequestParam(required = false) Long monitorId,
                                                         @RequestParam(required = false) Boolean linked,
                                                         @RequestParam(required = false) Long tagId) {
        checkPageParams(pageNo, pageSize);
        return Result.success(ruleService.listRules(user, projectCode, pageNo, pageSize, keyword,
                tableKeyword, templateCode, ruleScope, severity, qualityDimension, enabled,
                datasourceId, dimensionTableId, monitorId, linked, tagId));
    }

    @GetMapping("/rules/{id}")
    public Result<DataQualityRuleVO> getRule(
                                             @RequestAttribute(Constants.SESSION_USER) User user,
                                             @PathVariable long projectCode,
                                             @PathVariable long id) {
        return Result.success(ruleService.getRule(user, projectCode, id));
    }

    @PostMapping("/rules")
    @Operation(summary = "createDataQualityRule", description = "Create a data quality rule")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_RULE_CREATE)
    public Result<DataQualityRuleVO> createRule(
                                                @RequestAttribute(Constants.SESSION_USER) User user,
                                                @PathVariable long projectCode,
                                                @RequestBody DataQualityRuleRequest request) {
        return Result.success(ruleService.createRule(user, projectCode, request));
    }

    @PutMapping("/rules/{id}")
    @Operation(summary = "updateDataQualityRule", description = "Update a data quality rule")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_RULE_UPDATE)
    public Result<DataQualityRuleVO> updateRule(
                                                @RequestAttribute(Constants.SESSION_USER) User user,
                                                @PathVariable long projectCode,
                                                @PathVariable long id,
                                                @RequestBody DataQualityRuleRequest request) {
        return Result.success(ruleService.updateRule(user, projectCode, id, request));
    }

    @DeleteMapping("/rules/{id}")
    @Operation(summary = "deleteDataQualityRule", description = "Delete a data quality rule")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_RULE_DELETE)
    public Result<Void> deleteRule(
                                   @RequestAttribute(Constants.SESSION_USER) User user,
                                   @PathVariable long projectCode,
                                   @PathVariable long id) {
        ruleService.deleteRule(user, projectCode, id);
        return Result.success();
    }

    @PostMapping("/rules/batch-status")
    @Operation(summary = "updateDataQualityRuleStatus", description = "Batch enable or disable quality rules")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_RULE_STATUS)
    public Result<Void> updateRuleStatus(
                                         @RequestAttribute(Constants.SESSION_USER) User user,
                                         @PathVariable long projectCode,
                                         @RequestBody DataQualityRuleBatchStatusRequest request) {
        ruleService.updateBatchStatus(user, projectCode, request);
        return Result.success();
    }

    @PostMapping("/rules/batch-tags")
    @Operation(summary = "updateDataQualityRuleTags", description = "Batch add or remove tags for quality rules")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_RULE_TAG_UPDATE)
    public Result<Void> updateRuleTags(
                                       @RequestAttribute(Constants.SESSION_USER) User user,
                                       @PathVariable long projectCode,
                                       @RequestBody DataQualityTagAssignmentRequest request) {
        tagService.updateRuleTags(user, projectCode, request);
        return Result.success();
    }

    @PostMapping("/rules/batch-generate")
    @Operation(summary = "batchGenerateDataQualityRules", description = "Batch generate quality rules from one template")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_RULE_BATCH_GENERATE)
    public Result<Map<String, Object>> batchGenerateRules(
                                                          @RequestAttribute(Constants.SESSION_USER) User user,
                                                          @PathVariable long projectCode,
                                                          @RequestBody DataQualityRuleBatchGenerateRequest request) {
        return Result.success(ruleService.batchGenerateRules(user, projectCode, request));
    }

    @GetMapping("/monitors")
    public Result<PageInfo<DataQualityMonitorVO>> listMonitors(
                                                               @RequestAttribute(Constants.SESSION_USER) User user,
                                                               @PathVariable long projectCode,
                                                               @RequestParam(defaultValue = "1") int pageNo,
                                                               @RequestParam(defaultValue = "20") int pageSize,
                                                               @RequestParam(required = false) String keyword,
                                                               @RequestParam(required = false) String tableKeyword,
                                                               @RequestParam(required = false) Integer datasourceId,
                                                               @RequestParam(required = false) String owner,
                                                               @RequestParam(required = false) String dimensionTableId,
                                                               @RequestParam(required = false) Long tagId) {
        checkPageParams(pageNo, pageSize);
        return Result.success(monitorService.listMonitors(user, projectCode, pageNo, pageSize,
                keyword, tableKeyword, datasourceId, owner, dimensionTableId, tagId));
    }

    @GetMapping("/monitors/{id}")
    public Result<DataQualityMonitorVO> getMonitor(
                                                   @RequestAttribute(Constants.SESSION_USER) User user,
                                                   @PathVariable long projectCode,
                                                   @PathVariable long id) {
        return Result.success(monitorService.getMonitor(user, projectCode, id));
    }

    @PostMapping("/monitors")
    @Operation(summary = "createDataQualityMonitor", description = "Create a data quality monitor")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_CREATE)
    public Result<DataQualityMonitorVO> createMonitor(
                                                      @RequestAttribute(Constants.SESSION_USER) User user,
                                                      @PathVariable long projectCode,
                                                      @RequestBody DataQualityMonitorRequest request) {
        return Result.success(monitorService.createMonitor(user, projectCode, request));
    }

    @PutMapping("/monitors/{id}")
    @Operation(summary = "updateDataQualityMonitor", description = "Update a data quality monitor")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_UPDATE)
    public Result<DataQualityMonitorVO> updateMonitor(
                                                      @RequestAttribute(Constants.SESSION_USER) User user,
                                                      @PathVariable long projectCode,
                                                      @PathVariable long id,
                                                      @RequestBody DataQualityMonitorRequest request) {
        return Result.success(monitorService.updateMonitor(user, projectCode, id, request));
    }

    @DeleteMapping("/monitors/{id}")
    @Operation(summary = "deleteDataQualityMonitor", description = "Delete a data quality monitor")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_DELETE)
    public Result<Void> deleteMonitor(
                                      @RequestAttribute(Constants.SESSION_USER) User user,
                                      @PathVariable long projectCode,
                                      @PathVariable long id) {
        monitorService.deleteMonitor(user, projectCode, id);
        return Result.success();
    }

    @PostMapping("/monitors/batch-tags")
    @Operation(summary = "updateDataQualityMonitorTags", description = "Batch add or remove tags for quality monitors")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_TAG_UPDATE)
    public Result<Void> updateMonitorTags(
                                          @RequestAttribute(Constants.SESSION_USER) User user,
                                          @PathVariable long projectCode,
                                          @RequestBody DataQualityTagAssignmentRequest request) {
        tagService.updateMonitorTags(user, projectCode, request);
        return Result.success();
    }

    @PostMapping("/monitors/{id}/run")
    @Operation(summary = "runDataQualityMonitor", description = "Trigger a manual data quality monitor run")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_RUN)
    public Result<DataQualityExecutionVO> runMonitor(
                                                     @RequestAttribute(Constants.SESSION_USER) User user,
                                                     @PathVariable long projectCode,
                                                     @PathVariable long id,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate businessDate) {
        return Result.success(monitorService.runMonitor(user, projectCode, id, businessDate));
    }

    @GetMapping("/executions")
    public Result<PageInfo<DataQualityExecutionVO>> listExecutions(
                                                                   @RequestAttribute(Constants.SESSION_USER) User user,
                                                                   @PathVariable long projectCode,
                                                                   @RequestParam(defaultValue = "1") int pageNo,
                                                                   @RequestParam(defaultValue = "20") int pageSize,
                                                                   @RequestParam(required = false) Long monitorId,
                                                                   @RequestParam(required = false) String dimensionTableId,
                                                                   @RequestParam(required = false) Integer datasourceId,
                                                                   @RequestParam(required = false) String keyword,
                                                                   @RequestParam(required = false) DataQualityExecutionStatus executionStatus,
                                                                   @RequestParam(required = false) DataQualityCheckResult checkResult,
                                                                   @RequestParam(required = false) DataQualityTriggerType triggerType,
                                                                   @RequestParam(required = false) Boolean hasUnhandledIssue,
                                                                   @RequestParam(required = false) Long tagId,
                                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
                                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {
        checkPageParams(pageNo, pageSize);
        return Result.success(executionService.listExecutions(user, projectCode, pageNo, pageSize,
                monitorId, dimensionTableId, datasourceId, keyword, executionStatus, checkResult,
                triggerType, hasUnhandledIssue, tagId, startTime, endTime));
    }

    @GetMapping("/executions/{executionNo}")
    public Result<DataQualityExecutionVO> getExecution(
                                                       @RequestAttribute(Constants.SESSION_USER) User user,
                                                       @PathVariable long projectCode,
                                                       @PathVariable String executionNo) {
        return Result.success(executionService.getExecution(user, projectCode, executionNo));
    }

    @GetMapping("/rule-executions")
    public Result<PageInfo<DataQualityRunRecordVO>> listRuleExecutions(
                                                                       @RequestAttribute(Constants.SESSION_USER) User user,
                                                                       @PathVariable long projectCode,
                                                                       @RequestParam(defaultValue = "1") int pageNo,
                                                                       @RequestParam(defaultValue = "20") int pageSize,
                                                                       @RequestParam(required = false) Long ruleId,
                                                                       @RequestParam(required = false) Long monitorId,
                                                                       @RequestParam(required = false) String dimensionTableId,
                                                                       @RequestParam(required = false) Integer datasourceId,
                                                                       @RequestParam(required = false) String ruleKeyword,
                                                                       @RequestParam(required = false) String tableKeyword,
                                                                       @RequestParam(required = false) String templateCode,
                                                                       @RequestParam(required = false) DataQualityQualityDimension qualityDimension,
                                                                       @RequestParam(required = false) DataQualityCheckResult checkResult,
                                                                       @RequestParam(required = false) DataQualityIssueDisposition issueDisposition,
                                                                       @RequestParam(required = false) DataQualityHandleStatus handleStatus,
                                                                       @RequestParam(required = false) Boolean problemOnly,
                                                                       @RequestParam(required = false) DataQualitySeverity severity,
                                                                       @RequestParam(required = false) DataQualityRuleScope ruleScope,
                                                                       @RequestParam(required = false) Long tagId,
                                                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
                                                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {
        checkPageParams(pageNo, pageSize);
        return Result.success(executionService.listRuleExecutions(user, projectCode, pageNo, pageSize,
                ruleId, monitorId, dimensionTableId, datasourceId, ruleKeyword, tableKeyword,
                templateCode, qualityDimension, checkResult, issueDisposition, handleStatus, problemOnly,
                severity, ruleScope, tagId, startTime, endTime));
    }

    @PostMapping("/rule-executions/{id}/handling")
    @Operation(summary = "handleDataQualityIssue", description = "Record handling for a quality issue")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_ISSUE_HANDLE)
    public Result<DataQualityRuleExecutionVO> handleIssue(
                                                          @RequestAttribute(Constants.SESSION_USER) User user,
                                                          @PathVariable long projectCode,
                                                          @PathVariable long id,
                                                          @RequestBody DataQualityIssueHandlingRequest request) {
        return Result.success(issueHandlingService.handleIssue(user, projectCode, id, request));
    }

    @GetMapping("/rule-executions/{id}/handling")
    public Result<List<DataQualityIssueHandlingVO>> listHandling(
                                                                 @RequestAttribute(Constants.SESSION_USER) User user,
                                                                 @PathVariable long projectCode,
                                                                 @PathVariable long id) {
        return Result.success(issueHandlingService.listHandling(user, projectCode, id));
    }

    @GetMapping("/rules/{id}/executions")
    public Result<PageInfo<DataQualityRunRecordVO>> listRuleHistory(
                                                                    @RequestAttribute(Constants.SESSION_USER) User user,
                                                                    @PathVariable long projectCode,
                                                                    @PathVariable long id,
                                                                    @RequestParam(defaultValue = "1") int pageNo,
                                                                    @RequestParam(defaultValue = "20") int pageSize,
                                                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
                                                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {
        checkPageParams(pageNo, pageSize);
        return Result.success(executionService.getRuleHistory(user, projectCode, id, pageNo, pageSize,
                startTime, endTime));
    }

    @GetMapping("/overview")
    public Result<DataQualityOverviewVO> overview(
                                                  @RequestAttribute(Constants.SESSION_USER) User user,
                                                  @PathVariable long projectCode,
                                                  @RequestParam(required = false) Integer datasourceId,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate startDate,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate endDate,
                                                  @RequestParam(required = false) String dimensionTableId) {
        return Result.success(executionService.getOverview(user, projectCode, datasourceId,
                startDate, endDate, dimensionTableId));
    }
}
