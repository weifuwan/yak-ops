package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.mapper.QualityRuleExecutionMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class QualityRuleExecutionDaoImpl extends BaseDao<QualityRuleExecutionPO, QualityRuleExecutionMapper>
        implements
            QualityRuleExecutionDao {

    public QualityRuleExecutionDaoImpl(@NonNull QualityRuleExecutionMapper mapper) {
        super(mapper);
    }

    @Override
    public List<QualityRuleExecutionPO> queryByExecutionId(long executionId) {
        return mybatisMapper.selectList(new QueryWrapper<QualityRuleExecutionPO>()
                .eq("execution_id", executionId)
                .orderByAsc("id"));
    }

    @Override
    public int deleteByExecutionId(long executionId) {
        return mybatisMapper.delete(new QueryWrapper<QualityRuleExecutionPO>()
                .eq("execution_id", executionId));
    }
}
