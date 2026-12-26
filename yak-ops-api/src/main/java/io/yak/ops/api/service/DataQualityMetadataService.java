package io.yak.ops.api.service;

import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityTableVO;
import io.yak.ops.api.vo.DataSourceSimpleInfoVO;
import io.yak.ops.dao.entity.User;

import java.util.List;

public interface DataQualityMetadataService {

    List<DataSourceSimpleInfoVO> listPublishedDataSources(User user, long projectCode);

    PageInfo<DataQualityTableVO> listPublishedTables(User user, long projectCode, int pageNo, int pageSize,
                                                     String keyword, Integer datasourceId, String owner,
                                                     Boolean unconfiguredOnly, Boolean unenabledRuleOnly,
                                                     Boolean monitorMissingOnly);

    DataQualityTableVO getPublishedTable(User user, long projectCode, String dimensionTableId);
}
