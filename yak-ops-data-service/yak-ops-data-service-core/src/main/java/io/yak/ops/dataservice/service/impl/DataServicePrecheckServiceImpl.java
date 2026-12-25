package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dataservice.api.dto.DataServiceSqlPrecheckRequest;
import io.yak.ops.dataservice.execution.DataServiceDynamicSqlRenderer;
import io.yak.ops.dataservice.execution.DataServiceSqlCompiler;
import io.yak.ops.dataservice.service.DataServicePrecheckService;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataServicePrecheckServiceImpl extends BaseServiceImpl implements DataServicePrecheckService {

    private final DataSourceDao dataSourceDao;
    private final DataServiceSqlCompiler sqlCompiler;

    @Override
    public Map<String, Object> precheck(long projectCode, DataServiceSqlPrecheckRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("SQL 预检配置不能为空");
        }
        Long dataSourceId = request.getDataSourceId();
        if (dataSourceId == null || dataSourceId <= 0L || dataSourceId > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("请选择有效的数据源");
        }
        DataSource dataSource = dataSourceDao.queryByIdAndProjectCode(dataSourceId.intValue(), projectCode);
        if (dataSource == null) {
            throw new IllegalArgumentException("数据源不存在或不属于当前项目");
        }
        String sql = request.getSql();
        if (StringUtils.isBlank(sql)) {
            return result(false, false, "SQL 不能为空", new ArrayList<String>(), null, dataSource.getName());
        }
        boolean dynamic = DataServiceDynamicSqlRenderer.isDynamic(sql);
        try {
            sqlCompiler.validateSelectOnly(sql);
            List<String> parameterNames = sqlCompiler.parameterNames(sql);
            String previewSql = dynamic
                    ? DataServiceDynamicSqlRenderer.render(sql, new LinkedHashMap<String, Object>()).trim()
                    : sql.trim();
            return result(true, dynamic, "SQL 校验通过", parameterNames, previewSql, dataSource.getName());
        } catch (IllegalArgumentException exception) {
            return result(false, dynamic, exception.getMessage(), new ArrayList<String>(), null,
                    dataSource.getName());
        }
    }

    private Map<String, Object> result(boolean valid, boolean dynamic, String message,
                                       List<String> parameterNames, String previewSql,
                                       String dataSourceName) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("valid", valid);
        result.put("dynamic", dynamic);
        result.put("message", message);
        result.put("parameterNames", parameterNames);
        result.put("previewSql", previewSql);
        result.put("dataSourceName", dataSourceName);
        return result;
    }
}
