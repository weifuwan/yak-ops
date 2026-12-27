package io.yak.ops.api.controller.dataservice;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dataservice.api.dto.DataServiceIpAccessRuleRequest;
import io.yak.ops.dataservice.api.dto.DataServiceKeyRequest;
import io.yak.ops.dataservice.api.vo.CreatedDataServiceKeyVO;
import io.yak.ops.dataservice.api.vo.DataServiceAccessOverviewVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessPolicyVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessRuleVO;
import io.yak.ops.dataservice.api.vo.DataServiceKeyVO;
import io.yak.ops.dataservice.service.DataServiceAccessService;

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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "DATA_SERVICE_TAG")
@RestController
@RequiredArgsConstructor
@RequestMapping("projects/{projectCode}/data-service")
public class DataServiceAccessController extends BaseController {

    private final ProjectService projectService;
    private final DataServiceAccessService accessService;

    @Operation(summary = "listDataServiceAccessOverview", description = "List data service access overview")
    @GetMapping("/access-overview")
    public Result<List<DataServiceAccessOverviewVO>> accessOverview(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(accessService.accessOverview(projectCode));
    }

    @Operation(summary = "setDataServiceAuthMode", description = "Set data service auth mode")
    @PutMapping("/{id}/auth-mode")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_UPDATE)
    public Result<String> setAuthMode(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestParam("mode") String mode) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(accessService.setAuthMode(projectCode, id, mode));
    }

    @Operation(summary = "listDataServiceKeys", description = "List API keys for a data service")
    @GetMapping("/{id}/keys")
    public Result<List<DataServiceKeyVO>> listKeys(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(accessService.listKeys(projectCode, id));
    }

    @Operation(summary = "createDataServiceKey", description = "Create API key for a data service")
    @PostMapping("/{id}/keys")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_CREATE)
    public Result<CreatedDataServiceKeyVO> createKey(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestBody DataServiceKeyRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(accessService.createKey(projectCode, id, request));
    }

    @Operation(summary = "updateDataServiceKey", description = "Update API key for a data service")
    @PutMapping("/{id}/keys/{keyId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_UPDATE)
    public Result<DataServiceKeyVO> updateKey(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @PathVariable("keyId") long keyId,
            @RequestBody DataServiceKeyRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(accessService.updateKey(projectCode, id, keyId, request));
    }

    @Operation(summary = "setDataServiceKeyEnabled", description = "Enable or disable an API key")
    @PutMapping("/{id}/keys/{keyId}/enabled")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_UPDATE)
    public Result<DataServiceKeyVO> setKeyEnabled(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @PathVariable("keyId") long keyId,
            @RequestParam("enabled") boolean enabled) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(accessService.setKeyEnabled(projectCode, id, keyId, enabled));
    }

    @Operation(summary = "rotateDataServiceKey", description = "Rotate an API key")
    @PostMapping("/{id}/keys/{keyId}/rotate")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_UPDATE)
    public Result<CreatedDataServiceKeyVO> rotateKey(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @PathVariable("keyId") long keyId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(accessService.rotateKey(projectCode, id, keyId));
    }

    @Operation(summary = "deleteDataServiceKey", description = "Delete an API key")
    @DeleteMapping("/{id}/keys/{keyId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_DELETE)
    public Result<Boolean> deleteKey(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @PathVariable("keyId") long keyId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        accessService.deleteKey(projectCode, id, keyId);
        return Result.success(true);
    }

    @Operation(summary = "getDataServiceIpAccess", description = "Get data service IP access policy")
    @GetMapping("/{id}/ip-access")
    public Result<DataServiceIpAccessPolicyVO> getIpAccess(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(accessService.getIpAccess(projectCode, id));
    }

    @Operation(summary = "setDataServiceIpAccessMode", description = "Set data service IP access mode")
    @PutMapping("/{id}/ip-access/mode")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_IP_UPDATE)
    public Result<DataServiceIpAccessPolicyVO> setIpAccessMode(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestParam("mode") String mode) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(accessService.setIpAccessMode(projectCode, id, mode));
    }

    @Operation(summary = "createDataServiceIpAccessRule", description = "Create data service IP access rule")
    @PostMapping("/{id}/ip-access/rules")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_IP_UPDATE)
    public Result<DataServiceIpAccessRuleVO> createIpAccessRule(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestBody DataServiceIpAccessRuleRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(accessService.createIpAccessRule(projectCode, id, request));
    }

    @Operation(summary = "updateDataServiceIpAccessRule", description = "Update data service IP access rule")
    @PutMapping("/{id}/ip-access/rules/{ruleId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_IP_UPDATE)
    public Result<DataServiceIpAccessRuleVO> updateIpAccessRule(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @PathVariable("ruleId") long ruleId,
            @RequestBody DataServiceIpAccessRuleRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(accessService.updateIpAccessRule(projectCode, id, ruleId, request));
    }

    @Operation(summary = "deleteDataServiceIpAccessRule", description = "Delete data service IP access rule")
    @DeleteMapping("/{id}/ip-access/rules/{ruleId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_IP_UPDATE)
    public Result<Boolean> deleteIpAccessRule(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @PathVariable("ruleId") long ruleId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        accessService.deleteIpAccessRule(projectCode, id, ruleId);
        return Result.success(true);
    }
}
