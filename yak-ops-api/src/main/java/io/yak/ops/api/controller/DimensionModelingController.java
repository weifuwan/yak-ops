package io.yak.ops.api.controller;

import io.yak.ops.api.service.ModelAsset;
import io.yak.ops.api.service.ModelReviewService;
import io.yak.ops.api.controller.modeling.ModelAssetWrite;
import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;
import io.yak.ops.api.service.DataSourceService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.utils.Result;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.User;
import io.yak.ops.modeling.api.dto.dimension.DimensionDorisPublishDTO;
import io.yak.ops.modeling.api.dto.dimension.DimensionTableDTO;
import io.yak.ops.modeling.api.dto.dimension.DimensionTableFieldDTO;
import io.yak.ops.modeling.api.vo.dimension.DimensionDorisFieldTypeOptionVO;
import io.yak.ops.modeling.api.vo.dimension.DimensionDorisPublishVO;
import io.yak.ops.modeling.api.vo.dimension.DimensionTableFieldVO;
import io.yak.ops.modeling.api.vo.dimension.DimensionTableVO;
import io.yak.ops.modeling.api.vo.dimension.DimensionTreeNodeVO;
import io.yak.ops.modeling.api.vo.dimension.DimensionVersionHistoryVO;
import io.yak.ops.modeling.api.vo.tree.OptionVO;
import io.yak.ops.modeling.application.service.DimensionDorisService;
import io.yak.ops.modeling.application.service.DimensionModelingService;

import java.util.List;

import javax.annotation.Resource;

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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;

/** HTTP boundary for project-scoped dimension table and field modeling. */
@RestController
@RequestMapping("projects/{projectCode}/modeling/dimensions")
public class DimensionModelingController extends BaseController {

    @Resource
    private ModelReviewService reviews;

    @Resource
    private DimensionModelingService dimensionModelingService;

    @Resource
    private DimensionDorisService dimensionDorisService;

    @Resource
    private DataSourceService dataSourceService;

    @Operation(description = "Create dimension table")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_CREATE)
    @PostMapping
    public Result<DimensionTableVO> create(
                                           @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                           @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                           @RequestBody DimensionTableDTO dto) {
        return Result.success(reviews.create(loginUser, ModelAsset.TABLE, dto, () -> dimensionModelingService.create(dto, loginUser.getUserName()), DimensionTableVO::getId));
    }

    @Operation(description = "Update dimension table")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    @PutMapping
    public Result<DimensionTableVO> update(
                                           @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                           @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                           @RequestBody DimensionTableDTO dto) {
        return Result.success(reviews.edit(loginUser, ModelAsset.TABLE, dto.getId(), dto,
                () -> dimensionModelingService.updateById(dto, loginUser.getUserName())));
    }

    @Operation(description = "Submit dimension table")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    @PutMapping("/{id}/submit")
    public Result<DimensionTableVO> submit(
                                           @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                           @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                           @PathVariable("id") String id) {
        return Result.success(reviews.submit(loginUser, ModelAsset.TABLE, id,
                () -> dimensionModelingService.submit(id, loginUser.getUserName()), () -> dimensionModelingService.validateSubmission(id)));
    }

    @Operation(description = "Delete dimension table")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_DELETE)
    @DeleteMapping("/{id}")
    public Result<String> delete(
                                 @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                 @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                 @PathVariable("id") String id) {
        return Result.success(reviews.delete(loginUser, ModelAsset.TABLE, java.util.Collections.singletonList(id),
                () -> dimensionModelingService.delete(id)));
    }

    @Operation(description = "Delete dimension tables in batch")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_DELETE)
    @DeleteMapping("/batch")
    public Result<Boolean> deleteBatch(
                                       @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                       @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                       @RequestBody List<String> ids) {
        return Result.success(reviews.delete(loginUser, ModelAsset.TABLE, ids,
                () -> dimensionModelingService.deleteBatch(ids)));
    }

    @GetMapping("/{id}")
    public Result<DimensionTableVO> get(@PathVariable("id") String id) {
        return Result.success(dimensionModelingService.selectById(id));
    }

    @PostMapping("/page")
    public Result<PageInfo<DimensionTableVO>> page(@RequestBody DimensionTableDTO dto) {
        checkPageParams(dto.getPageNo(), dto.getPageSize());
        return Result.success(reviews.page(ModelAsset.TABLE, dimensionModelingService.page(dto)));
    }

    @PostMapping("/tree")
    public Result<List<DimensionTreeNodeVO>> tree(@RequestBody DimensionTableDTO dto) {
        return Result.success(dimensionModelingService.tree(dto));
    }

    @PostMapping("/all")
    public Result<List<DimensionTableVO>> all(@RequestBody(required = false) DimensionTableDTO dto) {
        return Result.success(dimensionModelingService.all(dto));
    }

    @GetMapping("/version-history/{id}")
    public Result<List<DimensionVersionHistoryVO>> versionHistory(@PathVariable("id") String id) {
        return Result.success(dimensionModelingService.getVersionHistory(id));
    }

    @Operation(description = "Rollback dimension table version")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    @PostMapping("/rollback/{id}")
    public Result<DimensionTableVO> rollback(
                                             @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                             @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                             @PathVariable("id") String id,
                                             @RequestParam("targetVersion") Integer targetVersion) {
        return Result.success(reviews.edit(loginUser, ModelAsset.TABLE, id, null,
                () -> dimensionModelingService.rollbackToVersion(id, targetVersion)));
    }

    @GetMapping("/options/select")
    public Result<List<OptionVO>> selectOptions() {
        return Result.success(dimensionModelingService.getSelectOption());
    }

    @GetMapping("/options/select/dim")
    public Result<List<OptionVO>> dimensionOptions() {
        return Result.success(dimensionModelingService.getDimOption());
    }

    @GetMapping("/{id}/fields")
    public Result<List<DimensionTableFieldVO>> fields(@PathVariable("id") String id) {
        return Result.success(dimensionModelingService.listFields(id));
    }

    @Operation(description = "Create dimension table field")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_CREATE)
    @PostMapping("/{id}/fields")
    public Result<DimensionTableFieldVO> createField(
                                                     @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                                     @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                                     @PathVariable("id") String id,
                                                     @RequestBody DimensionTableFieldDTO dto) {
        return Result.success(reviews.edit(loginUser, ModelAsset.TABLE, id, null,
                () -> dimensionModelingService.createField(id, dto)));
    }

    @Operation(description = "Replace dimension table fields")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    @PutMapping("/{id}/fields")
    public Result<List<DimensionTableFieldVO>> replaceFields(
                                                             @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                                             @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                                             @PathVariable("id") String id,
                                                             @RequestBody List<DimensionTableFieldDTO> fields) {
        return Result.success(reviews.edit(loginUser, ModelAsset.TABLE, id, null,
                () -> dimensionModelingService.replaceFields(id, fields)));
    }

    @Operation(description = "Update dimension table field")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    @PutMapping("/{id}/fields/{fieldId}")
    public Result<DimensionTableFieldVO> updateField(
                                                     @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                                     @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                                     @PathVariable("id") String id,
                                                     @PathVariable("fieldId") String fieldId,
                                                     @RequestBody DimensionTableFieldDTO dto) {
        return Result.success(reviews.edit(loginUser, ModelAsset.TABLE, id, null,
                () -> dimensionModelingService.updateField(id, fieldId, dto)));
    }

    @Operation(description = "Delete dimension table field")
    @ModelAssetWrite
    @OperatorLog(auditType = AuditType.MODELING_DELETE)
    @DeleteMapping("/{id}/fields/{fieldId}")
    public Result<String> deleteField(
                                      @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                      @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                      @PathVariable("id") String id,
                                      @PathVariable("fieldId") String fieldId) {
        return Result.success(reviews.edit(loginUser, ModelAsset.TABLE, id, null,
                () -> dimensionModelingService.deleteField(id, fieldId)));
    }
    @GetMapping("/options/doris/field-types")
    public Result<List<DimensionDorisFieldTypeOptionVO>> dorisFieldTypes() {
        return Result.success(dimensionDorisService.getFieldTypeOptions());
    }

    @Operation(description = "Preview Doris create table DDL")
    @PostMapping("/{id}/ddl/preview")
    public Result<DimensionDorisPublishVO> previewDorisDdl(
                                                           @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                                           @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                                           @PathVariable("id") String id,
                                                           @RequestBody DimensionDorisPublishDTO dto) {
        if (dto == null || dto.getDatasourceId() == null) {
            throw new IllegalArgumentException("请选择 Doris 数据源");
        }
        DataSource datasource = dataSourceService.getDataSourceForCatalog(
                loginUser, projectCode, dto.getDatasourceId());
        return Result.success(dimensionDorisService.preview(id, dto, datasource));
    }

    @Operation(description = "Publish dimension model to Doris")
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    @PostMapping("/{id}/publish")
    public Result<DimensionDorisPublishVO> publishDoris(
                                                        @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
                                                        @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
                                                        @PathVariable("id") String id,
                                                        @RequestBody DimensionDorisPublishDTO dto) {
        if (dto == null || dto.getDatasourceId() == null) {
            throw new IllegalArgumentException("请选择 Doris 数据源");
        }
        DataSource datasource = dataSourceService.getDataSourceForPublish(
                loginUser, projectCode, dto.getDatasourceId());
        reviews.verifyPublish(loginUser, id, dto);
        return Result.success(
                dimensionDorisService.publish(id, dto, datasource, loginUser.getUserName()));
    }

    @PostMapping("/{id}/publish-history/{publishId}/verify")
    @OperatorLog(auditType = AuditType.MODELING_UPDATE)
    public Result<DimensionDorisPublishVO> reverifyDorisPublish(
            @Parameter(hidden = true) @RequestAttribute(value = Constants.SESSION_USER) User loginUser,
            @Parameter(hidden = true) @PathVariable("projectCode") long projectCode,
            @PathVariable("id") String id,
            @PathVariable("publishId") String publishId,
            @RequestParam("datasourceId") Integer datasourceId) {
        DataSource datasource = dataSourceService.getDataSourceForPublish(
                loginUser, projectCode, datasourceId);
        return Result.success(dimensionDorisService.reverify(
                id, publishId, datasource, loginUser.getUserName()));
    }

    @GetMapping("/{id}/publish-history")
    public Result<List<DimensionDorisPublishVO>> publishHistory(@PathVariable("id") String id) {
        return Result.success(dimensionDorisService.history(id));
    }
}
