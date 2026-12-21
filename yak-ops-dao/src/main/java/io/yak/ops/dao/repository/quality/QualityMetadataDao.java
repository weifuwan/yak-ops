package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.model.PublishedQualityTableRow;

import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.metadata.IPage;

/** Read-only access to published dimension modeling metadata. */
public interface QualityMetadataDao {

    IPage<PublishedQualityTableRow> queryPublishedTables(
                                                         com.baomidou.mybatisplus.extension.plugins.pagination.Page<PublishedQualityTableRow> page,
                                                         long projectCode, String keywordLike);

    PublishedQualityTableRow queryPublishedTable(long projectCode, String dimensionTableId);

    List<DimensionTableFieldPO> queryFields(long projectCode, String dimensionTableId);

    Map<String, String> queryLatestPublishIds(long projectCode, List<String> dimensionTableIds);
}
