package io.yak.ops.api.service.impl;

import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataSourceService;
import io.yak.ops.api.service.ModelAsset;
import io.yak.ops.api.service.ModelReviewService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.modeling.api.vo.ReviewableAsset;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.context.ProjectCodeContext;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionDorisPublishPO;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.DimensionTablePO;
import io.yak.ops.dao.entity.ModelEditorPO;
import io.yak.ops.dao.entity.ModelReviewPO;
import io.yak.ops.dao.entity.ModelingBasePO;
import io.yak.ops.dao.entity.Project;
import io.yak.ops.dao.entity.ProjectUser;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.VersionManagementPO;
import io.yak.ops.dao.entity.enums.DimensionTableTypeEnum;
import io.yak.ops.dao.entity.enums.DorisPublishStatusEnum;
import io.yak.ops.dao.repository.ProjectDao;
import io.yak.ops.dao.repository.ProjectUserDao;
import io.yak.ops.dao.repository.UserDao;
import io.yak.ops.dao.repository.modeling.DimensionDorisPublishDao;
import io.yak.ops.dao.repository.modeling.DimensionTableDao;
import io.yak.ops.dao.repository.modeling.DimensionTableFieldDao;
import io.yak.ops.dao.repository.modeling.ModelEditorDao;
import io.yak.ops.dao.repository.modeling.ModelReviewDao;
import io.yak.ops.dao.repository.modeling.ModelingAssetDao;
import io.yak.ops.dao.repository.modeling.VersionManagementDao;
import io.yak.ops.modeling.api.dto.dimension.DimensionDorisPublishDTO;
import io.yak.ops.modeling.api.vo.dimension.DimensionDorisPublishVO;
import io.yak.ops.modeling.application.service.AtomIndicatorService;
import io.yak.ops.modeling.application.service.CompositeIndicatorService;
import io.yak.ops.modeling.application.service.DerivedIndicatorService;
import io.yak.ops.modeling.application.service.DimensionDorisService;
import io.yak.ops.modeling.application.service.DimensionModelingService;
import io.yak.ops.modeling.application.service.ModifierService;
import io.yak.ops.modeling.application.service.TimePeriodService;
import io.yak.ops.modeling.application.service.VersionedModelingAssetService;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Resource;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@Service
public class ModelReviewServiceImpl extends BaseServiceImpl implements ModelReviewService {

    @Resource
    private ProjectDao projects;

    @Resource
    private ProjectUserDao memberships;

    @Resource
    private UserDao users;

    @Resource
    private ModelReviewDao reviews;

    @Resource
    private ModelEditorDao editors;

    @Resource
    private DimensionTableDao tables;

    @Resource
    private DimensionTableFieldDao fields;

    @Resource
    private DimensionDorisPublishDao publishes;

    @Resource
    private ModelingAssetDao assets;

    @Resource
    private VersionManagementDao versions;

    @Resource
    private DimensionModelingService dimensions;

    @Resource
    private DimensionDorisService doris;

    @Resource
    private DataSourceService dataSources;

    @Resource
    private AtomIndicatorService atoms;

    @Resource
    private DerivedIndicatorService derived;

    @Resource
    private CompositeIndicatorService composite;

    @Resource
    private ModifierService modifiers;

    @Resource
    private TimePeriodService periods;

    private static final String DRAFT = "DRAFT";
    private static final String PENDING = "PENDING";
    private static final String APPROVED = "APPROVED";

    private Project project() {
        return projects.queryByCode(Objects.requireNonNull(ProjectCodeContext.getProjectCode()));
    }

    private boolean admin(User user, Project project) {
        return isAdmin(user) || project.getUserId().equals(user.getId());
    }

    private ProjectUser writer(Project project, int userId) {
        ProjectUser member = memberships.queryProjectRelation(project.getId(), userId);
        return member != null && member.getPerm() == Constants.AUTHORIZE_WRITABLE_PERM ? member : null;
    }

    private void permit(boolean allowed) {
        if (!allowed) {
            throw new ServiceException(Status.USER_NO_OPERATION_PERM);
        }
    }

    @Override
    public Map<String, Boolean> access(User user, long projectCode) {
        Project project = projects.queryByCode(projectCode);
        boolean admin = admin(user, project);
        Map<String, Boolean> result = new HashMap<>();
        result.put("admin", admin);
        result.put("write", admin || writer(project, user.getId()) != null);
        return result;
    }

    private ModelingBasePO asset(ModelAsset type, String id, boolean lock) {
        QueryWrapper<ModelingBasePO> query = new QueryWrapper<ModelingBasePO>().eq("id", id);
        if (lock) {
            query.last("FOR UPDATE");
        }
        ModelingBasePO row = type == ModelAsset.TABLE
                ? tables.queryOne(new QueryWrapper<DimensionTablePO>().eq("id", id).last(lock, "FOR UPDATE"))
                : assets.queryOne(type.getResource(), query);
        if (row == null || !row.getId().equals(id)) {
            throw new IllegalArgumentException("资产不存在或不属于当前工作空间");
        }
        return row;
    }

    private ModelReviewPO find(ModelAsset type, String id) {
        return reviews.queryOne(new QueryWrapper<ModelReviewPO>()
                .eq("asset_type", type.name()).eq("asset_id", id));
    }

    private ModelReviewPO initial(ModelAsset type, ModelingBasePO row, int owner) {
        ModelReviewPO review = new ModelReviewPO();
        review.initInsert();
        review.setAssetType(type.name());
        review.setAssetId(row.getId());
        review.setOwnerId(owner);
        review.setRevision(UUID.randomUUID().toString().replace("-", ""));
        boolean submitted = Boolean.TRUE.equals(new BeanWrapperImpl(row).getPropertyValue("submit"));
        review.setReviewState(submitted ? APPROVED : DRAFT);
        return review;
    }

    // Lock the actual asset first, including for legacy records without a review row.
    private ModelReviewPO lock(ModelAsset type, String id) {
        ModelingBasePO row = asset(type, id, true);
        if (type == ModelAsset.TABLE && publishes.queryCount(new QueryWrapper<DimensionDorisPublishPO>()
                .eq("table_id", id).in("status", "PENDING", "RUNNING")) > 0) {
            throw new IllegalArgumentException("发布执行中，请稍后重试");
        }
        ModelReviewPO review = find(type, id);
        if (review == null) {
            review = initial(type, row, project().getUserId());
            insert(review);
        }
        return review;
    }

    private void insert(ModelReviewPO review) {
        if (reviews.insert(review) != 1) {
            throw new IllegalStateException("创建模型权限失败");
        }
    }

    private boolean owner(User user, Project project, ModelReviewPO review) {
        return admin(user, project) || (review.getOwnerId().equals(user.getId())
                && writer(project, user.getId()) != null);
    }

    private boolean editable(User user, Project project, ModelReviewPO review) {
        if (PENDING.equals(review.getReviewState())) {
            return false;
        }
        if (owner(user, project, review)) {
            return true;
        }
        ProjectUser member = writer(project, user.getId());
        return member != null && editors.queryCount(new QueryWrapper<ModelEditorPO>()
                .eq("review_id", review.getId()).eq("user_id", user.getId())
                .eq("membership_id", member.getId())) > 0;
    }

    private void transition(ModelReviewPO review, User user, String state, String note,
                            DimensionDorisPublishDTO target, String database, Integer version) {
        UpdateWrapper<ModelReviewPO> update = new UpdateWrapper<ModelReviewPO>()
                .eq("id", review.getId()).eq("revision", review.getRevision())
                .set("revision", UUID.randomUUID().toString().replace("-", ""))
                .set("review_state", state).set("review_note", note)
                .set("asset_name", review.getAssetName())
                .set("requester_id", PENDING.equals(state) ? user.getId() :
                        PENDING.equals(review.getReviewState()) ? review.getRequesterId() : null)
                .set("reviewer_id", PENDING.equals(review.getReviewState()) ? user.getId() : null)
                .set("target_source", target == null ? null : target.getDatasourceId())
                .set("target_database", database)
                .set("target_model", target == null ? null : target.getTableModel().name())
                .set("target_replicas", target == null ? null : target.getReplicationNum())
                .set("approved_version", version)
                .set("update_by", user.getUserName()).set("update_time", new Date());
        if (reviews.update(null, update) != 1) {
            throw new IllegalArgumentException("审核状态已变化，请刷新");
        }
    }

    private String name(int id) {
        User user = users.queryById(id);
        return user == null ? "用户 #" + id : user.getUserName();
    }

    private void director(Object dto, String name) {
        if (dto != null) {
            new BeanWrapperImpl(dto).setPropertyValue("director", StringUtils.left(name, 32));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public <T> T create(User user, ModelAsset type, Object dto, Supplier<T> save, Function<T, String> id) {
        Project project = project();
        permit(admin(user, project) || writer(project, user.getId()) != null);
        director(dto, user.getUserName());
        T result = save.get();
        ModelReviewPO review = initial(type, asset(type, id.apply(result), false), user.getId());
        review.setCreateBy(user.getUserName());
        insert(review);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public <T> T edit(User user, ModelAsset type, String id, Object dto, Supplier<T> save) {
        ModelReviewPO review = lock(type, id);
        permit(editable(user, project(), review));
        if (dto != null) {
            director(dto, name(review.getOwnerId()));
        }
        T result = save.get();
        transition(review, user, DRAFT, null, null, null, null);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public <T> T delete(User user, ModelAsset type, Iterable<String> ids, Supplier<T> delete) {
        for (String id : ids) {
            ModelReviewPO review = lock(type, id);
            Project project = project();
            permit(!PENDING.equals(review.getReviewState()) && (admin(user, project)
                    || (owner(user, project, review) && DRAFT.equals(review.getReviewState())
                    && version(type, id, null) == null)));
            editors.deleteByWrapper(new QueryWrapper<ModelEditorPO>().eq("review_id", review.getId()));
            reviews.deleteById(review.getId());
        }
        return delete.get();
    }

    private VersionManagementPO version(ModelAsset type, String id, Integer number) {
        return versions.queryOne(new QueryWrapper<VersionManagementPO>().eq("source_table_id", id)
                .eq("version_type", type.getVersionType()).eq(number != null, "version_number", number)
                .orderByDesc("version_number").last("limit 1"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public <T> T submit(User user, ModelAsset type, String id, Supplier<T> approve, Supplier<T> pending) {
        ModelReviewPO review = lock(type, id);
        Project project = project();
        permit(editable(user, project, review) && DRAFT.equals(review.getReviewState()));
        if (admin(user, project)) {
            T result = approve.get();
            transition(review, user, APPROVED, null, null, null, version(type, id, null).getVersionNumber());
            return result;
        }
        T result = pending.get();
        review.setAssetName(StringUtils.left(StringUtils.defaultIfBlank(
                (String) new BeanWrapperImpl(result).getPropertyValue("cnName"), id), 512));
        transition(review, user, PENDING, null, null, null, null);
        return result;
    }

    private DimensionDorisPublishPO published(String id) {
        return publishes.queryOne(new QueryWrapper<DimensionDorisPublishPO>().eq("table_id", id)
                .eq("status", DorisPublishStatusEnum.SUCCESS).orderByDesc("create_time").last("limit 1"));
    }

    @Override
    public Map<String, Object> details(User user, ModelAsset type, String id) {
        ModelingBasePO row = asset(type, id, false);
        Project project = project();
        ModelReviewPO review = find(type, id);
        if (review == null) {
            review = initial(type, row, project.getUserId());
            review.setRevision("legacy");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ownerId", review.getOwnerId());
        result.put("ownerName", name(review.getOwnerId()));
        result.put("admin", admin(user, project));
        result.put("manage", owner(user, project, review));
        result.put("edit", editable(user, project, review));
        result.put("revision", review.getRevision());
        result.put("state", review.getReviewState());
        result.put("reason", review.getReviewNote());
        result.put("targetSource", review.getTargetSource());
        result.put("targetModel", review.getTargetModel());
        result.put("targetReplicas", review.getTargetReplicas());
        if (review.getRequesterId() != null) {
            result.put("requester", name(review.getRequesterId()));
        }
        if (review.getReviewerId() != null) {
            result.put("reviewer", name(review.getReviewerId()));
        }
        if (type == ModelAsset.TABLE) {
            DimensionDorisPublishPO live = published(id);
            if (live != null) {
                result.put("publishedVersion", live.getVersionNumber());
                VersionManagementPO latest = version(type, id, null);
                if (APPROVED.equals(review.getReviewState()) && latest != null
                        && latest.getId().equals(live.getVersionId())) {
                    result.put("state", "PUBLISHED");
                }
            }
        }
        if (owner(user, project, review)) {
            Map<Integer, Integer> active = new HashMap<>();
            for (ProjectUser member : memberships.queryList(new QueryWrapper<ProjectUser>()
                    .eq("project_id", project.getId()).eq("perm", Constants.AUTHORIZE_WRITABLE_PERM))) {
                active.put(member.getUserId(), member.getId());
            }
            Map<Integer, String> choices = new LinkedHashMap<>();
            Set<Integer> ids = new HashSet<>(active.keySet());
            ids.add(project.getUserId());
            ids.remove(review.getOwnerId());
            if (!ids.isEmpty()) {
                for (User member : users.queryByIds(ids)) {
                    if (member.getState() != 0) {
                        choices.put(member.getId(), member.getUserName());
                    }
                }
            }
            List<Integer> grants = new ArrayList<>();
            for (ModelEditorPO editor : editors.queryList(new QueryWrapper<ModelEditorPO>()
                    .eq("review_id", review.getId()))) {
                if (editor.getMembershipId().equals(active.get(editor.getUserId()))) {
                    grants.add(editor.getUserId());
                }
            }
            result.put("members", choices);
            result.put("editors", grants);
            result.put("projectOwner", project.getUserId());
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String, Object> compare(ModelAsset type, String id, Integer number) {
        ModelingBasePO current = asset(type, id, false);
        Map<String, Object> result = new LinkedHashMap<>();
        DimensionDorisPublishPO live = type == ModelAsset.TABLE ? published(id) : null;
        Integer base = number == null && live != null ? live.getVersionNumber() : number;
        VersionManagementPO previous = version(type, id, base);
        if (base != null && previous == null) {
            throw new IllegalArgumentException("找不到指定的版本");
        }
        if (previous != null) {
            result.put("version", previous.getVersionNumber());
            result.put("snapshot", previous.getVersionData());
        }
        result.put("current", current);
        if (type == ModelAsset.TABLE) {
            result.put("fields", fields.queryList(new QueryWrapper<DimensionTableFieldPO>()
                    .eq("table_id", id).orderByAsc("ordinal")));
        }
        ModelReviewPO review = find(type, id);
        result.put("revision", review == null ? null : review.getRevision());
        return result;
    }

    @Override
    public <T extends ReviewableAsset> PageInfo<T> page(ModelAsset type, IPage<T> page) {
        if (page.getRecords().isEmpty()) {
            return PageInfo.of(page);
        }
        Map<String, T> rows = new HashMap<>();
        for (T row : page.getRecords()) {
            rows.put(row.getId(), row);
            row.setReviewState(Boolean.TRUE.equals(row.getSubmit()) ? APPROVED : DRAFT);
        }
        int projectOwner = project().getUserId();
        Map<String, Integer> owners = new HashMap<>();
        Map<String, Integer> approved = new HashMap<>();
        for (ModelReviewPO review : reviews.queryList(new QueryWrapper<ModelReviewPO>()
                .eq("asset_type", type.name()).in("asset_id", rows.keySet()))) {
            T row = rows.get(review.getAssetId());
            row.setReviewState(review.getReviewState());
            owners.put(row.getId(), review.getOwnerId());
            if (APPROVED.equals(review.getReviewState()) && review.getApprovedVersion() != null) {
                approved.put(row.getId(), review.getApprovedVersion());
            }
        }
        Set<Integer> ids = new HashSet<>(owners.values());
        ids.add(projectOwner);
        Map<Integer, String> names = new HashMap<>();
        for (User user : users.queryByIds(ids)) {
            names.put(user.getId(), user.getUserName());
        }
        for (T row : rows.values()) {
            row.setDirector(names.get(owners.getOrDefault(row.getId(), projectOwner)));
        }
        if (type == ModelAsset.TABLE && !approved.isEmpty()) {
            for (DimensionDorisPublishPO record : publishes.queryList(new QueryWrapper<DimensionDorisPublishPO>()
                    .select("table_id", "version_number").in("table_id", approved.keySet())
                    .eq("status", DorisPublishStatusEnum.SUCCESS).groupBy("table_id", "version_number"))) {
                if (approved.get(record.getTableId()).equals(record.getVersionNumber())) {
                    rows.get(record.getTableId()).setReviewState("PUBLISHED");
                }
            }
        }
        return PageInfo.of(page);
    }

    @Override
    public PageInfo<ModelReviewPO> pending(int pageNo, int pageSize) {
        return PageInfo.of(reviews.queryPage(new Page<ModelReviewPO>(pageNo, pageSize),
                new QueryWrapper<ModelReviewPO>().eq("review_state", PENDING).orderByAsc("update_time")));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void collaborate(User user, ModelAsset type, String id, int userId, String action) {
        ModelReviewPO review = lock(type, id);
        Project project = project();
        permit(owner(user, project, review) && !review.getOwnerId().equals(userId));
        editors.deleteByWrapper(new QueryWrapper<ModelEditorPO>().eq("review_id", review.getId())
                .eq("user_id", userId));
        if ("remove".equals(action)) {
            return;
        }
        User target = users.queryById(userId);
        ProjectUser member = writer(project, userId);
        permit(target != null && target.getState() != 0);
        if ("transfer".equals(action)) {
            permit((member != null || project.getUserId().equals(userId)) && !PENDING.equals(review.getReviewState()));
            review.setOwnerId(userId);
            review.initUpdate();
            review.setUpdateBy(user.getUserName());
            if (!reviews.updateById(review)) {
                throw new IllegalStateException("转交失败");
            }
            String director = StringUtils.left(target.getUserName(), 32);
            if (type == ModelAsset.TABLE) {
                tables.update(null, new UpdateWrapper<DimensionTablePO>().eq("id", id).set("director", director));
            } else {
                assets.update(type.getResource(), null, new UpdateWrapper<ModelingBasePO>()
                        .eq("id", id).set("director", director));
            }
        } else if ("add".equals(action)) {
            permit(member != null);
            ModelEditorPO editor = new ModelEditorPO();
            editor.initInsert();
            editor.setReviewId(review.getId());
            editor.setUserId(userId);
            editor.setMembershipId(member.getId());
            editor.setCreateBy(user.getUserName());
            if (editors.insert(editor) != 1) {
                throw new IllegalStateException("添加协作者失败");
            }
        } else {
            throw new IllegalArgumentException("未知协作操作");
        }
    }

    private VersionedModelingAssetService<?, ?> indicator(ModelAsset type) {
        switch (type) {
            case ATOM: return atoms;
            case DERIVED: return derived;
            case COMPOSITE: return composite;
            case MODIFIER: return modifiers;
            case PERIOD: return periods;
            default: throw new IllegalArgumentException("未知指标类型");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void decide(User user, ModelAsset type, String id, String revision, boolean approve,
                       String reason, DimensionDorisPublishDTO target) {
        ModelReviewPO review = lock(type, id);
        permit(admin(user, project()));
        if (!PENDING.equals(review.getReviewState()) || !review.getRevision().equals(revision)) {
            throw new IllegalArgumentException("待审内容已变化，请刷新");
        }
        if (!approve) {
            if (StringUtils.isBlank(reason) || reason.length() > 1000) {
                throw new IllegalArgumentException("请填写驳回原因，最多 1000 字");
            }
            transition(review, user, DRAFT, reason.trim(), null, null, null);
            return;
        }
        String database = null;
        if (type == ModelAsset.TABLE) {
            dimensions.submit(id, user.getUserName());
            if (tables.queryById(id).getTableType() != DimensionTableTypeEnum.DIM) {
                if (target == null || target.getDatasourceId() == null) {
                    throw new IllegalArgumentException("审核时必须指定发布目标");
                }
                DataSource source = dataSources.getDataSourceForPublish(user,
                        ProjectCodeContext.getProjectCode(), target.getDatasourceId());
                target.setReviewRevision(null);
                DimensionDorisPublishVO plan = doris.preview(id, target, source);
                if (!plan.getDdlHash().equals(target.getConfirmedDdlHash())) {
                    throw new IllegalArgumentException("DDL 已变化，请重新预览");
                }
                database = plan.getTargetDatabase();
            } else {
                target = null;
            }
        } else {
            indicator(type).submit(id, user.getUserName());
            target = null;
        }
        transition(review, user, APPROVED, null, target, database, version(type, id, null).getVersionNumber());
    }

    @Override
    public void verifyPublish(User user, String id, DimensionDorisPublishDTO target) {
        permit(admin(user, project()));
        ModelReviewPO review = find(ModelAsset.TABLE, id);
        VersionManagementPO latest = version(ModelAsset.TABLE, id, null);
        if (latest == null || !latest.getVersionNumber().equals(target.getVersionNumber())) {
            throw new IllegalArgumentException("模型版本已变化，请刷新预览");
        }
        if (review == null) {
            return;
        }
        permit(APPROVED.equals(review.getReviewState())
                && (review.getApprovedVersion() == null || review.getApprovedVersion().equals(latest.getVersionNumber())));
        if (review.getTargetSource() != null) {
            permit(review.getTargetSource().equals(target.getDatasourceId())
                    && review.getTargetModel().equals(String.valueOf(target.getTableModel()))
                    && Objects.equals(review.getTargetReplicas(), target.getReplicationNum()));
            target.setApprovedDatabase(review.getTargetDatabase());
        }
    }
}
