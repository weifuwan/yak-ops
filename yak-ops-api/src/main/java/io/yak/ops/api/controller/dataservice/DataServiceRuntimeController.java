package io.yak.ops.api.controller.dataservice;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.service.impl.DataServiceRuntimeClient;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dataservice.api.dto.DataServiceLogQuery;
import io.yak.ops.dataservice.api.dto.DataServiceRuntimePolicyRequest;
import io.yak.ops.dataservice.api.vo.DataServiceInvocationRecordVO;
import io.yak.ops.dataservice.api.vo.DataServiceOverviewVO;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.dataservice.api.vo.DataServiceRuntimeStatusVO;
import io.yak.ops.dataservice.service.DataServiceObservabilityService;
import io.yak.ops.dataservice.service.DataServiceRuntimeService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "DATA_SERVICE_TAG")
@RestController
@RequiredArgsConstructor
@RequestMapping("projects/{projectCode}/data-service")
public class DataServiceRuntimeController extends BaseController {

    private final ProjectService projectService;
    private final DataServiceRuntimeService runtimeService;
    private final DataServiceRuntimeClient runtimeClient;
    private final DataServiceObservabilityService observabilityService;

    @Operation(summary = "getDataServiceRuntime", description = "Get data service runtime status and metrics")
    @GetMapping("/{id}/runtime")
    public Result<DataServiceRuntimeStatusVO> runtimeStatus(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(runtimeClient.runtimeStatus(projectCode, id));
    }

    @Operation(summary = "updateDataServiceRuntime", description = "Update data service runtime policy")
    @PutMapping("/{id}/runtime")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_RUNTIME_UPDATE)
    public Result<DataServiceRuntimeStatusVO> updateRuntime(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestBody DataServiceRuntimePolicyRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(runtimeService.updatePolicy(projectCode, id, request));
    }

    @Operation(summary = "testDataService", description = "Test invoke a data service")
    @PostMapping("/{id}/test")
    public Result<DataServiceQueryResponse> test(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestBody(required = false) Map<String, String> parameters) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(runtimeClient.test(projectCode, id, parameters));
    }

    @Operation(summary = "pageDataServiceLogs", description = "Page and filter data service invocation logs")
    @GetMapping("/logs")
    public Result<PageInfo<DataServiceInvocationRecordVO>> pageLogs(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            DataServiceLogQuery query) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        checkPageParams(query.getPageNo(), query.getPageSize());
        return Result.success(PageInfo.of(observabilityService.pageLogs(projectCode, query)));
    }

    @Operation(summary = "listRecentDataServiceLogs", description = "List recent data service invocation logs")
    @GetMapping("/logs/recent")
    public Result<List<DataServiceInvocationRecordVO>> recentLogs(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @RequestParam(value = "limit", defaultValue = "200") int limit) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(observabilityService.recentLogs(projectCode, null, limit));
    }

    @Operation(summary = "listDataServiceLogs", description = "List recent invocation logs for one data service")
    @GetMapping("/{id}/logs")
    public Result<List<DataServiceInvocationRecordVO>> logsByApi(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestParam(value = "limit", defaultValue = "50") int limit) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(observabilityService.recentLogs(projectCode, id, limit));
    }

    @Operation(summary = "getDataServiceMetrics", description = "Get invocation trend and distribution for one data service")
    @GetMapping("/{id}/metrics")
    public Result<DataServiceOverviewVO> apiMetrics(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestParam(value = "range", defaultValue = "24h") String range) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(observabilityService.apiOverview(projectCode, id, range));
    }

    @Operation(summary = "getDataServiceOverview", description = "Get data service invocation overview")
    @GetMapping("/overview")
    public Result<DataServiceOverviewVO> overview(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @RequestParam(value = "range", defaultValue = "24h") String range) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(observabilityService.overview(projectCode, range));
    }
}
