package io.yak.ops.dao.mapper;

import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.DimensionTablePO;
import io.yak.ops.dao.model.PublishedQualityTableRow;

import org.apache.ibatis.annotations.Param;

import java.util.List;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;

/**
 * Project-scoped reads over dimension modeling metadata.
 *
 * <p>Every XML statement includes the mandatory project_code predicate explicitly. The modeling
 * tenant interceptor is bypassed only for these read-only joined statements so that their aliases
 * and correlated latest-publish subqueries remain portable across MySQL, PostgreSQL and H2;
 * isolation is still enforced by project_code and asserted by DAO tests.
 */
public interface QualityMetadataMapper extends BaseMapper<DimensionTablePO> {

    @InterceptorIgnore(tenantLine = "1")
    List<DataSource> queryPublishedDataSources(@Param("projectCode") long projectCode);

    @InterceptorIgnore(tenantLine = "1")
    IPage<PublishedQualityTableRow> queryPublishedTables(
                                                         IPage<PublishedQualityTableRow> page,
                                                         @Param("projectCode") long projectCode,
                                                         @Param("keywordLike") String keywordLike,
                                                         @Param("datasourceId") Integer datasourceId,
                                                         @Param("owner") String owner,
                                                         @Param("unconfiguredOnly") Boolean unconfiguredOnly,
                                                         @Param("unenabledRuleOnly") Boolean unenabledRuleOnly,
                                                         @Param("monitorMissingOnly") Boolean monitorMissingOnly);

    @InterceptorIgnore(tenantLine = "1")
    PublishedQualityTableRow queryPublishedTable(
                                                 @Param("projectCode") long projectCode,
                                                 @Param("dimensionTableId") String dimensionTableId);

    @InterceptorIgnore(tenantLine = "1")
    List<PublishedQualityTableRow> queryPublishedTablesByIds(
                                                             @Param("projectCode") long projectCode,
                                                             @Param("dimensionTableIds") List<String> dimensionTableIds);

    @InterceptorIgnore(tenantLine = "1")
    List<DimensionTableFieldPO> queryFields(
                                            @Param("projectCode") long projectCode,
                                            @Param("dimensionTableId") String dimensionTableId);
}
