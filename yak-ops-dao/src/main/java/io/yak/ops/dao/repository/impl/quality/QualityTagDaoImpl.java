package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.mapper.QualityTagMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityTagDao;

import org.apache.commons.collections4.CollectionUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class QualityTagDaoImpl extends BaseDao<QualityTagPO, QualityTagMapper> implements QualityTagDao {

    public QualityTagDaoImpl(@NonNull QualityTagMapper mapper) {
        super(mapper);
    }

    @Override
    public List<QualityTagPO> queryByProjectCode(long projectCode) {
        return mybatisMapper.selectList(new QueryWrapper<QualityTagPO>()
                .eq("project_code", projectCode).orderByAsc("id"));
    }

    @Override
    public QualityTagPO queryByIdAndProjectCode(long id, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityTagPO>()
                .eq("id", id).eq("project_code", projectCode));
    }

    @Override
    public QualityTagPO queryByName(long projectCode, String tagName) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityTagPO>()
                .eq("project_code", projectCode).eq("tag_name", tagName).last("LIMIT 1"));
    }

    @Override
    public List<QualityTagPO> queryByIdsAndProjectCode(Collection<Long> ids, long projectCode) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        return mybatisMapper.selectList(new QueryWrapper<QualityTagPO>()
                .eq("project_code", projectCode).in("id", ids));
    }

    @Override
    public boolean deleteByIdAndProjectCode(long id, long projectCode) {
        return mybatisMapper.delete(new QueryWrapper<QualityTagPO>()
                .eq("id", id).eq("project_code", projectCode)) > 0;
    }
}
