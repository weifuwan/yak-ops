package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.plugin.datasource.api.plugin.DataSourceClientProvider;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.resource.AbstractResourceParameters;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.api.parameters.resource.ResourceParametersHelper;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.enums.DbType;

import java.sql.Connection;
import java.util.Locale;

/** Resolves the datasource injected by Master through the standard datasource plugin API. */
public class DatasourceQualityConnectionProvider implements DataQualityConnectionProvider {

    @Override
    public Connection open(DataQualityParameters parameters, TaskExecutionContext context) throws Exception {
        ResourceParametersHelper helper = context.getResourceParametersHelper();
        if (helper == null) {
            throw new IllegalStateException("数据质量任务缺少数据源资源配置");
        }
        AbstractResourceParameters raw = helper.getResourceParameters(
                ResourceType.DATASOURCE, parameters.getDatasource());
        if (!(raw instanceof DataSourceParameters)) {
            throw new IllegalStateException("数据质量任务数据源资源不可用");
        }
        DataSourceParameters dataSource = (DataSourceParameters) raw;
        DbType dbType = DbType.valueOf(parameters.getType().trim().toUpperCase(Locale.ROOT));
        BaseConnectionParam connectionParam = (BaseConnectionParam) DataSourceUtils.buildConnectionParams(
                dbType, dataSource.getConnectionParams());
        return DataSourceClientProvider.getAdHocConnection(dbType, connectionParam);
    }
}
