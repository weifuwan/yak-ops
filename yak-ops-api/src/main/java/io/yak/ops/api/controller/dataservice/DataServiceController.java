package io.yak.ops.api.controller.dataservice;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dataservice.api.dto.DataServiceApiRequest;
import io.yak.ops.dataservice.api.dto.DataServiceSqlPrecheckRequest;
import io.yak.ops.dataservice.api.vo.DataServiceApiVO;
import io.yak.ops.dataservice.service.DataServiceApiService;
import io.yak.ops.dataservice.service.DataServicePrecheckService;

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
public class DataServiceController extends BaseController {

    private final ProjectService projectService;
    private final DataServiceApiService apiService;
    private final DataServicePrecheckService precheckService;

    @Operation(summary = "listDataServices", description = "List data services in the current project")
    @GetMapping
    public Result<PageInfo<DataServiceApiVO>> listApis(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "enabled", required = false) Boolean enabled,
            @RequestParam(value = "authMode", required = false) String authMode,
            @RequestParam(value = "directory", required = false) String directory,
            @RequestParam(value = "pageNo", defaultValue = "1") int pageNo,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize) {
        checkPageParams(pageNo, pageSize);
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        boolean includePrivate = projectService.hasProjectWritePermission(loginUser, projectCode);
        return Result.success(PageInfo.of(apiService.listApis(
                projectCode, keyword, enabled, authMode, directory,
                loginUser.getUserName(), includePrivate, pageNo, pageSize)));
    }

    @Operation(summary = "listDataServiceDirectories", description = "List data service directories in the current project")
    @GetMapping("/directories")
    public Result<List<String>> listDirectories(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        boolean includePrivate = projectService.hasProjectWritePermission(loginUser, projectCode);
        return Result.success(apiService.listDirectories(
                projectCode, loginUser.getUserName(), includePrivate));
    }

    @Operation(summary = "precheckDataServiceSql", description = "Validate SQL and datasource before saving")
    @PostMapping("/precheck")
    public Result<Map<String, Object>> precheck(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @RequestBody DataServiceSqlPrecheckRequest request) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(precheckService.precheck(projectCode, request));
    }

    @Operation(summary = "getDataService", description = "Get data service detail")
    @GetMapping("/{id}")
    public Result<DataServiceApiVO> getApi(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(apiService.getApi(projectCode, id));
    }

    @Operation(summary = "createDataService", description = "Create data service")
    @PostMapping
    @OperatorLog(auditType = AuditType.DATA_SERVICE_API_CREATE)
    public Result<DataServiceApiVO> createApi(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @RequestBody DataServiceApiRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(apiService.createApi(projectCode, request));
    }

    @Operation(summary = "updateDataService", description = "Update data service")
    @PutMapping("/{id}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_API_UPDATE)
    public Result<DataServiceApiVO> updateApi(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestBody DataServiceApiRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(apiService.updateApi(projectCode, id, request));
    }

    @Operation(summary = "setDataServiceEnabled", description = "Enable or disable data service")
    @PutMapping("/{id}/enabled")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_API_UPDATE)
    public Result<DataServiceApiVO> setEnabled(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestParam("enabled") boolean enabled) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(apiService.setEnabled(projectCode, id, enabled));
    }

    @Operation(summary = "deleteDataService", description = "Delete data service")
    @DeleteMapping("/{id}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_API_DELETE)
    public Result<Boolean> deleteApi(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        apiService.deleteApi(projectCode, id);
        return Result.success(true);
    }
}
