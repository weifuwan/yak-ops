package io.yak.ops.api.service;

import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityTableVO;
import io.yak.ops.dao.entity.User;

public interface DataQualityMetadataService {

    PageInfo<DataQualityTableVO> listPublishedTables(User user, long projectCode,
                                                     int pageNo, int pageSize, String keyword);

    DataQualityTableVO getPublishedTable(User user, long projectCode, String dimensionTableId);
}
