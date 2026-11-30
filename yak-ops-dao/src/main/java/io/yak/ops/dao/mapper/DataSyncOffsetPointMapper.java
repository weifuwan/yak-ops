package io.yak.ops.dao.mapper;

import io.yak.ops.dao.entity.DataSyncOffsetPoint;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

public interface DataSyncOffsetPointMapper extends BaseMapper<DataSyncOffsetPoint> {

    @Select("SELECT * FROM t_yak_ops_data_sync_offset_point "
            + "WHERE execution_id = #{executionId} "
            + "ORDER BY collected_at DESC, sequence DESC, id DESC LIMIT #{limit}")
    List<DataSyncOffsetPoint> queryLatestByExecutionId(
            @Param("executionId") String executionId, @Param("limit") int limit);
}
