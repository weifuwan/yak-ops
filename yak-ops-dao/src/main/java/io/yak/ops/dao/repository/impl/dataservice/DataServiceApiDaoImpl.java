package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceApiVersionPO;
import io.yak.ops.dao.mapper.DataServiceApiMapper;
import io.yak.ops.dao.mapper.DataServiceApiVersionMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.NonNull;

@Repository
public class DataServiceApiDaoImpl extends BaseDao<DataServiceApiPO, DataServiceApiMapper>
        implements DataServiceApiDao {

    private final DataServiceApiVersionMapper versionMapper;

    public DataServiceApiDaoImpl(@NonNull DataServiceApiMapper mapper,
                                 @NonNull DataServiceApiVersionMapper versionMapper) {
        super(mapper);
        this.versionMapper = versionMapper;
    }

    @Override
    public DataServiceApiPO queryByIdAndProject(long id, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceApiPO>()
                .eq("id", id).eq("project_code", projectCode));
    }

    @Override
    public DataServiceApiPO queryByPath(String path) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceApiPO>().eq("path", path));
    }

    @Override
    public DataServiceApiPO queryPublishedByPath(String path) {
        List<DataServiceApiVersionPO> versions = versionMapper.selectList(
                new QueryWrapper<DataServiceApiVersionPO>()
                        .eq("path", path)
                        .eq("status", DataServiceApiVersionPO.STATUS_PUBLISHED)
                        .orderByDesc("id")
                        .last("LIMIT 1"));
        if (versions.isEmpty()) {
            return mybatisMapper.selectOne(new QueryWrapper<DataServiceApiPO>()
                    .eq("path", path).eq("enabled", true).isNull("published_version_id")
                    .last("LIMIT 1"));
        }
        DataServiceApiVersionPO version = versions.get(0);
        DataServiceApiPO api = mybatisMapper.selectById(version.getApiId());
        if (api == null || !Boolean.TRUE.equals(api.getEnabled())) {
            return null;
        }
        api.setName(version.getName());
        api.setPath(version.getPath());
        api.setDataSourceId(version.getDataSourceId());
        api.setSqlText(version.getSqlText());
        api.setMaxRows(version.getMaxRows());
        api.setTimeoutSeconds(version.getTimeoutSeconds());
        api.setPaginationEnabled(version.getPaginationEnabled());
        api.setDescription(version.getDescription());
        api.setFilterConfigJson(version.getFilterConfigJson());
        api.setSourceType(version.getSourceType());
        api.setSourceRef(version.getSourceRef());
        api.setSourceRevisionId(version.getSourceRevisionId());
        api.setSourceRevisionNo(version.getSourceRevisionNo());
        return api;
    }

    @Override
    public List<DataServiceApiPO> queryByProject(long projectCode, String keyword, Boolean enabled, String authMode) {
        return mybatisMapper.selectList(projectQuery(projectCode, keyword, enabled, authMode,
                null, null, true).orderByDesc("update_time", "id"));
    }

    @Override
    public IPage<DataServiceApiPO> queryPageByProject(Page<DataServiceApiPO> page, long projectCode,
                                                      String keyword, Boolean enabled, String authMode,
                                                      String directory, String viewer, boolean includePrivate) {
        return mybatisMapper.selectPage(page, projectQuery(projectCode, keyword, enabled, authMode,
                directory, viewer, includePrivate).orderByDesc("update_time", "id"));
    }

    @Override
    public List<String> queryDirectories(long projectCode, String viewer, boolean includePrivate) {
        QueryWrapper<DataServiceApiPO> wrapper = new QueryWrapper<DataServiceApiPO>()
                .select("DISTINCT directory")
                .eq("project_code", projectCode)
                .isNotNull("directory")
                .ne("directory", "");
        applyVisibility(wrapper, viewer, includePrivate);
        List<Object> values = mybatisMapper.selectObjs(wrapper);
        List<String> result = new ArrayList<>();
        if (values != null) {
            for (Object value : values) {
                if (value == null) {
                    continue;
                }
                String directory = String.valueOf(value).trim();
                if (!directory.isEmpty() && !result.contains(directory)) {
                    result.add(directory);
                }
            }
        }
        Collections.sort(result);
        return result;
    }

    @Override
    public List<DataServiceApiPO> queryAllByProject(long projectCode) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceApiPO>()
                .eq("project_code", projectCode).orderByDesc("update_time", "id"));
    }

    @Override
    public long countByProject(long projectCode) {
        return mybatisMapper.selectCount(new QueryWrapper<DataServiceApiPO>().eq("project_code", projectCode));
    }

    @Override
    public boolean existsByPath(String path, Long excludeId) {
        QueryWrapper<DataServiceApiPO> wrapper = new QueryWrapper<DataServiceApiPO>().eq("path", path);
        if (excludeId != null) {
            wrapper.ne("id", excludeId);
        }
        return mybatisMapper.selectCount(wrapper) > 0;
    }

    private QueryWrapper<DataServiceApiPO> projectQuery(long projectCode, String keyword,
                                                        Boolean enabled, String authMode,
                                                        String directory, String viewer,
                                                        boolean includePrivate) {
        QueryWrapper<DataServiceApiPO> wrapper = new QueryWrapper<DataServiceApiPO>()
                .eq("project_code", projectCode);
        if (StringUtils.isNotBlank(keyword)) {
            wrapper.and(w -> w.like("name", keyword)
                    .or().like("path", keyword)
                    .or().like("directory", keyword)
                    .or().like("tags", keyword)
                    .or().like("owner", keyword));
        }
        if (enabled != null) {
            wrapper.eq("enabled", enabled);
        }
        if (StringUtils.isNotBlank(authMode)) {
            wrapper.eq("auth_mode", authMode);
        }
        if (StringUtils.isNotBlank(directory)) {
            wrapper.eq("directory", directory);
        }
        applyVisibility(wrapper, viewer, includePrivate);
        return wrapper;
    }

    private void applyVisibility(QueryWrapper<DataServiceApiPO> wrapper, String viewer,
                                 boolean includePrivate) {
        if (includePrivate) {
            return;
        }
        wrapper.and(w -> {
            w.isNull("visibility").or().eq("visibility", "PROJECT");
            if (StringUtils.isNotBlank(viewer)) {
                w.or().eq("owner", viewer);
            }
        });
    }
}
