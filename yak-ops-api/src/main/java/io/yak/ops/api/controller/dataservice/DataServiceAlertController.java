package io.yak.ops.api.controller.dataservice;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dataservice.api.dto.DataServiceAlertEventQuery;
import io.yak.ops.dataservice.api.dto.DataServiceAlertRuleRequest;
import io.yak.ops.dataservice.api.vo.DataServiceAlertEventVO;
import io.yak.ops.dataservice.api.vo.DataServiceAlertRuleVO;
import io.yak.ops.dataservice.service.DataServiceAlertService;

import java.util.List;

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
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "DATA_SERVICE_TAG")
@RestController
@RequiredArgsConstructor
@RequestMapping("projects/{projectCode}/data-service")
public class DataServiceAlertController extends BaseController {

    private final ProjectService projectService;
    private final DataServiceAlertService alertService;

    @Operation(summary = "listDataServiceAlertRules", description = "List alert rules of one data service")
    @GetMapping("/{id}/alert-rules")
    public Result<List<DataServiceAlertRuleVO>> listRules(
                                                          @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
                                                          @PathVariable("projectCode") long projectCode,
                                                          @PathVariable("id") long id) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(alertService.listRules(projectCode, id));
    }

    @Operation(summary = "createDataServiceAlertRule", description = "Create an alert rule for one data service")
    @PostMapping("/{id}/alert-rules")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_ALERT_RULE_CREATE)
    public Result<DataServiceAlertRuleVO> createRule(
                                                     @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
                                                     @PathVariable("projectCode") long projectCode,
                                                     @PathVariable("id") long id,
                                                     @RequestBody DataServiceAlertRuleRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(alertService.createRule(projectCode, id, request));
    }

    @Operation(summary = "updateDataServiceAlertRule", description = "Update an alert rule for one data service")
    @PutMapping("/{id}/alert-rules/{ruleId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_ALERT_RULE_UPDATE)
    public Result<DataServiceAlertRuleVO> updateRule(
                                                     @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
                                                     @PathVariable("projectCode") long projectCode,
                                                     @PathVariable("id") long id,
                                                     @PathVariable("ruleId") long ruleId,
                                                     @RequestBody DataServiceAlertRuleRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(alertService.updateRule(projectCode, id, ruleId, request));
    }

    @Operation(summary = "deleteDataServiceAlertRule", description = "Delete an alert rule for one data service")
    @DeleteMapping("/{id}/alert-rules/{ruleId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_ALERT_RULE_DELETE)
    public Result<Boolean> deleteRule(
                                      @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
                                      @PathVariable("projectCode") long projectCode,
                                      @PathVariable("id") long id,
                                      @PathVariable("ruleId") long ruleId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        alertService.deleteRule(projectCode, id, ruleId);
        return Result.success(true);
    }

    @Operation(summary = "pageDataServiceAlertEvents", description = "Page alert events in the current project")
    @GetMapping("/alert-events")
    public Result<PageInfo<DataServiceAlertEventVO>> pageEvents(
                                                                @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
                                                                @PathVariable("projectCode") long projectCode,
                                                                DataServiceAlertEventQuery query) {
        checkPageParams(query.getPageNo(), query.getPageSize());
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(PageInfo.of(alertService.pageEvents(projectCode, query)));
    }

    @Operation(summary = "getDataServiceAlertUnreadCount", description = "Count unacknowledged alert events")
    @GetMapping("/alert-events/unread-count")
    public Result<Long> unreadCount(
                                    @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
                                    @PathVariable("projectCode") long projectCode,
                                    @RequestParam(value = "apiId", required = false) Long apiId) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(alertService.unreadCount(projectCode, apiId));
    }

    @Operation(summary = "acknowledgeDataServiceAlertEvent", description = "Acknowledge one alert event")
    @PutMapping("/alert-events/{eventId}/acknowledge")
    public Result<Boolean> acknowledgeEvent(
                                            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
                                            @PathVariable("projectCode") long projectCode,
                                            @PathVariable("eventId") long eventId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(alertService.acknowledgeEvent(projectCode, eventId));
    }

    @Operation(summary = "acknowledgeAllDataServiceAlertEvents", description = "Acknowledge all alert events")
    @PutMapping("/alert-events/acknowledge-all")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_ALERT_EVENT_ACKNOWLEDGE)
    public Result<Integer> acknowledgeAllEvents(
                                                @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
                                                @PathVariable("projectCode") long projectCode,
                                                @RequestParam(value = "apiId", required = false) Long apiId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(alertService.acknowledgeAll(projectCode, apiId));
    }
}
