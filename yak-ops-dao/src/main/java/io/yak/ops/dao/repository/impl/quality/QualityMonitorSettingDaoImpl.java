package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityMonitorSettingPO;
import io.yak.ops.dao.mapper.QualityMonitorSettingMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityMonitorSettingDao;

import org.springframework.stereotype.Repository;

import lombok.NonNull;

@Repository
public class QualityMonitorSettingDaoImpl extends BaseDao<QualityMonitorSettingPO, QualityMonitorSettingMapper>
        implements
            QualityMonitorSettingDao {

    public QualityMonitorSettingDaoImpl(@NonNull QualityMonitorSettingMapper mapper) {
        super(mapper);
    }

    @Override
    public QualityMonitorSettingPO queryByMonitorId(long monitorId) {
        return mybatisMapper.selectById(monitorId);
    }

    @Override
    public boolean deleteByMonitorId(long monitorId) {
        return mybatisMapper.deleteById(monitorId) > 0;
    }
}
