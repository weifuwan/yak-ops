package io.yak.ops.dataservice.query;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dataservice.api.vo.DataServiceApiVO;
import io.yak.ops.dataservice.execution.DataServiceFilterProcessor;
import io.yak.ops.dataservice.execution.DataServiceSqlCompiler;
import io.yak.ops.dataservice.support.DataServicePaths;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class DataServiceViewFactory {

    private final DataServiceSqlCompiler compiler;
    private final DataServiceFilterProcessor filterProcessor;

    private List<String> tags(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            List<String> values = JSONUtils.toList(raw, String.class);
            return values == null ? new ArrayList<>() : values;
        } catch (RuntimeException exception) {
            return new ArrayList<>();
        }
    }

    public DataServiceApiVO toView(DataServiceApiPO po) {
        DataServiceApiVO vo = new DataServiceApiVO();
        vo.setId(po.getId());
        vo.setName(po.getName());
        vo.setPath(po.getPath());
        vo.setRuntimePath(DataServicePaths.runtimePath(po.getPath()));
        vo.setDataSourceId(po.getDataSourceId());
        vo.setSql(po.getSqlText());
        vo.setParameterNames(compiler.parameterNames(po.getSqlText()));
        vo.setMaxRows(po.getMaxRows());
        vo.setTimeoutSeconds(po.getTimeoutSeconds());
        vo.setPaginationEnabled(po.getPaginationEnabled());
        vo.setEnabled(po.getEnabled());
        vo.setPublishedVersionId(po.getPublishedVersionId());
        vo.setPublishedVersionNo(po.getPublishedVersionNo());
        vo.setDraftDirty(po.getDraftDirty());
        vo.setAuthMode(po.getAuthMode());
        vo.setCacheEnabled(po.getCacheEnabled());
        vo.setCacheTtlSeconds(po.getCacheTtlSeconds());
        vo.setCacheMaxEntries(po.getCacheMaxEntries());
        vo.setCircuitBreakerEnabled(po.getCircuitBreakerEnabled());
        vo.setFailureThreshold(po.getCircuitFailureThreshold());
        vo.setRecoverySeconds(po.getCircuitRecoverySeconds());
        vo.setDescription(po.getDescription());
        vo.setFilterConfig(filterProcessor.parseOrEmpty(po.getFilterConfigJson()));
        vo.setDirectory(po.getDirectory());
        vo.setTags(tags(po.getTags()));
        vo.setOwner(po.getOwner());
        vo.setVisibility(po.getVisibility() == null ? "PROJECT" : po.getVisibility());
        vo.setSourceType(po.getSourceType());
        vo.setSourceRef(po.getSourceRef());
        vo.setSourceRevisionId(po.getSourceRevisionId());
        vo.setSourceRevisionNo(po.getSourceRevisionNo());
        vo.setCreateTime(po.getCreateTime());
        vo.setUpdateTime(po.getUpdateTime());
        return vo;
    }
}