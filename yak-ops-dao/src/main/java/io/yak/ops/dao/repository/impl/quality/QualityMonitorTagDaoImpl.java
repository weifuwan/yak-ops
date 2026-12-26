package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityMonitorTagPO;
import io.yak.ops.dao.mapper.QualityMonitorTagMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityMonitorTagDao;

import org.apache.commons.collections4.CollectionUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class QualityMonitorTagDaoImpl extends BaseDao<QualityMonitorTagPO, QualityMonitorTagMapper>
        implements
            QualityMonitorTagDao {

    public QualityMonitorTagDaoImpl(@NonNull QualityMonitorTagMapper mapper) {
        super(mapper);
    }

    @Override
    public List<QualityMonitorTagPO> queryByMonitorIds(long projectCode, Collection<Long> monitorIds) {
        if (CollectionUtils.isEmpty(monitorIds)) {
            return Collections.emptyList();
        }
        return mybatisMapper.selectList(new QueryWrapper<QualityMonitorTagPO>()
                .eq("project_code", projectCode).in("monitor_id", monitorIds).orderByAsc("id"));
    }

    @Override
    public int deleteByMonitorId(long projectCode, long monitorId) {
        return mybatisMapper.delete(new QueryWrapper<QualityMonitorTagPO>()
                .eq("project_code", projectCode).eq("monitor_id", monitorId));
    }

    @Override
    public int deleteByTagId(long projectCode, long tagId) {
        return mybatisMapper.delete(new QueryWrapper<QualityMonitorTagPO>()
                .eq("project_code", projectCode).eq("tag_id", tagId));
    }

    @Override
    public int deleteByMonitorIdsAndTagIds(long projectCode, Collection<Long> monitorIds,
                                           Collection<Long> tagIds) {
        if (CollectionUtils.isEmpty(monitorIds) || CollectionUtils.isEmpty(tagIds)) {
            return 0;
        }
        return mybatisMapper.delete(new QueryWrapper<QualityMonitorTagPO>()
                .eq("project_code", projectCode).in("monitor_id", monitorIds).in("tag_id", tagIds));
    }
}
