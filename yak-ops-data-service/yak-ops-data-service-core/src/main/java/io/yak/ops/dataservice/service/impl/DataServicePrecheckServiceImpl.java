package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dataservice.api.dto.DataServiceSqlPrecheckRequest;
import io.yak.ops.dataservice.execution.DataServiceDynamicSqlRenderer;
import io.yak.ops.dataservice.execution.DataServiceSqlCompiler;
import io.yak.ops.dataservice.service.DataServicePrecheckService;
import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.spi.datasource.ConnectionParam;

import org.apache.commons.lang3.StringUtils;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataServicePrecheckServiceImpl extends BaseServiceImpl implements DataServicePrecheckService {

    private static final Pattern MYSQL_MISSING_TABLE = Pattern.compile(
            "Table '([^']+)' doesn't exist", Pattern.CASE_INSENSITIVE);
    private static final Pattern MYSQL_MISSING_COLUMN = Pattern.compile(
            "Unknown column '([^']+)' in", Pattern.CASE_INSENSITIVE);
    private static final Pattern MYSQL_AMBIGUOUS_COLUMN = Pattern.compile(
            "Column '([^']+)' in .* is ambiguous", Pattern.CASE_INSENSITIVE);
    private static final Pattern PG_MISSING_RELATION = Pattern.compile(
            "relation \"([^\"]+)\" does not exist", Pattern.CASE_INSENSITIVE);
    private static final Pattern PG_MISSING_COLUMN = Pattern.compile(
            "column \"([^\"]+)\" does not exist", Pattern.CASE_INSENSITIVE);
    private static final Pattern PG_AMBIGUOUS_COLUMN = Pattern.compile(
            "column reference \"([^\"]+)\" is ambiguous", Pattern.CASE_INSENSITIVE);
    private static final Pattern H2_MISSING_TABLE = Pattern.compile(
            "Table \"([^\"]+)\"(?: [^ ]+)? not found", Pattern.CASE_INSENSITIVE);
    private static final Pattern H2_MISSING_COLUMN = Pattern.compile(
            "Column \"([^\"]+)\" not found", Pattern.CASE_INSENSITIVE);
    private static final Pattern H2_AMBIGUOUS_COLUMN = Pattern.compile(
            "Ambiguous column name \"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern SQLSERVER_MISSING_TABLE = Pattern.compile(
            "Invalid object name '([^']+)'", Pattern.CASE_INSENSITIVE);
    private static final Pattern SQLSERVER_MISSING_COLUMN = Pattern.compile(
            "Invalid column name '([^']+)'", Pattern.CASE_INSENSITIVE);
    private static final Pattern ORACLE_MISSING_COLUMN = Pattern.compile(
            "ORA-00904: \"([^\"]+)\": invalid identifier", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLICKHOUSE_MISSING_TABLE = Pattern.compile(
            "Unknown table expression identifier '([^']+)'", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLICKHOUSE_MISSING_COLUMN = Pattern.compile(
            "Unknown expression identifier '([^']+)'", Pattern.CASE_INSENSITIVE);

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
            Map<String, Object> result = result(true, dynamic, "SQL 校验通过", parameterNames,
                    previewSql, dataSource.getName());
            checkExistence(dataSource, previewSql, parameterNames, result);
            return result;
        } catch (IllegalArgumentException exception) {
            Map<String, Object> result = result(false, dynamic, exception.getMessage(),
                    new ArrayList<String>(), null, dataSource.getName());
            if (exception.getCause() != null) {
                result.put("technicalDetail", rootMessage(exception.getCause()));
            }
            return result;
        }
    }

    private void checkExistence(DataSource dataSource, String previewSql, List<String> parameterNames,
                                Map<String, Object> result) {
        if (StringUtils.isBlank(previewSql)) {
            markSkipped(result, "预览 SQL 为空");
            return;
        }
        try {
            String executable = stripTrailingSemicolon(previewSql);
            if (executable.isEmpty()) {
                markSkipped(result, "预览 SQL 为空");
                return;
            }
            Map<String, Object> values = new LinkedHashMap<>();
            for (String name : parameterNames) {
                values.put(name, null);
            }
            DataServiceSqlCompiler.CompiledSql compiled = sqlCompiler.compile(executable, values);
            DataSourceProcessor processor = DataSourceUtils.getDatasourceProcessor(dataSource.getType());
            if (processor == null) {
                markSkipped(result, "数据源插件未加载");
                return;
            }
            ConnectionParam connectionParam = processor.createConnectionParams(
                    dataSource.getConnectionParams());
            try (Connection connection = processor.getConnection(connectionParam)) {
                String checkSql = "SELECT * FROM (" + compiled.getSql()
                        + ") __yak_ds_precheck WHERE 1 = 0";
                try (PreparedStatement statement = connection.prepareStatement(checkSql)) {
                    statement.setQueryTimeout(5);
                    List<Object> bindings = compiled.getParameters();
                    for (int i = 0; i < bindings.size(); i++) {
                        statement.setObject(i + 1, bindings.get(i));
                    }
                    try (ResultSet ignored = statement.executeQuery()) {
                        // Executing the zero-row wrapper forces table/column resolution.
                    }
                }
            }
            result.put("existenceChecked", true);
            result.put("existenceMessage", "表/列存在性校验通过");
        } catch (Exception exception) {
            String raw = rootMessage(exception);
            String friendly = translateSqlError(raw);
            if (friendly != null) {
                result.put("valid", false);
                result.put("message", friendly);
                result.put("existenceChecked", true);
                result.put("existenceMessage", friendly);
                result.put("technicalDetail", raw);
            } else {
                log.warn("Data Service precheck table/column validation skipped: {}", raw);
                markSkipped(result, shorten(raw, 200));
            }
        }
    }

    private void markSkipped(Map<String, Object> result, String reason) {
        result.put("existenceChecked", false);
        result.put("existenceMessage", "未执行表/列存在性校验：" + reason);
    }

    private String translateSqlError(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        Matcher matcher = MYSQL_MISSING_TABLE.matcher(raw);
        if (matcher.find()) {
            return "表不存在：" + matcher.group(1);
        }
        matcher = PG_MISSING_RELATION.matcher(raw);
        if (matcher.find()) {
            return "表不存在：" + matcher.group(1);
        }
        matcher = H2_MISSING_TABLE.matcher(raw);
        if (matcher.find()) {
            return "表不存在：" + matcher.group(1);
        }
        matcher = SQLSERVER_MISSING_TABLE.matcher(raw);
        if (matcher.find()) {
            return "表不存在：" + matcher.group(1);
        }
        matcher = CLICKHOUSE_MISSING_TABLE.matcher(raw);
        if (matcher.find()) {
            return "表不存在：" + matcher.group(1);
        }
        if (raw.contains("ORA-00942")) {
            return "表或视图不存在";
        }
        matcher = MYSQL_MISSING_COLUMN.matcher(raw);
        if (matcher.find()) {
            return "列不存在：" + matcher.group(1);
        }
        matcher = PG_MISSING_COLUMN.matcher(raw);
        if (matcher.find()) {
            return "列不存在：" + matcher.group(1);
        }
        matcher = H2_MISSING_COLUMN.matcher(raw);
        if (matcher.find()) {
            return "列不存在：" + matcher.group(1);
        }
        matcher = SQLSERVER_MISSING_COLUMN.matcher(raw);
        if (matcher.find()) {
            return "列不存在：" + matcher.group(1);
        }
        matcher = ORACLE_MISSING_COLUMN.matcher(raw);
        if (matcher.find()) {
            return "列不存在：" + matcher.group(1);
        }
        matcher = CLICKHOUSE_MISSING_COLUMN.matcher(raw);
        if (matcher.find()) {
            return "列不存在：" + matcher.group(1);
        }
        matcher = MYSQL_AMBIGUOUS_COLUMN.matcher(raw);
        if (matcher.find()) {
            return "列名存在歧义：" + matcher.group(1);
        }
        matcher = PG_AMBIGUOUS_COLUMN.matcher(raw);
        if (matcher.find()) {
            return "列名存在歧义：" + matcher.group(1);
        }
        matcher = H2_AMBIGUOUS_COLUMN.matcher(raw);
        if (matcher.find()) {
            return "列名存在歧义：" + matcher.group(1);
        }
        if (raw.toLowerCase().contains("ambiguous column")) {
            matcher = Pattern.compile("ambiguous column(?: name)? '([^']+)'",
                    Pattern.CASE_INSENSITIVE).matcher(raw);
            if (matcher.find()) {
                return "列名存在歧义：" + matcher.group(1);
            }
            return "列名存在歧义";
        }
        if (raw.contains("ORA-00918")) {
            return "列名存在歧义";
        }
        matcher = Pattern.compile("missing FROM-clause entry for table \"([^\"]+)\"",
                Pattern.CASE_INSENSITIVE).matcher(raw);
        if (matcher.find()) {
            return "表未在 FROM 中声明：" + matcher.group(1);
        }
        return null;
    }

    private String stripTrailingSemicolon(String sql) {
        String value = sql == null ? "" : sql.trim();
        while (value.endsWith(";")) {
            value = value.substring(0, value.length() - 1).trim();
        }
        return value;
    }

    private String shorten(String raw, int maxLength) {
        if (raw == null) {
            return "";
        }
        String normalized = raw.replaceAll("\\s+", " ").trim();
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength) + "...";
    }

    private String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        String message = throwable == null ? "" : StringUtils.defaultString(throwable.getMessage());
        while (current != null) {
            if (StringUtils.isNotBlank(current.getMessage())) {
                message = current.getMessage();
            }
            current = current.getCause();
        }
        return message;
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
