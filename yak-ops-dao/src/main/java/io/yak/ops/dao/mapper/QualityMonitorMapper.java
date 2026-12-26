package io.yak.ops.dao.mapper;

import io.yak.ops.dao.entity.QualityMonitorPO;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;

public interface QualityMonitorMapper extends BaseMapper<QualityMonitorPO> {

    @InterceptorIgnore(tenantLine = "1")
    IPage<QualityMonitorPO> queryMonitorPage(IPage<QualityMonitorPO> page,
                                             @Param("projectCode") long projectCode,
                                             @Param("keywordLike") String keywordLike,
                                             @Param("tableKeywordLike") String tableKeywordLike,
                                             @Param("datasourceId") Integer datasourceId,
                                             @Param("ownerName") String ownerName,
                                             @Param("dimensionTableId") String dimensionTableId,
                                             @Param("tagId") Long tagId);

    @Select("SELECT * FROM t_yak_ops_quality_monitor "
            + "WHERE id = #{id} AND project_code = #{projectCode} FOR UPDATE")
    QualityMonitorPO queryByIdAndProjectCodeForUpdate(@Param("id") long id,
                                                      @Param("projectCode") long projectCode);
}
