package io.yak.ops.api.controller.modeling;

import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.service.ModelAsset;
import io.yak.ops.api.service.ModelAssetService;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;

import java.util.Map;
import javax.annotation.Resource;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Parameter;

@RestController
@RequestMapping("/projects/{projectCode}/modeling/assets")
public class ModelAssetController extends BaseController {

    @Resource
    private ModelAssetService assets;

    @GetMapping("/access")
    public Result<Map<String, Boolean>> access(
            @Parameter(hidden = true) @RequestAttribute(Constants.SESSION_USER) User user,
            @PathVariable("projectCode") long projectCode) {
        return Result.success(assets.access(user, projectCode));
    }

    @GetMapping("/{type}/{id}/compare")
    public Result<Map<String, Object>> compare(
            @PathVariable("type") ModelAsset type, @PathVariable("id") String id,
            @RequestParam(value = "version", required = false) Integer version) {
        return Result.success(assets.compare(type, id, version));
    }
}
