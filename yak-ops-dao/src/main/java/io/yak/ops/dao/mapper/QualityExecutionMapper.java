package io.yak.ops.dao.mapper;

import io.yak.ops.dao.entity.QualityExecutionPO;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

public interface QualityExecutionMapper extends BaseMapper<QualityExecutionPO> {

    @Select("SELECT * FROM t_yak_ops_quality_execution "
            + "WHERE execution_no = #{executionNo} AND project_code = #{projectCode} LIMIT 1")
    QualityExecutionPO queryByExecutionNoAndProjectCode(@Param("executionNo") String executionNo,
                                                        @Param("projectCode") long projectCode);

    @Select("SELECT * FROM t_yak_ops_quality_execution "
            + "WHERE task_instance_id = #{taskInstanceId} AND project_code = #{projectCode} "
            + "ORDER BY id DESC LIMIT 1")
    QualityExecutionPO queryByTaskInstanceIdAndProjectCode(@Param("taskInstanceId") int taskInstanceId,
                                                           @Param("projectCode") long projectCode);

    @Select("SELECT * FROM t_yak_ops_quality_execution "
            + "WHERE id = #{id} AND project_code = #{projectCode} FOR UPDATE")
    QualityExecutionPO queryByIdAndProjectCodeForUpdate(@Param("id") long id,
                                                        @Param("projectCode") long projectCode);

    @Select("SELECT * FROM t_yak_ops_quality_execution "
            + "WHERE workflow_instance_id = #{workflowInstanceId} AND project_code = #{projectCode} "
            + "AND task_instance_id IS NULL "
            + "AND execution_status IN ('WAITING', 'RUNNING') ORDER BY id DESC LIMIT 1")
    QualityExecutionPO queryActiveByWorkflowInstanceIdAndProjectCode(
                                                                     @Param("workflowInstanceId") int workflowInstanceId,
                                                                     @Param("projectCode") long projectCode);

    @Select("SELECT * FROM t_yak_ops_quality_execution "
            + "WHERE monitor_id = #{monitorId} AND project_code = #{projectCode} "
            + "AND execution_status IN ('WAITING', 'RUNNING') ORDER BY id DESC LIMIT 1")
    QualityExecutionPO queryActiveByMonitorIdAndProjectCode(@Param("monitorId") long monitorId,
                                                            @Param("projectCode") long projectCode);

    @Select("SELECT * FROM t_yak_ops_quality_execution "
            + "WHERE monitor_id = #{monitorId} AND source_task_instance_id = #{sourceTaskInstanceId} "
            + "AND project_code = #{projectCode} ORDER BY id DESC LIMIT 1")
    QualityExecutionPO queryBySourceTaskInstanceId(@Param("monitorId") long monitorId,
                                                   @Param("sourceTaskInstanceId") int sourceTaskInstanceId,
                                                   @Param("projectCode") long projectCode);

    @Select("SELECT task_params_snapshot FROM t_yak_ops_quality_execution "
            + "WHERE execution_no = #{executionNo} AND project_code = #{projectCode} LIMIT 1")
    String queryTaskParamsSnapshotByExecutionNo(@Param("executionNo") String executionNo,
                                                @Param("projectCode") long projectCode);

    @Update("UPDATE t_yak_ops_quality_execution "
            + "SET execution_status = 'FAILED', check_result = 'CHECK_FAILED', finished_at = #{finishedAt}, "
            + "duration_ms = #{durationMs}, error_message = #{errorMessage}, update_time = #{updateTime} "
            + "WHERE id = #{id} AND project_code = #{projectCode} "
            + "AND task_instance_id IS NULL AND execution_status IN ('WAITING', 'RUNNING')")
    int markFailedIfUnlinked(@Param("id") long id,
                             @Param("projectCode") long projectCode,
                             @Param("finishedAt") Date finishedAt,
                             @Param("durationMs") long durationMs,
                             @Param("errorMessage") String errorMessage,
                             @Param("updateTime") Date updateTime);

    @Update("UPDATE t_yak_ops_quality_execution "
            + "SET workflow_instance_id = #{workflowInstanceId}, update_time = #{updateTime} "
            + "WHERE id = #{id} AND project_code = #{projectCode}")
    int updateWorkflowInstanceId(@Param("id") long id,
                                 @Param("projectCode") long projectCode,
                                 @Param("workflowInstanceId") int workflowInstanceId,
                                 @Param("updateTime") Date updateTime);
}
