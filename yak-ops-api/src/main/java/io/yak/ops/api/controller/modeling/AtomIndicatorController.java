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
import io.yak.ops.modeling.api.dto.atomindicator.AtomIndicatorDTO;
import io.yak.ops.modeling.api.vo.ModelingAssetVersionVO;
import io.yak.ops.modeling.api.vo.atomindicator.AtomIndicatorVO;
import io.yak.ops.modeling.application.service.AtomIndicatorService;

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

/** HTTP API for AtomIndicator. */
@RestController
@RequestMapping("/projects/{projectCode}/modeling/atom-indicators")
public class AtomIndicatorController extends BaseController {

    @Resource
    private ModelReviewService reviews;

    @Resource
    private AtomIndicatorService atomIndicatorService;

    @PostMapping("/page")
    public Result<PageInfo<AtomIndicatorVO>> page(@RequestBody AtomIndicatorDTO query) {
        checkPageParams(query.getPageNo(), query.getPageSize());
        return Result.success(reviews.page(ModelAsset.ATOM, atomIndicatorService.page(query)));
    }

    @GetMapping("/list")
    public Result<List<AtomIndicatorVO>> list(@ModelAttribute AtomIndicatorDTO query) {
        return Result.success(atomIndicatorService.list(query));
    }

    @GetMapping("/{id}")
    public Result<AtomIndicatorVO> getById(@PathVariable("id") String id) {
        return Result.success(atomIndicatorService.getById(id));
    }

    @PostMapping
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_CREATE)
    public Result<String> create(
                                 @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                 @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                 @RequestBody AtomIndicatorDTO dto) {
        return Result.success(reviews.create(loginUser, ModelAsset.ATOM, dto, () -> atomIndicatorService.create(dto, loginUser.getUserName()), id -> id));
    }

    @PutMapping("/{id}")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<AtomIndicatorVO> update(
                                          @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                          @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                          @PathVariable("id") String id,
                                          @RequestBody AtomIndicatorDTO dto) {
        return Result.success(reviews.edit(loginUser, ModelAsset.ATOM, id, dto,
                () -> atomIndicatorService.update(id, dto, loginUser.getUserName())));
    }

    @DeleteMapping("/{id}")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_DELETE)
    public Result<String> delete(
                                 @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                 @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                 @PathVariable("id") String id) {
        return Result.success(reviews.delete(loginUser, ModelAsset.ATOM, java.util.Collections.singletonList(id),
                () -> atomIndicatorService.delete(id)));
    }

    @PostMapping("/{id}/submit")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<AtomIndicatorVO> submit(
                                          @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                          @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                          @PathVariable("id") String id) {
        return Result.success(reviews.submit(loginUser, ModelAsset.ATOM, id,
                () -> atomIndicatorService.submit(id, loginUser.getUserName()), () -> atomIndicatorService.validateSubmission(id)));
    }

    @GetMapping("/{id}/versions")
    public Result<List<ModelingAssetVersionVO>> versions(@PathVariable("id") String id) {
        return Result.success(atomIndicatorService.listVersions(id));
    }

    @PostMapping("/{id}/rollback")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<AtomIndicatorVO> rollback(
                                            @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                            @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                            @PathVariable("id") String id,
                                            @RequestParam("versionNumber") Integer versionNumber) {
        return Result.success(reviews.edit(loginUser, ModelAsset.ATOM, id, null,
                () -> atomIndicatorService.rollback(id, versionNumber, loginUser.getUserName())));
    }

}
