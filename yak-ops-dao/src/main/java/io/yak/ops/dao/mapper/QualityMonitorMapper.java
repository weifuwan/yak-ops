package io.yak.ops.dao.mapper;

import io.yak.ops.dao.entity.QualityMonitorPO;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

public interface QualityMonitorMapper extends BaseMapper<QualityMonitorPO> {

    @Select("SELECT * FROM t_yak_ops_quality_monitor "
            + "WHERE id = #{id} AND project_code = #{projectCode} FOR UPDATE")
    QualityMonitorPO queryByIdAndProjectCodeForUpdate(
                                                      @Param("id") long id, @Param("projectCode") long projectCode);
}
