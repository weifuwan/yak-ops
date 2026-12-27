package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiKeyDao;
import io.yak.ops.dao.repository.dataservice.DataServiceConsumerDao;
import io.yak.ops.dao.repository.dataservice.DataServiceDocumentationDao;
import io.yak.ops.dao.repository.dataservice.DataServiceIpAccessDao;
import io.yak.ops.dataservice.api.dto.DataServiceApiRequest;
import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.vo.DataServiceApiVO;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.execution.DataServiceFilterProcessor;
import io.yak.ops.dataservice.execution.DataServiceSqlCompiler;
import io.yak.ops.dataservice.query.DataServiceViewFactory;
import io.yak.ops.dataservice.service.DataServiceAlertService;
import io.yak.ops.dataservice.service.DataServiceApiService;
import io.yak.ops.dataservice.service.DataServiceMaskPolicyService;
import io.yak.ops.dataservice.service.DataServiceVersionService;
import io.yak.ops.dataservice.support.DataServicePaths;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataServiceApiServiceImpl extends BaseServiceImpl implements DataServiceApiService {

    private static final Set<String> PAGINATION_NAMES = new HashSet<>(Arrays.asList(
            "pageNum", "pageSize", "returnTotalNum"));

    private final DataServiceApiDao apiDao;
    private final DataSourceDao dataSourceDao;
    private final DataServiceApiKeyDao apiKeyDao;
    private final DataServiceIpAccessDao ipAccessDao;
    private final DataServiceDocumentationDao documentationDao;
    private final DataServiceConsumerDao consumerDao;
    private final DataServiceSqlCompiler sqlCompiler;
    private final DataServiceFilterProcessor filterProcessor;
    private final DataServiceMaskPolicyService maskPolicyService;
    private final DataServiceViewFactory viewFactory;
    private final DataServiceVersionService versionService;
    private final DataServiceAlertService alertService;

    @Override
    public IPage<DataServiceApiVO> listApis(long projectCode, String keyword, Boolean enabled,
                                            String authMode, int pageNo, int pageSize) {
        return listApis(projectCode, keyword, enabled, authMode, null, null, true, pageNo, pageSize);
    }

    @Override
    public IPage<DataServiceApiVO> listApis(long projectCode, String keyword, Boolean enabled,
                                            String authMode, String directory, String viewer,
                                            boolean includePrivate, int pageNo, int pageSize) {
        IPage<DataServiceApiPO> page = apiDao.queryPageByProject(
                new Page<DataServiceApiPO>(pageNo, pageSize), projectCode,
                StringUtils.trimToNull(keyword), enabled, StringUtils.trimToNull(authMode),
                normalizeDirectory(directory), StringUtils.trimToNull(viewer), includePrivate);
        Page<DataServiceApiVO> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        List<DataServiceApiVO> records = new ArrayList<>(page.getRecords().size());
        for (DataServiceApiPO po : page.getRecords()) {
            records.add(viewFactory.toView(po));
        }
        result.setRecords(records);
        return result;
    }

    @Override
    public List<String> listDirectories(long projectCode, String viewer, boolean includePrivate) {
        return apiDao.queryDirectories(projectCode, StringUtils.trimToNull(viewer), includePrivate);
    }

    @Override
    public boolean isApiVisible(long projectCode, long apiId, String viewer, boolean projectAdmin) {
        DataServiceApiPO api = apiDao.queryByIdAndProject(apiId, projectCode);
        if (api == null) {
            return true;
        }
        if (!"PRIVATE".equalsIgnoreCase(api.getVisibility())) {
            return true;
        }
        return projectAdmin || (StringUtils.isNotBlank(viewer)
                && viewer.equalsIgnoreCase(api.getOwner()));
    }

    @Override
    public List<DataServiceApiVO> listAllApis(long projectCode) {
        List<DataServiceApiPO> rows = apiDao.queryAllByProject(projectCode);
        List<DataServiceApiVO> result = new ArrayList<>(rows.size());
        for (DataServiceApiPO po : rows) {
            result.add(viewFactory.toView(po));
        }
        return result;
    }

    @Override
    public DataServiceApiVO getApi(long projectCode, long id) {
        return viewFactory.toView(requireApi(projectCode, id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceApiVO createApi(long projectCode, DataServiceApiRequest request) {
        ValidatedApi values = validate(projectCode, request, null);
        Date now = new Date();
        DataServiceApiPO po = new DataServiceApiPO();
        po.setProjectCode(projectCode);
        po.setName(values.name);
        po.setPath(values.path);
        po.setDataSourceId(values.dataSourceId);
        po.setSqlText(values.sql);
        po.setMaxRows(values.maxRows);
        po.setTimeoutSeconds(values.timeoutSeconds);
        po.setPaginationEnabled(values.paginationEnabled);
        po.setEnabled(false);
        po.setAuthMode("NONE");
        po.setCacheEnabled(false);
        po.setCacheTtlSeconds(60);
        po.setCacheMaxEntries(200);
        po.setCircuitBreakerEnabled(true);
        po.setCircuitFailureThreshold(5);
        po.setCircuitRecoverySeconds(30);
        po.setRuntimeGeneration(1L);
        po.setPublishedVersionId(null);
        po.setPublishedVersionNo(null);
        po.setDraftDirty(true);
        po.setDescription(values.description);
        po.setFilterConfigJson(values.filterConfigJson);
        po.setDirectory(normalizeDirectory(request.getDirectory()));
        po.setTags(serializeTags(normalizeTags(request.getTags())));
        po.setOwner(normalizeOwner(request.getOwner()));
        po.setVisibility(normalizeVisibility(request.getVisibility(), "PROJECT"));
        po.setSourceType("MANUAL");
        po.setCreateTime(now);
        po.setUpdateTime(now);
        apiDao.insert(po);
        if (Boolean.TRUE.equals(request.getEnabled())) {
            versionService.publish(projectCode, po.getId());
            po = requireApi(projectCode, po.getId());
        }
        return viewFactory.toView(po);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceApiVO updateApi(long projectCode, long id, DataServiceApiRequest request) {
        DataServiceApiPO existing = requireApi(projectCode, id);
        if (Boolean.TRUE.equals(existing.getEnabled())) {
            throw new IllegalArgumentException("请先下线数据服务后再编辑");
        }
        ValidatedApi values = validate(projectCode, request, existing);
        existing.setName(values.name);
        existing.setPath(values.path);
        existing.setDataSourceId(values.dataSourceId);
        existing.setSqlText(values.sql);
        existing.setMaxRows(values.maxRows);
        existing.setTimeoutSeconds(values.timeoutSeconds);
        existing.setPaginationEnabled(values.paginationEnabled);
        existing.setDescription(values.description);
        existing.setFilterConfigJson(values.filterConfigJson);
        if (request.getDirectory() != null) {
            existing.setDirectory(normalizeDirectory(request.getDirectory()));
        }
        if (request.getTags() != null) {
            existing.setTags(serializeTags(normalizeTags(request.getTags())));
        }
        if (request.getOwner() != null) {
            existing.setOwner(normalizeOwner(request.getOwner()));
        }
        if (request.getVisibility() != null) {
            existing.setVisibility(normalizeVisibility(request.getVisibility(), existing.getVisibility()));
        }
        existing.setDraftDirty(true);
        existing.setUpdateTime(new Date());
        apiDao.updateById(existing);
        return viewFactory.toView(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceApiVO setEnabled(long projectCode, long id, boolean enabled) {
        DataServiceApiPO existing = requireApi(projectCode, id);
        if (enabled) {
            if (existing.getPublishedVersionId() == null) {
                versionService.publish(projectCode, id);
            } else {
                versionService.bringOnline(projectCode, id);
            }
        } else {
            versionService.takeOffline(projectCode, id);
        }
        return viewFactory.toView(requireApi(projectCode, id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteApi(long projectCode, long id) {
        DataServiceApiPO existing = requireApi(projectCode, id);
        if (Boolean.TRUE.equals(existing.getEnabled())) {
            throw new IllegalArgumentException("请先下线数据服务后再删除");
        }
        apiKeyDao.deleteByApiId(id);
        ipAccessDao.deleteByApiId(id);
        documentationDao.deleteByApiId(id);
        consumerDao.deleteGrantsByApiId(id);
        versionService.deleteForApi(id);
        alertService.deleteForApi(id);
        apiDao.deleteById(id);
    }

    private DataServiceApiPO requireApi(long projectCode, long id) {
        DataServiceApiPO api = apiDao.queryByIdAndProject(id, projectCode);
        if (api == null) {
            throw new DataServiceNotFoundException("数据服务不存在：" + id);
        }
        return api;
    }

    private ValidatedApi validate(long projectCode, DataServiceApiRequest request, DataServiceApiPO existing) {
        if (request == null) {
            throw new IllegalArgumentException("数据服务配置不能为空");
        }
        String name = StringUtils.trimToNull(request.getName());
        if (name == null) {
            throw new IllegalArgumentException("服务名称不能为空");
        }
        if (name.length() > 128) {
            throw new IllegalArgumentException("服务名称不能超过 128 个字符");
        }
        String path = DataServicePaths.normalizePath(request.getPath());
        Long excludeId = existing == null ? null : existing.getId();
        if (apiDao.existsByPath(path, excludeId)) {
            throw new IllegalArgumentException("服务路径已存在：" + path);
        }
        Long dataSourceId = request.getDataSourceId();
        if (dataSourceId == null || dataSourceId <= 0L || dataSourceId > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("请选择有效的数据源");
        }
        DataSource dataSource = dataSourceDao.queryByIdAndProjectCode(dataSourceId.intValue(), projectCode);
        if (dataSource == null) {
            throw new IllegalArgumentException("数据源不存在或不属于当前项目");
        }
        String sql = StringUtils.trimToNull(request.getSql());
        sqlCompiler.validateSelectOnly(sql);
        List<String> parameterNames = sqlCompiler.parameterNames(sql);
        boolean paginationEnabled = Boolean.TRUE.equals(request.getPaginationEnabled());
        if (paginationEnabled) {
            for (String parameterName : parameterNames) {
                if (PAGINATION_NAMES.contains(parameterName)) {
                    throw new IllegalArgumentException("开启分页时 SQL 参数不能使用系统分页参数名：" + parameterName);
                }
            }
        }
        int maxRows = request.getMaxRows() == null ? 1000 : request.getMaxRows();
        if (maxRows < 1 || maxRows > 10000) {
            throw new IllegalArgumentException("最大返回行数必须在 1~10000 之间");
        }
        int timeoutSeconds = request.getTimeoutSeconds() == null ? 30 : request.getTimeoutSeconds();
        if (timeoutSeconds < 1 || timeoutSeconds > 3600) {
            throw new IllegalArgumentException("超时时间必须在 1~3600 秒之间");
        }
        String description = StringUtils.trimToNull(request.getDescription());
        if (description != null && description.length() > 500) {
            throw new IllegalArgumentException("说明不能超过 500 个字符");
        }
        DataServiceFilterConfig input = request.getFilterConfig();
        if (input == null && existing != null) {
            input = filterProcessor.parseOrEmpty(existing.getFilterConfigJson());
        }
        DataServiceFilterConfig filterConfig = filterProcessor.normalize(input, parameterNames);
        maskPolicyService.validateReferences(projectCode, filterConfig);
        String filterConfigJson = filterProcessor.serialize(filterConfig);
        return new ValidatedApi(name, path, dataSourceId, sql, maxRows, timeoutSeconds,
                paginationEnabled, description, filterConfigJson);
    }

    private String normalizeDirectory(String value) {
        String directory = StringUtils.trimToNull(value);
        if (directory == null) {
            return null;
        }
        String normalized = "/" + directory;
        normalized = normalized.replaceAll("/{2,}", "/");
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.length() > 128) {
            throw new IllegalArgumentException("目录不能超过 128 个字符");
        }
        return normalized;
    }

    private List<String> normalizeTags(List<String> input) {
        if (input == null) {
            return new ArrayList<>();
        }
        List<String> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String item : input) {
            String tag = StringUtils.trimToNull(item);
            if (tag == null) {
                continue;
            }
            if (tag.length() > 20) {
                throw new IllegalArgumentException("单个标签不能超过 20 个字符：" + tag);
            }
            if (seen.add(tag)) {
                result.add(tag);
            }
        }
        if (result.size() > 5) {
            throw new IllegalArgumentException("标签数量不能超过 5 个");
        }
        return result;
    }

    private String serializeTags(List<String> tags) {
        return tags == null || tags.isEmpty() ? null : JSONUtils.toJsonString(tags);
    }

    private String normalizeOwner(String value) {
        String owner = StringUtils.trimToNull(value);
        if (owner != null && owner.length() > 64) {
            throw new IllegalArgumentException("负责人不能超过 64 个字符");
        }
        return owner;
    }

    private String normalizeVisibility(String value, String fallback) {
        String visibility = StringUtils.trimToNull(value);
        if (visibility == null) {
            visibility = StringUtils.defaultIfBlank(fallback, "PROJECT");
        }
        visibility = visibility.toUpperCase(Locale.ROOT);
        if (!"PROJECT".equals(visibility) && !"PRIVATE".equals(visibility)) {
            throw new IllegalArgumentException("不支持的可见范围：" + visibility);
        }
        return visibility;
    }

    private static final class ValidatedApi {

        private final String name;
        private final String path;
        private final Long dataSourceId;
        private final String sql;
        private final int maxRows;
        private final int timeoutSeconds;
        private final boolean paginationEnabled;
        private final String description;
        private final String filterConfigJson;

        private ValidatedApi(String name, String path, Long dataSourceId, String sql,
                             int maxRows, int timeoutSeconds, boolean paginationEnabled,
                             String description, String filterConfigJson) {
            this.name = name;
            this.path = path;
            this.dataSourceId = dataSourceId;
            this.sql = sql;
            this.maxRows = maxRows;
            this.timeoutSeconds = timeoutSeconds;
            this.paginationEnabled = paginationEnabled;
            this.description = description;
            this.filterConfigJson = filterConfigJson;
        }
    }
}
