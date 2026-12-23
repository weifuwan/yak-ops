package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityMonitorCompareDatasetPO;
import io.yak.ops.dao.mapper.QualityMonitorCompareDatasetMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityMonitorCompareDatasetDao;

import org.apache.commons.collections4.CollectionUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class QualityMonitorCompareDatasetDaoImpl
        extends BaseDao<QualityMonitorCompareDatasetPO, QualityMonitorCompareDatasetMapper>
        implements
            QualityMonitorCompareDatasetDao {

    public QualityMonitorCompareDatasetDaoImpl(@NonNull QualityMonitorCompareDatasetMapper mapper) {
        super(mapper);
    }

    @Override
    public List<QualityMonitorCompareDatasetPO> queryByMonitorId(long projectCode, long monitorId) {
        return mybatisMapper.selectList(new QueryWrapper<QualityMonitorCompareDatasetPO>()
                .eq("project_code", projectCode).eq("monitor_id", monitorId).orderByAsc("id"));
    }

    @Override
    public List<QualityMonitorCompareDatasetPO> queryByMonitorIds(long projectCode,
                                                                  Collection<Long> monitorIds) {
        if (CollectionUtils.isEmpty(monitorIds)) {
            return Collections.emptyList();
        }
        return mybatisMapper.selectList(new QueryWrapper<QualityMonitorCompareDatasetPO>()
                .eq("project_code", projectCode).in("monitor_id", monitorIds).orderByAsc("id"));
    }

    @Override
    public int deleteByMonitorId(long projectCode, long monitorId) {
        return mybatisMapper.delete(new QueryWrapper<QualityMonitorCompareDatasetPO>()
                .eq("project_code", projectCode).eq("monitor_id", monitorId));
    }
}