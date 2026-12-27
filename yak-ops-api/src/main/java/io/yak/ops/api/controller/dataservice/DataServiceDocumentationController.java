package io.yak.ops.api.controller.dataservice;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dataservice.api.dto.DataServiceDocumentationRequest;
import io.yak.ops.dataservice.api.vo.DataServiceDocumentationVO;
import io.yak.ops.dataservice.service.DataServiceDocumentationService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "DATA_SERVICE_TAG")
@RestController
@RequiredArgsConstructor
@RequestMapping("projects/{projectCode}/data-service")
public class DataServiceDocumentationController extends BaseController {

    private final ProjectService projectService;
    private final DataServiceDocumentationService documentationService;

    @Operation(summary = "getDataServiceDocumentation", description = "Get data service documentation")
    @GetMapping("/{id}/documentation")
    public Result<DataServiceDocumentationVO> getDocumentation(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(documentationService.get(projectCode, id));
    }

    @Operation(summary = "saveDataServiceDocumentation", description = "Save data service documentation")
    @PutMapping("/{id}/documentation")
    @OperatorLog(auditType = AuditType.DATA_SERVICE_DOCUMENTATION_UPDATE)
    public Result<DataServiceDocumentationVO> saveDocumentation(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id,
            @RequestBody DataServiceDocumentationRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
        return Result.success(documentationService.save(projectCode, id, request));
    }

    @Operation(summary = "getDataServiceOpenApi", description = "Get data service OpenAPI document")
    @GetMapping("/{id}/openapi")
    public Result<Map<String, Object>> openApi(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User loginUser,
            @PathVariable("projectCode") long projectCode,
            @PathVariable("id") long id) {
        projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        return Result.success(documentationService.openApi(projectCode, id));
    }
}
