package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.mapper.QualityMetadataMapper;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;

import java.util.Collections;
import java.util.List;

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
    public List<DataSource> queryPublishedDataSources(long projectCode) {
        return mybatisMapper.queryPublishedDataSources(projectCode);
    }

    @Override
    public IPage<PublishedQualityTableRow> queryPublishedTables(Page<PublishedQualityTableRow> page,
                                                                long projectCode, String keywordLike,
                                                                Integer datasourceId, String owner,
                                                                Boolean unconfiguredOnly,
                                                                Boolean unenabledRuleOnly,
                                                                Boolean monitorMissingOnly) {
        return mybatisMapper.queryPublishedTables(page, projectCode, keywordLike, datasourceId, owner,
                unconfiguredOnly, unenabledRuleOnly, monitorMissingOnly);
    }

    @Override
    public PublishedQualityTableRow queryPublishedTable(long projectCode, String dimensionTableId) {
        return mybatisMapper.queryPublishedTable(projectCode, dimensionTableId);
    }

    @Override
    public List<PublishedQualityTableRow> queryPublishedTablesByIds(long projectCode,
                                                                    List<String> dimensionTableIds) {
        if (dimensionTableIds == null || dimensionTableIds.isEmpty()) {
            return Collections.emptyList();
        }
        return mybatisMapper.queryPublishedTablesByIds(projectCode, dimensionTableIds);
    }

    @Override
    public List<DimensionTableFieldPO> queryFields(long projectCode, String dimensionTableId) {
        return mybatisMapper.queryFields(projectCode, dimensionTableId);
    }
}
