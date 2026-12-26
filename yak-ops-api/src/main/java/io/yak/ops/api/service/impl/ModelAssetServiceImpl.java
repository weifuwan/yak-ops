package io.yak.ops.api.service.impl;

import io.yak.ops.api.service.ModelAsset;
import io.yak.ops.api.service.ModelAssetService;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.DimensionDorisPublishPO;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.DimensionTablePO;
import io.yak.ops.dao.entity.ModelingBasePO;
import io.yak.ops.dao.entity.Project;
import io.yak.ops.dao.entity.ProjectUser;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.VersionManagementPO;
import io.yak.ops.dao.entity.enums.DorisPublishStatusEnum;
import io.yak.ops.dao.repository.ProjectDao;
import io.yak.ops.dao.repository.ProjectUserDao;
import io.yak.ops.dao.repository.modeling.DimensionDorisPublishDao;
import io.yak.ops.dao.repository.modeling.DimensionTableDao;
import io.yak.ops.dao.repository.modeling.DimensionTableFieldDao;
import io.yak.ops.dao.repository.modeling.ModelingAssetDao;
import io.yak.ops.dao.repository.modeling.VersionManagementDao;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Resource;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

@Service
public class ModelAssetServiceImpl extends BaseServiceImpl implements ModelAssetService {

    @Resource
    private ProjectDao projects;

    @Resource
    private ProjectUserDao memberships;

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

    private boolean admin(User user, Project project) {
        return isAdmin(user) || project.getUserId().equals(user.getId());
    }

    private ProjectUser writer(Project project, int userId) {
        ProjectUser member = memberships.queryProjectRelation(project.getId(), userId);
        return member != null && member.getPerm() == Constants.DEFAULT_ADMIN_PERMISSION ? member : null;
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

    private void lock(ModelAsset type, String id) {
        asset(type, id, true);
        if (type == ModelAsset.TABLE && publishes.queryCount(new QueryWrapper<DimensionDorisPublishPO>()
                .eq("table_id", id).in("status", "PENDING", "RUNNING")) > 0) {
            throw new IllegalArgumentException("发布执行中，请稍后重试");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public <T> T write(ModelAsset type, String id, Supplier<T> change) {
        lock(type, id);
        return change.get();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public <T> T writeTables(List<String> ids, Supplier<T> change) {
        for (String id : ids) {
            lock(ModelAsset.TABLE, id);
        }
        return change.get();
    }

    private VersionManagementPO version(ModelAsset type, String id, Integer number) {
        return versions.queryOne(new QueryWrapper<VersionManagementPO>().eq("source_table_id", id)
                .eq("version_type", type.getVersionType()).eq(number != null, "version_number", number)
                .orderByDesc("version_number").last("limit 1"));
    }

    @Override
    public void requireCurrentVersion(String id, Integer versionNumber) {
        VersionManagementPO latest = version(ModelAsset.TABLE, id, null);
        if (latest == null || !latest.getVersionNumber().equals(versionNumber)) {
            throw new IllegalArgumentException("模型版本已变化，请刷新预览");
        }
    }

    private DimensionDorisPublishPO published(String id) {
        return publishes.queryOne(new QueryWrapper<DimensionDorisPublishPO>().eq("table_id", id)
                .eq("status", DorisPublishStatusEnum.SUCCESS).orderByDesc("create_time").last("limit 1"));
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
        return result;
    }
}
