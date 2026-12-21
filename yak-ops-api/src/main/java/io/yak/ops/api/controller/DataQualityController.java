package io.yak.ops.api.controller;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.dto.dataquality.DataQualityMonitorRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleTemplateRequest;
import io.yak.ops.api.dto.dataquality.DataQualityTemplateFolderRequest;
import io.yak.ops.api.service.DataQualityExecutionService;
import io.yak.ops.api.service.DataQualityMetadataService;
import io.yak.ops.api.service.DataQualityMonitorService;
import io.yak.ops.api.service.DataQualityTemplateService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.utils.Result;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityMonitorVO;
import io.yak.ops.api.vo.DataQualityOverviewVO;
import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.api.vo.DataQualityTableVO;
import io.yak.ops.api.vo.DataQualityTaskParamsVO;
import io.yak.ops.api.vo.DataQualityTemplateFolderVO;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.User;

import java.time.LocalDateTime;
import java.util.List;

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
    private final DataQualityMonitorService monitorService;
    private final DataQualityExecutionService executionService;
    private final DataQualityTemplateService templateService;

    @GetMapping("/tables")
    public Result<PageInfo<DataQualityTableVO>> listTables(
                                                           @RequestAttribute(Constants.SESSION_USER) User user,
                                                           @PathVariable long projectCode,
                                                           @RequestParam(defaultValue = "1") int pageNo,
                                                           @RequestParam(defaultValue = "20") int pageSize,
                                                           @RequestParam(required = false) String keyword) {
        checkPageParams(pageNo, pageSize);
        return Result.success(metadataService.listPublishedTables(user, projectCode, pageNo, pageSize, keyword));
    }

    @GetMapping("/tables/{dimensionTableId}")
    public Result<DataQualityTableVO> getTable(
                                               @RequestAttribute(Constants.SESSION_USER) User user,
                                               @PathVariable long projectCode,
                                               @PathVariable String dimensionTableId) {
        return Result.success(metadataService.getPublishedTable(user, projectCode, dimensionTableId));
    }

    @GetMapping("/monitors")
    public Result<PageInfo<DataQualityMonitorVO>> listMonitors(
                                                               @RequestAttribute(Constants.SESSION_USER) User user,
                                                               @PathVariable long projectCode,
                                                               @RequestParam(defaultValue = "1") int pageNo,
                                                               @RequestParam(defaultValue = "20") int pageSize,
                                                               @RequestParam(required = false) String keyword,
                                                               @RequestParam(required = false) Boolean enabled,
                                                               @RequestParam(required = false) DataQualityCheckResult lastResult,
                                                               @RequestParam(required = false) String dimensionTableId) {
        checkPageParams(pageNo, pageSize);
        return Result.success(monitorService.listMonitors(
                user, projectCode, pageNo, pageSize, keyword, enabled, lastResult, dimensionTableId));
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
    @Operation(summary = "updateDataQualityMonitor", description = "Update a disabled data quality monitor")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_UPDATE)
    public Result<DataQualityMonitorVO> updateMonitor(
                                                      @RequestAttribute(Constants.SESSION_USER) User user,
                                                      @PathVariable long projectCode,
                                                      @PathVariable long id,
                                                      @RequestBody DataQualityMonitorRequest request) {
        return Result.success(monitorService.updateMonitor(user, projectCode, id, request));
    }

    @PostMapping("/monitors/{id}/enable")
    @Operation(summary = "enableDataQualityMonitor", description = "Enable a data quality monitor")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_ENABLE)
    public Result<DataQualityMonitorVO> enableMonitor(
                                                      @RequestAttribute(Constants.SESSION_USER) User user,
                                                      @PathVariable long projectCode,
                                                      @PathVariable long id) {
        return Result.success(monitorService.enableMonitor(user, projectCode, id));
    }

    @PostMapping("/monitors/{id}/disable")
    @Operation(summary = "disableDataQualityMonitor", description = "Disable a data quality monitor")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_DISABLE)
    public Result<DataQualityMonitorVO> disableMonitor(
                                                       @RequestAttribute(Constants.SESSION_USER) User user,
                                                       @PathVariable long projectCode,
                                                       @PathVariable long id) {
        return Result.success(monitorService.disableMonitor(user, projectCode, id));
    }

    @PostMapping("/monitors/{id}/run")
    @Operation(summary = "runDataQualityMonitor", description = "Trigger a manual data quality monitor run")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_RUN)
    public Result<DataQualityExecutionVO> runMonitor(
                                                     @RequestAttribute(Constants.SESSION_USER) User user,
                                                     @PathVariable long projectCode,
                                                     @PathVariable long id) {
        return Result.success(monitorService.runMonitor(user, projectCode, id));
    }

    @DeleteMapping("/monitors/{id}")
    @Operation(summary = "deleteDataQualityMonitor", description = "Delete a stopped data quality monitor")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_MONITOR_DELETE)
    public Result<Void> deleteMonitor(
                                      @RequestAttribute(Constants.SESSION_USER) User user,
                                      @PathVariable long projectCode,
                                      @PathVariable long id) {
        monitorService.deleteMonitor(user, projectCode, id);
        return Result.success();
    }

    @GetMapping("/monitors/{id}/task-params")
    public Result<DataQualityTaskParamsVO> monitorTaskParams(
                                                             @RequestAttribute(Constants.SESSION_USER) User user,
                                                             @PathVariable long projectCode,
                                                             @PathVariable long id) {
        return Result.success(monitorService.getTaskParams(user, projectCode, id));
    }

    @GetMapping("/templates")
    public Result<List<DataQualityRuleTemplateVO>> listTemplates(
                                                                 @RequestAttribute(Constants.SESSION_USER) User user,
                                                                 @PathVariable long projectCode,
                                                                 @RequestParam(required = false) Long folderId,
                                                                 @RequestParam(required = false) String keyword,
                                                                 @RequestParam(required = false) Boolean enabled,
                                                                 @RequestParam(required = false) Boolean unfiled) {
        return Result.success(templateService.listTemplates(
                user, projectCode, folderId, keyword, enabled, unfiled));
    }

    @PostMapping("/templates")
    @Operation(summary = "createDataQualityTemplate", description = "Create a custom quality rule template")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_TEMPLATE_CREATE)
    public Result<DataQualityRuleTemplateVO> createTemplate(
                                                            @RequestAttribute(Constants.SESSION_USER) User user,
                                                            @PathVariable long projectCode,
                                                            @RequestBody DataQualityRuleTemplateRequest request) {
        return Result.success(templateService.createTemplate(user, projectCode, request));
    }

    @PutMapping("/templates/{id}")
    @Operation(summary = "updateDataQualityTemplate", description = "Update a custom quality rule template")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_TEMPLATE_UPDATE)
    public Result<DataQualityRuleTemplateVO> updateTemplate(
                                                            @RequestAttribute(Constants.SESSION_USER) User user,
                                                            @PathVariable long projectCode,
                                                            @PathVariable long id,
                                                            @RequestBody DataQualityRuleTemplateRequest request) {
        return Result.success(templateService.updateTemplate(user, projectCode, id, request));
    }

    @DeleteMapping("/templates/{id}")
    @Operation(summary = "deleteDataQualityTemplate", description = "Delete a custom quality rule template")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_TEMPLATE_DELETE)
    public Result<Void> deleteTemplate(
                                       @RequestAttribute(Constants.SESSION_USER) User user,
                                       @PathVariable long projectCode,
                                       @PathVariable long id) {
        templateService.deleteTemplate(user, projectCode, id);
        return Result.success();
    }

    @GetMapping("/template-folders")
    public Result<List<DataQualityTemplateFolderVO>> listTemplateFolders(
                                                                         @RequestAttribute(Constants.SESSION_USER) User user,
                                                                         @PathVariable long projectCode) {
        return Result.success(templateService.listFolders(user, projectCode));
    }

    @PostMapping("/template-folders")
    @Operation(summary = "createDataQualityTemplateFolder", description = "Create a data quality template folder")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_TEMPLATE_FOLDER_CREATE)
    public Result<DataQualityTemplateFolderVO> createTemplateFolder(
                                                                    @RequestAttribute(Constants.SESSION_USER) User user,
                                                                    @PathVariable long projectCode,
                                                                    @RequestBody DataQualityTemplateFolderRequest request) {
        return Result.success(templateService.createFolder(user, projectCode, request));
    }

    @PutMapping("/template-folders/{id}")
    @Operation(summary = "updateDataQualityTemplateFolder", description = "Update a data quality template folder")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_TEMPLATE_FOLDER_UPDATE)
    public Result<DataQualityTemplateFolderVO> updateTemplateFolder(
                                                                    @RequestAttribute(Constants.SESSION_USER) User user,
                                                                    @PathVariable long projectCode,
                                                                    @PathVariable long id,
                                                                    @RequestBody DataQualityTemplateFolderRequest request) {
        return Result.success(templateService.updateFolder(user, projectCode, id, request));
    }

    @DeleteMapping("/template-folders/{id}")
    @Operation(summary = "deleteDataQualityTemplateFolder", description = "Delete an empty data quality template folder")
    @OperatorLog(auditType = AuditType.DATA_QUALITY_TEMPLATE_FOLDER_DELETE)
    public Result<Void> deleteTemplateFolder(
                                             @RequestAttribute(Constants.SESSION_USER) User user,
                                             @PathVariable long projectCode,
                                             @PathVariable long id) {
        templateService.deleteFolder(user, projectCode, id);
        return Result.success();
    }

    @GetMapping("/executions")
    public Result<PageInfo<DataQualityExecutionVO>> listExecutions(
                                                                   @RequestAttribute(Constants.SESSION_USER) User user,
                                                                   @PathVariable long projectCode,
                                                                   @RequestParam(defaultValue = "1") int pageNo,
                                                                   @RequestParam(defaultValue = "20") int pageSize,
                                                                   @RequestParam(required = false) Long monitorId,
                                                                   @RequestParam(required = false) DataQualityExecutionStatus status,
                                                                   @RequestParam(required = false) DataQualityCheckResult result,
                                                                   @RequestParam(required = false) DataQualityTriggerType triggerType,
                                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
                                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {
        checkPageParams(pageNo, pageSize);
        return Result.success(executionService.listExecutions(user, projectCode, pageNo, pageSize,
                monitorId, status, result, triggerType, startTime, endTime));
    }

    @GetMapping("/executions/{executionNo}")
    public Result<DataQualityExecutionVO> getExecution(
                                                       @RequestAttribute(Constants.SESSION_USER) User user,
                                                       @PathVariable long projectCode,
                                                       @PathVariable String executionNo) {
        return Result.success(executionService.getExecution(user, projectCode, executionNo));
    }

    @GetMapping("/overview")
    public Result<DataQualityOverviewVO> overview(
                                                  @RequestAttribute(Constants.SESSION_USER) User user,
                                                  @PathVariable long projectCode) {
        return Result.success(executionService.getOverview(user, projectCode));
    }
}
