package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceApiVersionPO;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiVersionDao;
import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.vo.DataServiceVersionDiffVO;
import io.yak.ops.dataservice.api.vo.DataServiceVersionVO;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.execution.DataServiceFilterProcessor;
import io.yak.ops.dataservice.execution.DataServiceSqlCompiler;
import io.yak.ops.dataservice.service.DataServiceMaskPolicyService;
import io.yak.ops.dataservice.service.DataServiceVersionService;
import io.yak.ops.dataservice.support.DataServicePaths;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataServiceVersionServiceImpl extends BaseServiceImpl implements DataServiceVersionService {

    private static final Set<String> PAGINATION_NAMES = new HashSet<>(Arrays.asList(
            "pageNum", "pageSize", "returnTotalNum"));

    private final DataServiceApiDao apiDao;
    private final DataServiceApiVersionDao versionDao;
    private final DataSourceDao dataSourceDao;
    private final DataServiceSqlCompiler sqlCompiler;
    private final DataServiceFilterProcessor filterProcessor;
    private final DataServiceMaskPolicyService maskPolicyService;

    @Override
    public List<DataServiceVersionVO> listVersions(long projectCode, long apiId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        List<DataServiceApiVersionPO> rows = versionDao.queryByApiId(apiId);
        List<DataServiceVersionVO> result = new ArrayList<>(rows.size());
        for (DataServiceApiVersionPO row : rows) {
            result.add(toView(api, row));
        }
        return result;
    }

    @Override
    public DataServiceVersionVO getVersion(long projectCode, long apiId, long versionId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        return toView(api, requireVersion(apiId, versionId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceVersionVO publish(long projectCode, long apiId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        validateDraft(api);
        ensurePublishedPathAvailable(api.getPath(), apiId);
        DataServiceApiVersionPO latest = versionDao.queryLatest(apiId);
        int versionNo = latest == null || latest.getVersionNo() == null ? 1 : latest.getVersionNo() + 1;
        Date now = new Date();
        versionDao.archiveActiveByApi(apiId);
        DataServiceApiVersionPO version = new DataServiceApiVersionPO();
        version.setApiId(apiId);
        version.setProjectCode(projectCode);
        version.setVersionNo(versionNo);
        applySnapshot(version, api);
        version.setStatus(DataServiceApiVersionPO.STATUS_PUBLISHED);
        version.setCreateTime(now);
        versionDao.insert(version);

        api.setPublishedVersionId(version.getId());
        api.setPublishedVersionNo(versionNo);
        api.setDraftDirty(false);
        api.setEnabled(true);
        api.setRuntimeGeneration(nextGeneration(api.getRuntimeGeneration()));
        api.setUpdateTime(now);
        apiDao.updateById(api);
        return toView(api, version);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceVersionVO rollback(long projectCode, long apiId, long versionId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        DataServiceApiVersionPO version = requireVersion(apiId, versionId);
        validateSnapshot(version);
        ensurePublishedPathAvailable(version.getPath(), apiId);
        Date now = new Date();
        versionDao.archiveActiveByApi(apiId);
        applyDraft(api, version);
        api.setPublishedVersionId(version.getId());
        api.setPublishedVersionNo(version.getVersionNo());
        api.setDraftDirty(false);
        api.setEnabled(true);
        api.setRuntimeGeneration(nextGeneration(api.getRuntimeGeneration()));
        api.setUpdateTime(now);
        apiDao.updateById(api);
        version.setStatus(DataServiceApiVersionPO.STATUS_PUBLISHED);
        versionDao.updateById(version);
        return toView(api, version);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void takeOffline(long projectCode, long apiId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        DataServiceApiVersionPO current = currentVersion(api);
        if (!Boolean.TRUE.equals(api.getEnabled())
                && (current == null || DataServiceApiVersionPO.STATUS_OFFLINE.equals(current.getStatus()))) {
            return;
        }
        Date now = new Date();
        api.setEnabled(false);
        api.setRuntimeGeneration(nextGeneration(api.getRuntimeGeneration()));
        api.setUpdateTime(now);
        apiDao.updateById(api);
        if (current != null) {
            current.setStatus(DataServiceApiVersionPO.STATUS_OFFLINE);
            versionDao.updateById(current);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void bringOnline(long projectCode, long apiId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        DataServiceApiVersionPO current = currentVersion(api);
        if (current == null) {
            throw new IllegalArgumentException("请先发布版本后再上线");
        }
        if (Boolean.TRUE.equals(api.getEnabled())
                && DataServiceApiVersionPO.STATUS_PUBLISHED.equals(current.getStatus())) {
            return;
        }
        ensurePublishedPathAvailable(current.getPath(), apiId);
        Date now = new Date();
        api.setEnabled(true);
        api.setRuntimeGeneration(nextGeneration(api.getRuntimeGeneration()));
        api.setUpdateTime(now);
        apiDao.updateById(api);
        current.setStatus(DataServiceApiVersionPO.STATUS_PUBLISHED);
        versionDao.updateById(current);
    }

    @Override
    public List<DataServiceVersionDiffVO> compare(long projectCode, long apiId,
                                                  Long leftVersionId, Long rightVersionId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        DataServiceApiVersionPO leftVersion = leftVersionId == null ? null : requireVersion(apiId, leftVersionId);
        DataServiceApiVersionPO rightVersion = rightVersionId == null ? null : requireVersion(apiId, rightVersionId);
        Map<String, String> left = snapshotValues(api, leftVersion);
        Map<String, String> right = snapshotValues(api, rightVersion);
        List<DataServiceVersionDiffVO> result = new ArrayList<>();
        addDiff(result, "name", "服务名称", left.get("name"), right.get("name"));
        addDiff(result, "path", "调用路径", left.get("path"), right.get("path"));
        addDiff(result, "dataSourceId", "数据源", left.get("dataSourceId"), right.get("dataSourceId"));
        addDiff(result, "sqlText", "SQL", left.get("sqlText"), right.get("sqlText"));
        addDiff(result, "parameterNames", "命名参数", left.get("parameterNames"), right.get("parameterNames"));
        addDiff(result, "maxRows", "最大返回行数", left.get("maxRows"), right.get("maxRows"));
        addDiff(result, "timeoutSeconds", "超时时间（秒）", left.get("timeoutSeconds"), right.get("timeoutSeconds"));
        addDiff(result, "paginationEnabled", "分页", left.get("paginationEnabled"), right.get("paginationEnabled"));
        addDiff(result, "filterConfig", "过滤器", left.get("filterConfig"), right.get("filterConfig"));
        addDiff(result, "description", "说明", left.get("description"), right.get("description"));
        return result;
    }

    @Override
    public void deleteForApi(long apiId) {
        versionDao.deleteByApiId(apiId);
    }

    private DataServiceApiPO requireApi(long projectCode, long apiId) {
        DataServiceApiPO api = apiDao.queryByIdAndProject(apiId, projectCode);
        if (api == null) {
            throw new DataServiceNotFoundException("数据服务不存在：" + apiId);
        }
        return api;
    }

    private DataServiceApiVersionPO requireVersion(long apiId, long versionId) {
        DataServiceApiVersionPO version = versionDao.queryByIdAndApi(versionId, apiId);
        if (version == null) {
            throw new DataServiceNotFoundException("版本不存在：" + versionId);
        }
        return version;
    }

    private DataServiceApiVersionPO currentVersion(DataServiceApiPO api) {
        if (api.getPublishedVersionId() == null) {
            return null;
        }
        return versionDao.queryByIdAndApi(api.getPublishedVersionId(), api.getId());
    }

    private void validateDraft(DataServiceApiPO api) {
        DataServicePaths.normalizePath(api.getPath());
        if (api.getDataSourceId() == null || api.getDataSourceId() <= 0L
                || api.getDataSourceId() > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("请选择有效的数据源");
        }
        DataSource dataSource = dataSourceDao.queryByIdAndProjectCode(
                api.getDataSourceId().intValue(), api.getProjectCode());
        if (dataSource == null) {
            throw new IllegalArgumentException("数据源不存在或不属于当前项目");
        }
        validateSql(api.getSqlText(), Boolean.TRUE.equals(api.getPaginationEnabled()));
        validateFilters(api.getProjectCode(), api.getFilterConfigJson(), api.getSqlText());
    }

    private void validateSnapshot(DataServiceApiVersionPO version) {
        DataServicePaths.normalizePath(version.getPath());
        if (version.getDataSourceId() == null || version.getDataSourceId() <= 0L
                || version.getDataSourceId() > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("版本数据源配置无效");
        }
        DataSource dataSource = dataSourceDao.queryByIdAndProjectCode(
                version.getDataSourceId().intValue(), version.getProjectCode());
        if (dataSource == null) {
            throw new IllegalArgumentException("数据源不存在或不属于当前项目");
        }
        validateSql(version.getSqlText(), Boolean.TRUE.equals(version.getPaginationEnabled()));
        validateFilters(version.getProjectCode(), version.getFilterConfigJson(), version.getSqlText());
    }

    private void validateFilters(long projectCode, String filterConfigJson, String sql) {
        DataServiceFilterConfig config = filterProcessor.parse(filterConfigJson);
        DataServiceFilterConfig normalized = filterProcessor.normalize(
                config, sqlCompiler.parameterNames(sql));
        maskPolicyService.validateReferences(projectCode, normalized);
    }

    private void validateSql(String sql, boolean paginationEnabled) {
        sqlCompiler.validateSelectOnly(sql);
        if (paginationEnabled) {
            for (String parameterName : sqlCompiler.parameterNames(sql)) {
                if (PAGINATION_NAMES.contains(parameterName)) {
                    throw new IllegalArgumentException("开启分页时 SQL 参数不能使用系统分页参数名：" + parameterName);
                }
            }
        }
    }

    private void ensurePublishedPathAvailable(String path, long apiId) {
        if (versionDao.countPublishedPathExcludingApi(path, apiId) > 0) {
            throw new IllegalArgumentException("调用路径已被其他已发布 API 占用：" + path);
        }
    }

    private void applySnapshot(DataServiceApiVersionPO target, DataServiceApiPO source) {
        target.setName(source.getName());
        target.setPath(source.getPath());
        target.setDataSourceId(source.getDataSourceId());
        target.setSqlText(source.getSqlText());
        target.setMaxRows(source.getMaxRows());
        target.setTimeoutSeconds(source.getTimeoutSeconds());
        target.setPaginationEnabled(source.getPaginationEnabled());
        target.setDescription(source.getDescription());
        target.setFilterConfigJson(source.getFilterConfigJson());
        target.setSourceType(source.getSourceType());
        target.setSourceRef(source.getSourceRef());
        target.setSourceRevisionId(source.getSourceRevisionId());
        target.setSourceRevisionNo(source.getSourceRevisionNo());
    }

    private void applyDraft(DataServiceApiPO target, DataServiceApiVersionPO source) {
        target.setName(source.getName());
        target.setPath(source.getPath());
        target.setDataSourceId(source.getDataSourceId());
        target.setSqlText(source.getSqlText());
        target.setMaxRows(source.getMaxRows());
        target.setTimeoutSeconds(source.getTimeoutSeconds());
        target.setPaginationEnabled(source.getPaginationEnabled());
        target.setDescription(source.getDescription());
        target.setFilterConfigJson(source.getFilterConfigJson());
        target.setSourceType(source.getSourceType());
        target.setSourceRef(source.getSourceRef());
        target.setSourceRevisionId(source.getSourceRevisionId());
        target.setSourceRevisionNo(source.getSourceRevisionNo());
    }

    private DataServiceVersionVO toView(DataServiceApiPO api, DataServiceApiVersionPO po) {
        DataServiceVersionVO vo = new DataServiceVersionVO();
        vo.setId(po.getId());
        vo.setApiId(po.getApiId());
        vo.setVersionNo(po.getVersionNo());
        vo.setName(po.getName());
        vo.setPath(po.getPath());
        vo.setRuntimePath(DataServicePaths.runtimePath(po.getPath()));
        vo.setDataSourceId(po.getDataSourceId());
        vo.setSql(po.getSqlText());
        vo.setParameterNames(sqlCompiler.parameterNames(po.getSqlText()));
        vo.setMaxRows(po.getMaxRows());
        vo.setTimeoutSeconds(po.getTimeoutSeconds());
        vo.setPaginationEnabled(po.getPaginationEnabled());
        vo.setDescription(po.getDescription());
        vo.setFilterConfig(filterProcessor.parseOrEmpty(po.getFilterConfigJson()));
        vo.setStatus(po.getStatus());
        vo.setCurrent(api.getPublishedVersionId() != null
                && api.getPublishedVersionId().equals(po.getId()));
        vo.setCreateTime(po.getCreateTime());
        return vo;
    }

    private Map<String, String> snapshotValues(DataServiceApiPO api, DataServiceApiVersionPO version) {
        Map<String, String> values = new LinkedHashMap<>();
        String name = version == null ? api.getName() : version.getName();
        String path = version == null ? api.getPath() : version.getPath();
        Long dataSourceId = version == null ? api.getDataSourceId() : version.getDataSourceId();
        String sql = version == null ? api.getSqlText() : version.getSqlText();
        Integer maxRows = version == null ? api.getMaxRows() : version.getMaxRows();
        Integer timeoutSeconds = version == null ? api.getTimeoutSeconds() : version.getTimeoutSeconds();
        Boolean paginationEnabled = version == null ? api.getPaginationEnabled() : version.getPaginationEnabled();
        String description = version == null ? api.getDescription() : version.getDescription();
        String filterConfig = version == null ? api.getFilterConfigJson() : version.getFilterConfigJson();
        values.put("name", text(name));
        values.put("path", text(path));
        values.put("dataSourceId", text(dataSourceId));
        values.put("sqlText", text(sql));
        values.put("parameterNames", StringUtils.isBlank(sql) ? "-"
                : text(sqlCompiler.parameterNames(sql).isEmpty()
                        ? "-" : sqlCompiler.parameterNames(sql)));
        values.put("maxRows", text(maxRows));
        values.put("timeoutSeconds", text(timeoutSeconds));
        values.put("paginationEnabled", Boolean.TRUE.equals(paginationEnabled) ? "开启" : "关闭");
        values.put("filterConfig", filterProcessor.describe(filterProcessor.parseOrEmpty(filterConfig)));
        values.put("description", text(description));
        return values;
    }

    private void addDiff(List<DataServiceVersionDiffVO> result, String field, String label,
                         String left, String right) {
        result.add(new DataServiceVersionDiffVO(field, label, left, right, !Objects.equals(left, right)));
    }

    private String text(Object value) {
        if (value == null) {
            return "-";
        }
        String text = String.valueOf(value);
        return StringUtils.isBlank(text) ? "-" : text;
    }

    private long nextGeneration(Long current) {
        long value = current == null || current <= 0L ? 1L : current;
        return value == Long.MAX_VALUE ? 1L : value + 1L;
    }
}
