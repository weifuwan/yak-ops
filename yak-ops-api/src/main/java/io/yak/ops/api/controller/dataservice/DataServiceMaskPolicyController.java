package io.yak.ops.api.controller.dataservice;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dataservice.api.dto.DataServiceMaskPolicyRequest;
import io.yak.ops.dataservice.api.vo.DataServiceMaskPolicyVO;
import io.yak.ops.dataservice.service.DataServiceMaskPolicyService;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
public class DataServiceMaskPolicyController extends BaseController {

    private final ProjectService projectService;
    private final DataServiceMaskPolicyService maskPolicyService;

    @Operation(summary = "listDataServiceMaskPolicies", description = "List reusable masking policies in the current project")
    @GetMapping("/mask-policies")
    public Result<List<DataServiceMaskPolicyVO>> listPolicies(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(maskPolicyService.listPolicies(projectCode));
    }

    @Operation(summary = "createDataServiceMaskPolicy", description = "Create a reusable masking policy")
    @PostMapping("/mask-policies")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_MASK_POLICY_CREATE)
    public Result<DataServiceMaskPolicyVO> createPolicy(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @RequestBody DataServiceMaskPolicyRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(maskPolicyService.createPolicy(projectCode, request));
    }

    @Operation(summary = "updateDataServiceMaskPolicy", description = "Update a custom masking policy")
    @PutMapping("/mask-policies/{policyId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_MASK_POLICY_UPDATE)
    public Result<DataServiceMaskPolicyVO> updatePolicy(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("policyId") long policyId,
            @RequestBody DataServiceMaskPolicyRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(maskPolicyService.updatePolicy(projectCode, policyId, request));
    }

    @Operation(summary = "deleteDataServiceMaskPolicy", description = "Delete an unused custom masking policy")
    @DeleteMapping("/mask-policies/{policyId}")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_MASK_POLICY_DELETE)
    public Result<Boolean> deletePolicy(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("policyId") long policyId) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        maskPolicyService.deletePolicy(projectCode, policyId);
        return Result.success(true);
    }
}
