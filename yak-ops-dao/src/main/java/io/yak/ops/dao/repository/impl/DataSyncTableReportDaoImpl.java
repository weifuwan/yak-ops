package io.yak.ops.dao.repository.impl;

import io.yak.ops.dao.entity.DataSyncTableReport;
import io.yak.ops.dao.mapper.DataSyncTableReportMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.DataSyncTableReportDao;

import java.util.Date;
import java.util.List;

import org.apache.ibatis.logging.Log;
import org.apache.ibatis.logging.LogFactory;

import com.baomidou.mybatisplus.extension.toolkit.SqlHelper;
import org.springframework.stereotype.Repository;

import lombok.NonNull;

@Repository
public class DataSyncTableReportDaoImpl
        extends BaseDao<DataSyncTableReport, DataSyncTableReportMapper>
        implements DataSyncTableReportDao {

    private static final Log LOG = LogFactory.getLog(DataSyncTableReportDaoImpl.class);

    public DataSyncTableReportDaoImpl(@NonNull DataSyncTableReportMapper mapper) {
        super(mapper);
    }

    @Override
    public List<DataSyncTableReport> queryByExecutionId(String executionId) {
        return mybatisMapper.queryByExecutionId(executionId);
    }

    @Override
    public int clearSnapshotFields(
            Long id, long sequence, long collectedAt, Date updateTime, boolean finalReport) {
        return mybatisMapper.clearSnapshotFields(id, sequence, collectedAt, updateTime, finalReport);
    }

    @Override
    public void writeBatch(List<DataSyncTableReport> changes) {
        SqlHelper.executeBatch(DataSyncTableReport.class, LOG, changes, 500, (session, row) -> {
            DataSyncTableReportMapper mapper = session.getMapper(DataSyncTableReportMapper.class);
            if (row.getId() == null) {
                mapper.insert(row);
            } else {
                mapper.updateById(row);
            }
        });
    }
}
