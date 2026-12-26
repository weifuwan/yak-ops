package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.mapper.QualityMonitorMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.NonNull;

@Repository
public class QualityMonitorDaoImpl extends BaseDao<QualityMonitorPO, QualityMonitorMapper>
        implements
            QualityMonitorDao {

    public QualityMonitorDaoImpl(@NonNull QualityMonitorMapper mapper) {
        super(mapper);
    }

    @Override
    public IPage<QualityMonitorPO> queryMonitorPage(Page<QualityMonitorPO> page, long projectCode,
                                                    String keywordLike, String tableKeywordLike,
                                                    Integer datasourceId, String ownerName,
                                                    String dimensionTableId, Long tagId) {
        return mybatisMapper.queryMonitorPage(page, projectCode, keywordLike, tableKeywordLike,
                datasourceId, ownerName, dimensionTableId, tagId);
    }

    @Override
    public QualityMonitorPO queryByIdAndProjectCode(long id, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityMonitorPO>()
                .eq("id", id).eq("project_code", projectCode));
    }

    @Override
    public List<QualityMonitorPO> queryByIdsAndProjectCode(Collection<Long> ids, long projectCode) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        return mybatisMapper.selectList(new QueryWrapper<QualityMonitorPO>()
                .eq("project_code", projectCode).in("id", ids));
    }

    @Override
    public QualityMonitorPO queryByIdAndProjectCodeForUpdate(long id, long projectCode) {
        return mybatisMapper.queryByIdAndProjectCodeForUpdate(id, projectCode);
    }

    @Override
    public QualityMonitorPO queryByName(long projectCode, String monitorName, Long excludeId) {
        QueryWrapper<QualityMonitorPO> wrapper = new QueryWrapper<>();
        wrapper.eq("project_code", projectCode).eq("monitor_name", monitorName);
        if (excludeId != null) {
            wrapper.ne("id", excludeId);
        }
        return mybatisMapper.selectOne(wrapper.last("LIMIT 1"));
    }

    @Override
    public QualityMonitorPO queryByTaskCode(long projectCode, long taskCode) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityMonitorPO>()
                .eq("project_code", projectCode).eq("task_code", taskCode));
    }

    @Override
    public QualityMonitorPO queryByWorkflowDefinitionCode(long projectCode, long workflowDefinitionCode) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityMonitorPO>()
                .eq("project_code", projectCode)
                .eq("workflow_definition_code", workflowDefinitionCode)
                .last("LIMIT 1"));
    }

    @Override
    public List<QualityMonitorPO> queryByProjectCode(long projectCode) {
        return mybatisMapper.selectList(new QueryWrapper<QualityMonitorPO>()
                .eq("project_code", projectCode));
    }

    @Override
    public long countByProjectCode(long projectCode) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityMonitorPO>()
                .eq("project_code", projectCode));
    }

    @Override
    public long countByProjectCodeAndLastResult(long projectCode, DataQualityCheckResult lastResult) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityMonitorPO>()
                .eq("project_code", projectCode)
                .eq("last_check_result", lastResult == null ? null : lastResult.getCode()));
    }

    @Override
    public boolean updateLastResult(long id, long projectCode, String executionNo,
                                    DataQualityCheckResult lastResult, Date runTime, Date updateTime) {
        UpdateWrapper<QualityMonitorPO> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", id).eq("project_code", projectCode)
                .and(query -> query.isNull("last_run_time").or().le("last_run_time", runTime))
                .set("last_check_result", lastResult == null ? DataQualityCheckResult.NOT_RUN.getCode()
                        : lastResult.getCode())
                .set("last_execution_no", StringUtils.trimToNull(executionNo))
                .set("last_run_time", runTime)
                .set("update_time", updateTime);
        return mybatisMapper.update(null, wrapper) > 0;
    }
}
