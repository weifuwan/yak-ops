package io.yak.ops.api.controller.modeling;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ModelAsset;
import io.yak.ops.api.service.ModelReviewService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.ModelReviewPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.modeling.api.dto.dimension.DimensionDorisPublishDTO;

import java.util.Map;
import javax.annotation.Resource;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Parameter;

@RestController
@RequestMapping("/projects/{projectCode}/modeling/reviews")
public class ModelReviewController extends BaseController {

    @Resource
    private ModelReviewService reviews;

    @GetMapping("/access")
    public Result<Map<String, Boolean>> access(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User user,
            @PathVariable("projectCode") long projectCode) {
        return Result.success(reviews.access(user, projectCode));
    }

    @GetMapping("/pending")
    public Result<PageInfo<ModelReviewPO>> pending(
            @RequestParam("pageNo") int pageNo, @RequestParam("pageSize") int pageSize) {
        checkPageParams(pageNo, pageSize);
        return Result.success(reviews.pending(pageNo, pageSize));
    }

    @GetMapping("/{type}/{id}")
    public Result<Map<String, Object>> details(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User user,
            @PathVariable("type") ModelAsset type, @PathVariable("id") String id) {
        return Result.success(reviews.details(user, type, id));
    }

    @GetMapping("/{type}/{id}/compare")
    public Result<Map<String, Object>> compare(
            @PathVariable("type") ModelAsset type, @PathVariable("id") String id,
            @RequestParam(value = "version", required = false) Integer version) {
        return Result.success(reviews.compare(type, id, version));
    }

    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    @PostMapping("/{type}/{id}/collaborate")
    public Result<Boolean> collaborate(
            @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User user,
            @PathVariable("type") ModelAsset type, @PathVariable("id") String id,
            @RequestParam("userId") int userId, @RequestParam("action") String action) {
        reviews.collaborate(user, type, id, userId, action);
        return Result.success(true);
    }

    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    @PostMapping("/{type}/{id}/decide")
    public Result<Boolean> decide(
            @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User user,
            @PathVariable("type") ModelAsset type, @PathVariable("id") String id,
            @RequestParam("revision") String revision, @RequestParam("approve") boolean approve,
            @RequestParam(value = "reason", required = false) String reason,
            @RequestBody(required = false) DimensionDorisPublishDTO target) {
        reviews.decide(user, type, id, revision, approve, reason, target);
        return Result.success(true);
    }
}
