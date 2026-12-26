package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityRuleTagPO;
import io.yak.ops.dao.mapper.QualityRuleTagMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityRuleTagDao;

import org.apache.commons.collections4.CollectionUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class QualityRuleTagDaoImpl extends BaseDao<QualityRuleTagPO, QualityRuleTagMapper>
        implements
            QualityRuleTagDao {

    public QualityRuleTagDaoImpl(@NonNull QualityRuleTagMapper mapper) {
        super(mapper);
    }

    @Override
    public List<QualityRuleTagPO> queryByRuleIds(long projectCode, Collection<Long> ruleIds) {
        if (CollectionUtils.isEmpty(ruleIds)) {
            return Collections.emptyList();
        }
        return mybatisMapper.selectList(new QueryWrapper<QualityRuleTagPO>()
                .eq("project_code", projectCode).in("rule_id", ruleIds).orderByAsc("id"));
    }

    @Override
    public int deleteByRuleId(long projectCode, long ruleId) {
        return mybatisMapper.delete(new QueryWrapper<QualityRuleTagPO>()
                .eq("project_code", projectCode).eq("rule_id", ruleId));
    }

    @Override
    public int deleteByTagId(long projectCode, long tagId) {
        return mybatisMapper.delete(new QueryWrapper<QualityRuleTagPO>()
                .eq("project_code", projectCode).eq("tag_id", tagId));
    }

    @Override
    public int deleteByRuleIdsAndTagIds(long projectCode, Collection<Long> ruleIds, Collection<Long> tagIds) {
        if (CollectionUtils.isEmpty(ruleIds) || CollectionUtils.isEmpty(tagIds)) {
            return 0;
        }
        return mybatisMapper.delete(new QueryWrapper<QualityRuleTagPO>()
                .eq("project_code", projectCode).in("rule_id", ruleIds).in("tag_id", tagIds));
    }
}
