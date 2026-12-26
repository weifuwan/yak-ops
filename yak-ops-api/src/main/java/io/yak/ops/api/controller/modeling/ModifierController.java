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
import io.yak.ops.modeling.api.dto.modifier.ModifierDTO;
import io.yak.ops.modeling.api.vo.ModelingAssetVersionVO;
import io.yak.ops.modeling.api.vo.modifier.ModifierVO;
import io.yak.ops.modeling.application.service.ModifierService;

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

/** HTTP API for Modifier. */
@RestController
@RequestMapping("/projects/{projectCode}/modeling/modifiers")
public class ModifierController extends BaseController {

    @Resource
    private ModelReviewService reviews;

    @Resource
    private ModifierService modifierService;

    @PostMapping("/page")
    public Result<PageInfo<ModifierVO>> page(@RequestBody ModifierDTO query) {
        checkPageParams(query.getPageNo(), query.getPageSize());
        return Result.success(reviews.page(ModelAsset.MODIFIER, modifierService.page(query)));
    }

    @GetMapping("/list")
    public Result<List<ModifierVO>> list(@ModelAttribute ModifierDTO query) {
        return Result.success(modifierService.list(query));
    }

    @GetMapping("/{id}")
    public Result<ModifierVO> getById(@PathVariable("id") String id) {
        return Result.success(modifierService.getById(id));
    }

    @PostMapping
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_CREATE)
    public Result<String> create(
                                 @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                 @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                 @RequestBody ModifierDTO dto) {
        return Result.success(reviews.create(loginUser, ModelAsset.MODIFIER, dto, () -> modifierService.create(dto, loginUser.getUserName()), id -> id));
    }

    @PutMapping("/{id}")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<ModifierVO> update(
                                     @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                     @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                     @PathVariable("id") String id,
                                     @RequestBody ModifierDTO dto) {
        return Result.success(reviews.edit(loginUser, ModelAsset.MODIFIER, id, dto,
                () -> modifierService.update(id, dto, loginUser.getUserName())));
    }

    @DeleteMapping("/{id}")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_DELETE)
    public Result<String> delete(
                                 @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                 @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                 @PathVariable("id") String id) {
        return Result.success(reviews.delete(loginUser, ModelAsset.MODIFIER, java.util.Collections.singletonList(id),
                () -> modifierService.delete(id)));
    }

    @PostMapping("/{id}/submit")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<ModifierVO> submit(
                                     @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                     @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                     @PathVariable("id") String id) {
        return Result.success(reviews.submit(loginUser, ModelAsset.MODIFIER, id,
                () -> modifierService.submit(id, loginUser.getUserName()), () -> modifierService.validateSubmission(id)));
    }

    @GetMapping("/{id}/versions")
    public Result<List<ModelingAssetVersionVO>> versions(@PathVariable("id") String id) {
        return Result.success(modifierService.listVersions(id));
    }

    @PostMapping("/{id}/rollback")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<ModifierVO> rollback(
                                       @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                       @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                       @PathVariable("id") String id,
                                       @RequestParam("versionNumber") Integer versionNumber) {
        return Result.success(reviews.edit(loginUser, ModelAsset.MODIFIER, id, null,
                () -> modifierService.rollback(id, versionNumber, loginUser.getUserName())));
    }

}
