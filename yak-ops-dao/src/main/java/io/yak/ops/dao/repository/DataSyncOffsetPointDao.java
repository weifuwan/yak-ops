package io.yak.ops.dao.repository;

import io.yak.ops.dao.entity.DataSyncOffsetPoint;

import java.util.List;

public interface DataSyncOffsetPointDao extends IDao<DataSyncOffsetPoint> {

    List<DataSyncOffsetPoint> queryLatestByExecutionId(String executionId, int limit);
}
