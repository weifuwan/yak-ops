package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.mapper.QualityMetadataMapper;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.model.QualityLatestPublishRow;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.NonNull;

@Repository
public class QualityMetadataDaoImpl implements QualityMetadataDao {

    private final QualityMetadataMapper mybatisMapper;

    public QualityMetadataDaoImpl(@NonNull QualityMetadataMapper mybatisMapper) {
        this.mybatisMapper = mybatisMapper;
    }

    @Override
    public IPage<PublishedQualityTableRow> queryPublishedTables(
                                                                Page<PublishedQualityTableRow> page, long projectCode,
                                                                String keywordLike) {
        return mybatisMapper.queryPublishedTables(page, projectCode, keywordLike);
    }

    @Override
    public PublishedQualityTableRow queryPublishedTable(long projectCode, String dimensionTableId) {
        return mybatisMapper.queryPublishedTable(projectCode, dimensionTableId);
    }

    @Override
    public List<DimensionTableFieldPO> queryFields(long projectCode, String dimensionTableId) {
        return mybatisMapper.queryFields(projectCode, dimensionTableId);
    }

    @Override
    public Map<String, String> queryLatestPublishIds(long projectCode, List<String> dimensionTableIds) {
        if (dimensionTableIds == null || dimensionTableIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (QualityLatestPublishRow row : mybatisMapper.queryLatestPublishes(projectCode, dimensionTableIds)) {
            if (row != null && row.getDimensionTableId() != null) {
                result.put(row.getDimensionTableId(), row.getPublishId());
            }
        }
        return result;
    }
}
