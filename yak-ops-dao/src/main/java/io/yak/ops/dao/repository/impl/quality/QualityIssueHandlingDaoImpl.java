package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityIssueHandlingPO;
import io.yak.ops.dao.mapper.QualityIssueHandlingMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityIssueHandlingDao;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class QualityIssueHandlingDaoImpl extends BaseDao<QualityIssueHandlingPO, QualityIssueHandlingMapper>
        implements
            QualityIssueHandlingDao {

    public QualityIssueHandlingDaoImpl(@NonNull QualityIssueHandlingMapper mapper) {
        super(mapper);
    }

    @Override
    public List<QualityIssueHandlingPO> queryByRuleExecutionId(long projectCode, long ruleExecutionId) {
        return mybatisMapper.selectList(new QueryWrapper<QualityIssueHandlingPO>()
                .eq("project_code", projectCode)
                .eq("rule_execution_id", ruleExecutionId)
                .orderByDesc("handle_time", "id"));
    }

    @Override
    public List<QualityIssueHandlingPO> queryByExecutionId(long projectCode, long executionId) {
        return mybatisMapper.selectList(new QueryWrapper<QualityIssueHandlingPO>()
                .eq("project_code", projectCode)
                .eq("execution_id", executionId)
                .orderByDesc("handle_time", "id"));
    }
}
