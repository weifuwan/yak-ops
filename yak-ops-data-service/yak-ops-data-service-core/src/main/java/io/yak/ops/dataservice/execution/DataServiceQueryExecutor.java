package io.yak.ops.dataservice.execution;

import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.spi.datasource.ConnectionParam;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Executes already-compiled read-only SQL through the installed datasource plugin registry. */
@Component
@RequiredArgsConstructor
public class DataServiceQueryExecutor {

    private final DataSourceDao dataSourceDao;

    public DataServiceQueryResponse execute(DataServiceApiPO definition,
                                            DataServiceSqlCompiler.CompiledSql compiled,
                                            DataServicePagination pagination) {
        DataSource dataSource = requireDataSource(definition);
        DataSourceProcessor processor = DataSourceUtils.getDatasourceProcessor(dataSource.getType());
        if (processor == null) {
            throw new IllegalStateException("数据源插件未加载：" + dataSource.getType());
        }
        int maxRows = definition.getMaxRows() == null ? 1000 : definition.getMaxRows();
        int fetchRows = maxRows;
        if (pagination != null && !pagination.isReturnTotalNum()) {
            long required = pagination.getOffset() + pagination.getPageSize();
            fetchRows = (int) Math.min(maxRows, Math.max(1L, required));
        }
        long started = System.nanoTime();
        ConnectionParam connectionParam = processor.createConnectionParams(dataSource.getConnectionParams());
        List<String> columns = new ArrayList<>();
        Map<String, String> columnTypes = new LinkedHashMap<>();
        List<Map<String, Object>> allRows = new ArrayList<>();
        boolean truncated = false;
        try (
                Connection connection = processor.getConnection(connectionParam);
                PreparedStatement statement = connection.prepareStatement(compiled.getSql())) {
            if (definition.getTimeoutSeconds() != null && definition.getTimeoutSeconds() > 0) {
                statement.setQueryTimeout(definition.getTimeoutSeconds());
            }
            List<Object> params = compiled.getParameters();
            for (int i = 0; i < params.size(); i++) {
                statement.setObject(i + 1, params.get(i));
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                ResultSetMetaData metaData = resultSet.getMetaData();
                int columnCount = metaData.getColumnCount();
                for (int i = 1; i <= columnCount; i++) {
                    String label = metaData.getColumnLabel(i);
                    columns.add(label);
                    columnTypes.put(label, schemaType(metaData.getColumnType(i)));
                }
                while (resultSet.next()) {
                    if (allRows.size() >= fetchRows) {
                        truncated = true;
                        break;
                    }
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= columnCount; i++) {
                        row.put(columns.get(i - 1), normalizeValue(resultSet.getObject(i)));
                    }
                    allRows.add(row);
                }
            }
        } catch (Exception exception) {
            throw new IllegalStateException("数据服务查询执行失败：" + exception.getMessage(), exception);
        }
        long duration = Math.max(0L, (System.nanoTime() - started) / 1_000_000L);
        return buildResponse(columns, columnTypes, allRows, truncated, pagination, duration);
    }

    private Object normalizeValue(Object value) {
        if (value instanceof Timestamp) {
            return new Date(((Timestamp) value).getTime());
        }
        if (value instanceof java.sql.Date) {
            return new Date(((java.sql.Date) value).getTime());
        }
        if (value instanceof java.sql.Time) {
            return new Date(((java.sql.Time) value).getTime());
        }
        if (value instanceof LocalDateTime) {
            return Date.from(((LocalDateTime) value).atZone(ZoneId.systemDefault()).toInstant());
        }
        if (value instanceof LocalDate) {
            return Date.from(((LocalDate) value).atStartOfDay(ZoneId.systemDefault()).toInstant());
        }
        if (value instanceof LocalTime) {
            return Date.from(((LocalTime) value).atDate(LocalDate.of(1970, 1, 1))
                    .atZone(ZoneId.systemDefault()).toInstant());
        }
        if (value instanceof OffsetDateTime) {
            return Date.from(((OffsetDateTime) value).toInstant());
        }
        if (value instanceof ZonedDateTime) {
            return Date.from(((ZonedDateTime) value).toInstant());
        }
        return value;
    }

    private String schemaType(int sqlType) {
        switch (sqlType) {
            case Types.INTEGER:
            case Types.BIGINT:
            case Types.SMALLINT:
            case Types.TINYINT:
                return "INTEGER";
            case Types.DECIMAL:
            case Types.NUMERIC:
            case Types.FLOAT:
            case Types.DOUBLE:
            case Types.REAL:
                return "NUMBER";
            case Types.BOOLEAN:
            case Types.BIT:
                return "BOOLEAN";
            case Types.DATE:
                return "DATE";
            case Types.TIMESTAMP:
            case Types.TIMESTAMP_WITH_TIMEZONE:
            case Types.TIME:
            case Types.TIME_WITH_TIMEZONE:
                return "DATETIME";
            default:
                return "STRING";
        }
    }

    private DataSource requireDataSource(DataServiceApiPO definition) {
        if (definition.getDataSourceId() == null || definition.getDataSourceId() <= 0L
                || definition.getDataSourceId() > Integer.MAX_VALUE) {
            throw new IllegalStateException("数据服务数据源配置无效");
        }
        DataSource dataSource = dataSourceDao.queryByIdAndProjectCode(
                definition.getDataSourceId().intValue(), definition.getProjectCode());
        if (dataSource == null) {
            throw new IllegalStateException("数据源不存在或不属于当前项目");
        }
        if (dataSource.getType() == null) {
            throw new IllegalStateException("数据源类型不能为空");
        }
        return dataSource;
    }

    private DataServiceQueryResponse buildResponse(List<String> columns, Map<String, String> columnTypes,
                                                   List<Map<String, Object>> allRows, boolean truncated,
                                                   DataServicePagination pagination, long duration) {
        DataServiceQueryResponse response = new DataServiceQueryResponse();
        response.setColumns(columns);
        response.setColumnTypes(columnTypes);
        response.setTruncated(truncated);
        response.setDurationMs(duration);
        if (pagination == null) {
            response.setRows(allRows);
            response.setRowCount(allRows.size());
            return response;
        }
        int from = (int) Math.min(pagination.getOffset(), allRows.size());
        int to = Math.min(allRows.size(), from + pagination.getPageSize());
        List<Map<String, Object>> pageRows = new ArrayList<>(allRows.subList(from, to));
        response.setRows(pageRows);
        response.setRowCount(pageRows.size());
        response.setTotalNum(pagination.isReturnTotalNum() ? allRows.size() : null);
        response.setTotalNumCapped(pagination.isReturnTotalNum() && truncated);
        response.setPageNum(pagination.getPageNum());
        response.setPageSize(pagination.getPageSize());
        return response;
    }
}
