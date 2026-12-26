package io.yak.ops.api.controller.dataservice;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dataservice.api.vo.DataServiceVersionDiffVO;
import io.yak.ops.dataservice.api.vo.DataServiceVersionVO;
import io.yak.ops.dataservice.service.DataServiceVersionService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "DATA_SERVICE_TAG")
@RestController
@RequiredArgsConstructor
@RequestMapping("projects/{projectCode}/data-service")
public class DataServiceVersionController extends BaseController {

    private final ProjectService projectService;
    private final DataServiceVersionService versionService;

    @Operation(summary = "listDataServiceVersions", description = "List version history for a data service")
    @GetMapping("/{id}/versions")
    public Result<List<DataServiceVersionVO>> listVersions(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(versionService.listVersions(projectCode, id));
    }

    @Operation(summary = "getDataServiceVersion", description = "Get a data service version snapshot")
    @GetMapping("/{id}/versions/{versionId}")
    public Result<DataServiceVersionVO> getVersion(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @PathVariable("versionId") long versionId) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(versionService.getVersion(projectCode, id, versionId));
    }

    @Operation(summary = "publishDataServiceVersion", description = "Publish current draft as a new version")
    @PostMapping("/{id}/publish")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_VERSION_PUBLISH)
    public Result<DataServiceVersionVO> publish(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(versionService.publish(projectCode, id));
    }

    @Operation(summary = "rollbackDataServiceVersion", description = "Rollback a data service to a version")
    @PostMapping("/{id}/versions/{versionId}/rollback")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_VERSION_ROLLBACK)
    public Result<DataServiceVersionVO> rollback(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @PathVariable("versionId") long versionId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(versionService.rollback(projectCode, id, versionId));
    }

    @Operation(summary = "offlineDataService", description = "Take a data service offline")
    @PostMapping("/{id}/offline")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_API_DISABLE)
    public Result<Boolean> offline(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        versionService.takeOffline(projectCode, id);
        return Result.success(true);
    }

    @Operation(summary = "onlineDataService", description = "Bring the published version online")
    @PostMapping("/{id}/online")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_API_ENABLE)
    public Result<Boolean> online(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        versionService.bringOnline(projectCode, id);
        return Result.success(true);
    }

    @Operation(summary = "diffDataServiceVersions", description = "Compare draft or two data service versions")
    @GetMapping("/{id}/versions/diff")
    public Result<List<DataServiceVersionDiffVO>> diff(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestParam(value = "fromVersionId", required = false) Long fromVersionId,
            @RequestParam(value = "toVersionId", required = false) Long toVersionId) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(versionService.compare(projectCode, id, fromVersionId, toVersionId));
    }
}
