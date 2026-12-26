package io.yak.ops.api.controller.modeling;

import io.yak.ops.api.service.ModelAsset;
import io.yak.ops.api.service.ModelReviewService;
import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.modeling.api.dto.derivedindicator.DerivedIndicatorDTO;
import io.yak.ops.modeling.api.vo.ModelingAssetVersionVO;
import io.yak.ops.modeling.api.vo.derivedindicator.DerivedIndicatorVO;
import io.yak.ops.modeling.application.service.DerivedIndicatorService;

import java.util.List;

import javax.annotation.Resource;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Parameter;

/** HTTP API for DerivedIndicator. */
@RestController
@RequestMapping("/projects/{projectCode}/modeling/derived-indicators")
public class DerivedIndicatorController extends BaseController {

    @Resource
    private ModelReviewService reviews;

    @Resource
    private DerivedIndicatorService derivedIndicatorService;

    @PostMapping("/page")
    public Result<PageInfo<DerivedIndicatorVO>> page(@RequestBody DerivedIndicatorDTO query) {
        checkPageParams(query.getPageNo(), query.getPageSize());
        return Result.success(reviews.page(ModelAsset.DERIVED, derivedIndicatorService.page(query)));
    }

    @GetMapping("/list")
    public Result<List<DerivedIndicatorVO>> list(@ModelAttribute DerivedIndicatorDTO query) {
        return Result.success(derivedIndicatorService.list(query));
    }

    @GetMapping("/{id}")
    public Result<DerivedIndicatorVO> getById(@PathVariable("id") String id) {
        return Result.success(derivedIndicatorService.getById(id));
    }

    @PostMapping
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_CREATE)
    public Result<String> create(
                                 @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                 @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                 @RequestBody DerivedIndicatorDTO dto) {
        return Result.success(reviews.create(loginUser, ModelAsset.DERIVED, dto, () -> derivedIndicatorService.create(dto, loginUser.getUserName()), id -> id));
    }

    @PutMapping("/{id}")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<DerivedIndicatorVO> update(
                                             @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                             @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                             @PathVariable("id") String id,
                                             @RequestBody DerivedIndicatorDTO dto) {
        return Result.success(reviews.edit(loginUser, ModelAsset.DERIVED, id, dto,
                () -> derivedIndicatorService.update(id, dto, loginUser.getUserName())));
    }

    @DeleteMapping("/{id}")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_DELETE)
    public Result<String> delete(
                                 @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                 @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                 @PathVariable("id") String id) {
        return Result.success(reviews.delete(loginUser, ModelAsset.DERIVED, java.util.Collections.singletonList(id),
                () -> derivedIndicatorService.delete(id)));
    }

    @PostMapping("/{id}/submit")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<DerivedIndicatorVO> submit(
                                             @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                             @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                             @PathVariable("id") String id) {
        return Result.success(reviews.submit(loginUser, ModelAsset.DERIVED, id,
                () -> derivedIndicatorService.submit(id, loginUser.getUserName()), () -> derivedIndicatorService.validateSubmission(id)));
    }

    @GetMapping("/{id}/versions")
    public Result<List<ModelingAssetVersionVO>> versions(@PathVariable("id") String id) {
        return Result.success(derivedIndicatorService.listVersions(id));
    }

    @PostMapping("/{id}/rollback")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<DerivedIndicatorVO> rollback(
                                               @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                               @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                               @PathVariable("id") String id,
                                               @RequestParam("versionNumber") Integer versionNumber) {
        return Result.success(reviews.edit(loginUser, ModelAsset.DERIVED, id, null,
                () -> derivedIndicatorService.rollback(id, versionNumber, loginUser.getUserName())));
    }

}
