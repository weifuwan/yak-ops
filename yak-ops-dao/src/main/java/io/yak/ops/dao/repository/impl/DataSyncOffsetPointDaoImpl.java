package io.yak.ops.dao.repository.impl;

import io.yak.ops.dao.entity.DataSyncOffsetPoint;
import io.yak.ops.dao.mapper.DataSyncOffsetPointMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.DataSyncOffsetPointDao;

import java.util.List;

import org.springframework.stereotype.Repository;

import lombok.NonNull;

@Repository
public class DataSyncOffsetPointDaoImpl
        extends BaseDao<DataSyncOffsetPoint, DataSyncOffsetPointMapper>
        implements DataSyncOffsetPointDao {

    public DataSyncOffsetPointDaoImpl(@NonNull DataSyncOffsetPointMapper mapper) {
        super(mapper);
    }

    @Override
    public List<DataSyncOffsetPoint> queryLatestByExecutionId(String executionId, int limit) {
        return mybatisMapper.queryLatestByExecutionId(executionId, limit);
    }
}
