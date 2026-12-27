package io.yak.ops.api.controller.dataservice;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dataservice.api.dto.DataServiceConsumerAccessRequest;
import io.yak.ops.dataservice.api.dto.DataServiceConsumerRequest;
import io.yak.ops.dataservice.api.dto.DataServiceIpAccessRuleRequest;
import io.yak.ops.dataservice.api.dto.DataServiceKeyRequest;
import io.yak.ops.dataservice.api.vo.CreatedDataServiceKeyVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerUsageVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessPolicyVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessRuleVO;
import io.yak.ops.dataservice.api.vo.DataServiceKeyVO;
import io.yak.ops.dataservice.service.DataServiceConsumerService;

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
@RequestMapping("projects/{projectCode}/data-service/consumers")
public class DataServiceConsumerController extends BaseController {

    private final ProjectService projectService;
    private final DataServiceConsumerService consumerService;

    @Operation(summary = "listDataServiceConsumers", description = "List data service consumers")
    @GetMapping
    public Result<List<DataServiceConsumerVO>> list(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(consumerService.listConsumers(projectCode));
    }

    @Operation(summary = "getDataServiceConsumer", description = "Get data service consumer")
    @GetMapping("/{consumerId}")
    public Result<DataServiceConsumerVO> get(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(consumerService.getConsumer(projectCode, consumerId));
    }

    @Operation(summary = "getDataServiceConsumerUsage", description = "Get data service consumer usage metrics")
    @GetMapping("/{consumerId}/usage")
    public Result<DataServiceConsumerUsageVO> usage(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @RequestParam(value = "range", defaultValue = "24h") String range) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(consumerService.getUsage(projectCode, consumerId, range));
    }

    @Operation(summary = "createDataServiceConsumer", description = "Create data service consumer")
    @PostMapping
    @OperatorLog(auditType = AuditType.DATA_SERVICE_CONSUMER_CREATE)
    public Result<DataServiceConsumerVO> create(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @RequestBody DataServiceConsumerRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.createConsumer(projectCode, request));
    }

    @Operation(summary = "updateDataServiceConsumer", description = "Update data service consumer")
    @PutMapping("/{consumerId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_CONSUMER_UPDATE)
    public Result<DataServiceConsumerVO> update(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @RequestBody DataServiceConsumerRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.updateConsumer(projectCode, consumerId, request));
    }

    @Operation(summary = "deleteDataServiceConsumer", description = "Delete data service consumer")
    @DeleteMapping("/{consumerId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_CONSUMER_DELETE)
    public Result<Boolean> delete(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        consumerService.deleteConsumer(projectCode, consumerId);
        return Result.success(true);
    }

    @Operation(summary = "updateDataServiceConsumerAccess", description = "Update consumer API access scope")
    @PutMapping("/{consumerId}/access")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_CONSUMER_UPDATE)
    public Result<DataServiceConsumerVO> updateAccess(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @RequestBody DataServiceConsumerAccessRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.updateAccess(projectCode, consumerId, request));
    }

    @Operation(summary = "listDataServiceConsumerKeys", description = "List consumer API keys")
    @GetMapping("/{consumerId}/keys")
    public Result<List<DataServiceKeyVO>> listKeys(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(consumerService.listKeys(projectCode, consumerId));
    }

    @Operation(summary = "createDataServiceConsumerKey", description = "Create consumer API key")
    @PostMapping("/{consumerId}/keys")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_CREATE)
    public Result<CreatedDataServiceKeyVO> createKey(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @RequestBody DataServiceKeyRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.createKey(projectCode, consumerId, request));
    }

    @Operation(summary = "updateDataServiceConsumerKey", description = "Update consumer API key")
    @PutMapping("/{consumerId}/keys/{keyId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_UPDATE)
    public Result<DataServiceKeyVO> updateKey(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @PathVariable("keyId") long keyId,
            @RequestBody DataServiceKeyRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.updateKey(projectCode, consumerId, keyId, request));
    }

    @Operation(summary = "setDataServiceConsumerKeyEnabled", description = "Enable or disable consumer API key")
    @PutMapping("/{consumerId}/keys/{keyId}/enabled")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_UPDATE)
    public Result<DataServiceKeyVO> setKeyEnabled(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @PathVariable("keyId") long keyId,
            @RequestParam("enabled") boolean enabled) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.setKeyEnabled(projectCode, consumerId, keyId, enabled));
    }

    @Operation(summary = "rotateDataServiceConsumerKey", description = "Rotate consumer API key")
    @PostMapping("/{consumerId}/keys/{keyId}/rotate")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_UPDATE)
    public Result<CreatedDataServiceKeyVO> rotateKey(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @PathVariable("keyId") long keyId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.rotateKey(projectCode, consumerId, keyId));
    }

    @Operation(summary = "deleteDataServiceConsumerKey", description = "Delete consumer API key")
    @DeleteMapping("/{consumerId}/keys/{keyId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_KEY_DELETE)
    public Result<Boolean> deleteKey(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @PathVariable("keyId") long keyId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        consumerService.deleteKey(projectCode, consumerId, keyId);
        return Result.success(true);
    }

    @Operation(summary = "getDataServiceConsumerIpAccess", description = "Get consumer IP access policy")
    @GetMapping("/{consumerId}/ip-access")
    public Result<DataServiceIpAccessPolicyVO> getIpAccess(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(consumerService.getIpAccess(projectCode, consumerId));
    }

    @Operation(summary = "setDataServiceConsumerIpAccessMode", description = "Set consumer IP access mode")
    @PutMapping("/{consumerId}/ip-access/mode")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_IP_UPDATE)
    public Result<DataServiceIpAccessPolicyVO> setIpAccessMode(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @RequestParam("mode") String mode) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.setIpAccessMode(projectCode, consumerId, mode));
    }

    @Operation(summary = "createDataServiceConsumerIpAccessRule", description = "Create consumer IP access rule")
    @PostMapping("/{consumerId}/ip-access/rules")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_IP_UPDATE)
    public Result<DataServiceIpAccessRuleVO> createIpAccessRule(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @RequestBody DataServiceIpAccessRuleRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.createIpAccessRule(projectCode, consumerId, request));
    }

    @Operation(summary = "updateDataServiceConsumerIpAccessRule", description = "Update consumer IP access rule")
    @PutMapping("/{consumerId}/ip-access/rules/{ruleId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_IP_UPDATE)
    public Result<DataServiceIpAccessRuleVO> updateIpAccessRule(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @PathVariable("ruleId") long ruleId,
            @RequestBody DataServiceIpAccessRuleRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(consumerService.updateIpAccessRule(
                projectCode, consumerId, ruleId, request));
    }

    @Operation(summary = "deleteDataServiceConsumerIpAccessRule", description = "Delete consumer IP access rule")
    @DeleteMapping("/{consumerId}/ip-access/rules/{ruleId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_IP_UPDATE)
    public Result<Boolean> deleteIpAccessRule(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("consumerId") long consumerId,
            @PathVariable("ruleId") long ruleId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        consumerService.deleteIpAccessRule(projectCode, consumerId, ruleId);
        return Result.success(true);
    }
}
