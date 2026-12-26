package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.model.PublishedQualityTableRow;

import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

/** Read-only access to published dimension modeling metadata. */
public interface QualityMetadataDao {

    List<DataSource> queryPublishedDataSources(long projectCode);

    IPage<PublishedQualityTableRow> queryPublishedTables(Page<PublishedQualityTableRow> page, long projectCode,
                                                         String keywordLike, Integer datasourceId,
                                                         String owner, Boolean unconfiguredOnly,
                                                         Boolean unenabledRuleOnly, Boolean monitorMissingOnly);

    PublishedQualityTableRow queryPublishedTable(long projectCode, String dimensionTableId);

    List<PublishedQualityTableRow> queryPublishedTablesByIds(long projectCode, List<String> dimensionTableIds);

    List<DimensionTableFieldPO> queryFields(long projectCode, String dimensionTableId);
}
