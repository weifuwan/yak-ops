package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.spi.enums.DbType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Compiles a frozen quality rule into read-only aggregate SQL for the target datasource dialect.
 */
public class DataQualitySqlCompiler {

    private static final Pattern READ_ONLY_SELECT = Pattern.compile("(?is)^\\s*SELECT\\b.*");
    private static final Pattern UNSAFE_SQL = Pattern.compile(
            "(?is)(;|--|/\\*|\\*/|#|\\b(INSERT|UPDATE|DELETE|DROP|ALTER|TRUNCATE|CREATE|GRANT|REVOKE|"
                    + "MERGE|CALL|EXEC|EXECUTE|REPLACE|UPSERT|COPY|VACUUM|ATTACH|DETACH|PRAGMA|"
                    + "INTO|OUTFILE|DUMPFILE|UNION|INTERSECT|EXCEPT|LOCK|SHOW|DESCRIBE|EXPLAIN|"
                    + "LOAD_FILE|SLEEP|BENCHMARK|PG_SLEEP|PG_READ_FILE|PG_READ_BINARY_FILE|PG_LS_DIR|"
                    + "LO_IMPORT|LO_EXPORT)\\b|\\bFOR\\s+UPDATE\\b)");
    private static final Pattern SAFE_IDENTIFIER =
            Pattern.compile("^[\\p{L}_][\\p{L}\\p{N}_$]*$");

    private final DataQualityMetricEvaluator evaluator = new DataQualityMetricEvaluator();

    public CompiledRule compile(DataQualityParameters monitor, DataQualityParameters.Rule rule) {
        if (monitor == null || rule == null) {
            throw new IllegalArgumentException("质量规则快照不能为空");
        }
        DataQualityRuleType ruleType = DataQualityRuleType.fromCode(rule.getRuleType());
        if (ruleType == null) {
            throw new IllegalArgumentException("不支持的质量规则类型：" + rule.getRuleType());
        }
        DbType dbType = dbType(monitor.getType());
        String table = tableReference(monitor, dbType);
        String where = whereClause(monitor.getWhereClause());
        DataQualityComparisonOperator operator = operator(rule);
        String column = null;
        if (ruleType.getScope() == io.yak.ops.common.enums.DataQualityRuleScope.COLUMN) {
            column = columnReference(rule.getColumnName(), dbType);
        } else if (ruleType == DataQualityRuleType.CUSTOM_SQL
                && rule.getColumnName() != null && !rule.getColumnName().trim().isEmpty()) {
            column = columnReference(rule.getColumnName(), dbType);
        }

        switch (ruleType) {
            case TABLE_ROW_COUNT:
                return scalar(
                        "SELECT COUNT(*) AS metric_value FROM " + table + where,
                        operator, rule.getThreshold(), rule.getThresholdEnd(), ruleType.getUnit());
            case COLUMN_NOT_NULL:
                return scalar(
                        "SELECT CASE WHEN COUNT(*) = 0 THEN 100 ELSE ROUND(SUM(CASE WHEN " + column
                                + " IS NOT NULL THEN 1 ELSE 0 END) * 100.0 / COUNT(*), 6) END AS metric_value FROM "
                                + table + where,
                        operator, rule.getThreshold(), rule.getThresholdEnd(), ruleType.getUnit());
            case COLUMN_UNIQUE:
                return scalar(
                        "SELECT CASE WHEN COUNT(" + column + ") = 0 THEN 100 ELSE ROUND(COUNT(DISTINCT "
                                + column + ") * 100.0 / COUNT(" + column + "), 6) END AS metric_value FROM "
                                + table + where,
                        operator, rule.getThreshold(), rule.getThresholdEnd(), ruleType.getUnit());
            case COLUMN_RANGE:
                return rangeRule(table, where, column, rule);
            case COLUMN_ENUM:
                return enumRule(table, where, column, rule);
            case CUSTOM_SQL:
                return customSql(monitor, rule, table, column, operator);
            default:
                throw new IllegalArgumentException("不支持的质量规则类型：" + ruleType);
        }
    }

    private CompiledRule rangeRule(String table, String where, String column, DataQualityParameters.Rule rule) {
        BigDecimal minimum = required(rule.getThreshold(), "字段数值范围缺少最小值");
        BigDecimal maximum = required(rule.getThresholdEnd(), "字段数值范围缺少最大值");
        if (minimum.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("字段数值范围最小值不能大于最大值");
        }
        String condition = column + " < " + literal(minimum) + " OR " + column + " > " + literal(maximum);
        String sql = "SELECT COALESCE(SUM(CASE WHEN " + condition + " THEN 1 ELSE 0 END), 0) AS metric_value FROM "
                + table + where;
        return new CompiledRule(sql, DataQualityComparisonOperator.EQ, BigDecimal.ZERO, null,
                "字段值位于 " + DataQualityMetricEvaluator.format(minimum) + " ~ "
                        + DataQualityMetricEvaluator.format(maximum),
                "条");
    }

    private CompiledRule enumRule(String table, String where, String column, DataQualityParameters.Rule rule) {
        Set<String> values = new LinkedHashSet<>();
        if (rule.getEnumValues() != null) {
            for (String value : rule.getEnumValues()) {
                if (value != null && !value.trim().isEmpty()) {
                    String normalized = value.trim();
                    validateEnumLiteral(normalized);
                    values.add(normalized);
                }
            }
        }
        if (values.isEmpty()) {
            throw new IllegalArgumentException("字段枚举值规则至少需要一个允许值");
        }
        StringBuilder allowed = new StringBuilder();
        for (String value : values) {
            if (allowed.length() > 0) {
                allowed.append(", ");
            }
            allowed.append(stringLiteral(value));
        }
        String sql = "SELECT COALESCE(SUM(CASE WHEN " + column + " IS NOT NULL AND " + column
                + " NOT IN (" + allowed + ") THEN 1 ELSE 0 END), 0) AS metric_value FROM " + table + where;
        return new CompiledRule(sql, DataQualityComparisonOperator.EQ, BigDecimal.ZERO, null,
                "字段值属于 [" + joinValues(values) + "]", "条");
    }

    private CompiledRule customSql(DataQualityParameters monitor, DataQualityParameters.Rule rule,
                                   String table, String column, DataQualityComparisonOperator operator) {
        String rawSql = trimToNull(rule.getCustomSql());
        if (rawSql == null) {
            throw new IllegalArgumentException("自定义 SQL 规则没有可执行 SQL");
        }
        String filter = normalizeWhere(monitor.getWhereClause());
        String sql = rawSql
                .replace("${table}", table)
                .replace("${where}", filter == null ? "1 = 1" : filter)
                .replace("${column}", column == null ? "" : column)
                .trim();
        checkReadOnlySql(sql);
        return scalar(sql, operator, rule.getThreshold(), rule.getThresholdEnd(), null);
    }

    private CompiledRule scalar(String sql, DataQualityComparisonOperator operatorMeta,
                                BigDecimal threshold, BigDecimal thresholdEnd, String unit) {
        DataQualityComparisonOperator normalized = operatorMeta == null
                ? DataQualityComparisonOperator.EQ
                : operatorMeta;
        BigDecimal expected = required(threshold, "规则阈值不能为空");
        if (normalized == DataQualityComparisonOperator.BETWEEN) {
            required(thresholdEnd, "区间规则缺少最大阈值");
        }
        String expectedValue = evaluator.expectedValue(normalized, expected, thresholdEnd, unit);
        return new CompiledRule(sql, normalized, expected, thresholdEnd, expectedValue, unit);
    }

    private DbType dbType(String value) {
        if (trimToNull(value) == null) {
            throw new IllegalArgumentException("数据源类型不能为空");
        }
        try {
            return DbType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalidType) {
            throw new IllegalArgumentException("不支持的数据源类型：" + value);
        }
    }

    private String tableReference(DataQualityParameters monitor, DbType dbType) {
        List<String> segments = new ArrayList<>();
        String database = trimToNull(monitor.getDatabase());
        if (database != null) {
            addIdentifierSegments(segments, database, "数据库名称");
        }
        addIdentifierSegments(segments, monitor.getTable(), "表名称");
        StringBuilder result = new StringBuilder();
        for (String segment : segments) {
            if (result.length() > 0) {
                result.append('.');
            }
            result.append(quoteIdentifier(segment, dbType));
        }
        return result.toString();
    }

    private String columnReference(String columnName, DbType dbType) {
        String normalized = trimToNull(columnName);
        if (normalized == null) {
            throw new IllegalArgumentException("字段名称不能为空");
        }
        List<String> segments = new ArrayList<>();
        addIdentifierSegments(segments, normalized, "字段名称");
        StringBuilder result = new StringBuilder();
        for (String segment : segments) {
            if (result.length() > 0) {
                result.append('.');
            }
            result.append(quoteIdentifier(segment, dbType));
        }
        return result.toString();
    }

    private void addIdentifierSegments(List<String> segments, String value, String label) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空");
        }
        for (String segment : value.trim().split("\\.", -1)) {
            if (segment.isEmpty() || !SAFE_IDENTIFIER.matcher(segment).matches()) {
                throw new IllegalArgumentException(label + "包含不安全字符：" + value);
            }
            segments.add(segment);
        }
    }

    private String quoteIdentifier(String identifier, DbType dbType) {
        if (usesBracket(dbType)) {
            return "[" + identifier.replace("]", "]]") + "]";
        }
        if (usesBacktick(dbType)) {
            return "`" + identifier.replace("`", "``") + "`";
        }
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    private boolean usesBacktick(DbType dbType) {
        return dbType == DbType.MYSQL || dbType == DbType.DORIS || dbType == DbType.STARROCKS
                || dbType == DbType.CLICKHOUSE || dbType == DbType.HIVE || dbType == DbType.SPARK
                || dbType == DbType.ALIYUN_SERVERLESS_SPARK || dbType == DbType.KYUUBI
                || dbType == DbType.OCEANBASE || dbType == DbType.DATABEND;
    }

    private boolean usesBracket(DbType dbType) {
        return dbType == DbType.SQLSERVER || dbType == DbType.AZURESQL;
    }

    private String whereClause(String filter) {
        String normalized = normalizeWhere(filter);
        return normalized == null ? "" : " WHERE (" + normalized + ")";
    }

    private String normalizeWhere(String filter) {
        String normalized = trimToNull(filter);
        if (normalized == null) {
            return null;
        }
        checkSafeFragment(normalized);
        return normalized;
    }

    private void checkSafeFragment(String fragment) {
        if (containsUnsafeSql(fragment) || !hasBalancedParentheses(fragment)) {
            throw new IllegalArgumentException("数据范围仅允许填写安全的 WHERE 条件片段");
        }
    }

    private void checkReadOnlySql(String sql) {
        if (sql == null || !READ_ONLY_SELECT.matcher(sql).matches()) {
            throw new IllegalArgumentException("自定义 SQL 仅允许执行单条 SELECT 查询");
        }
        if (containsUnsafeSql(sql) || !hasBalancedParentheses(sql)) {
            throw new IllegalArgumentException("自定义 SQL 仅允许只读查询且不能包含注释或危险关键字");
        }
    }

    private static boolean containsUnsafeSql(String sql) {
        return UNSAFE_SQL.matcher(stripQuotedSql(sql)).find();
    }

    private static String stripQuotedSql(String sql) {
        StringBuilder sanitized = new StringBuilder(sql.length());
        char quote = 0;
        boolean escaped = false;
        for (int index = 0; index < sql.length(); index++) {
            char current = sql.charAt(index);
            if (quote != 0) {
                if (quote == ']') {
                    if (current == ']') {
                        if (index + 1 < sql.length() && sql.charAt(index + 1) == ']') {
                            index++;
                        } else {
                            quote = 0;
                        }
                    }
                    sanitized.append(' ');
                    continue;
                }
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == quote) {
                    if (index + 1 < sql.length() && sql.charAt(index + 1) == quote) {
                        index++;
                    } else {
                        quote = 0;
                    }
                }
                sanitized.append(' ');
                continue;
            }
            if (current == '\'' || current == '"' || current == '`') {
                quote = current;
                sanitized.append(' ');
            } else if (current == '[') {
                quote = ']';
                sanitized.append(' ');
            } else {
                sanitized.append(current);
            }
        }
        return sanitized.toString();
    }

    private static boolean hasBalancedParentheses(String value) {
        int depth = 0;
        char quote = 0;
        boolean escaped = false;
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == quote) {
                    quote = 0;
                }
                continue;
            }
            if (current == '\'' || current == '"') {
                quote = current;
            } else if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;
                if (depth < 0) {
                    return false;
                }
            }
        }
        return quote == 0 && depth == 0;
    }

    private static void validateEnumLiteral(String value) {
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (current == '\\' || Character.isISOControl(current)) {
                throw new IllegalArgumentException("枚举值包含不支持的特殊字符");
            }
        }
    }

    private DataQualityComparisonOperator operator(DataQualityParameters.Rule rule) {
        String value = rule.getComparisonOperator();
        if (trimToNull(value) == null) {
            return DataQualityComparisonOperator.EQ;
        }
        DataQualityComparisonOperator operator = DataQualityComparisonOperator.fromValue(value);
        if (operator == null) {
            throw new IllegalArgumentException("不支持的质量比较方式：" + value);
        }
        return operator;
    }

    private static BigDecimal required(BigDecimal value, String message) {
        if (value == null) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }

    private static String literal(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String stringLiteral(String value) {
        return "'" + value.replace("'", "''") + "'";
    }

    private static String joinValues(Set<String> values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (result.length() > 0) {
                result.append(", ");
            }
            result.append(value);
        }
        return result.toString();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    /** Compiled SQL and its evaluation metadata. */
    public static class CompiledRule {

        private final String sql;
        private final DataQualityComparisonOperator operator;
        private final BigDecimal threshold;
        private final BigDecimal thresholdEnd;
        private final String expectedValue;
        private final String unit;

        public CompiledRule(String sql, DataQualityComparisonOperator operator, BigDecimal threshold,
                            BigDecimal thresholdEnd, String expectedValue, String unit) {
            this.sql = sql;
            this.operator = operator;
            this.threshold = threshold;
            this.thresholdEnd = thresholdEnd;
            this.expectedValue = expectedValue;
            this.unit = unit;
        }

        public String getSql() {
            return sql;
        }

        public DataQualityComparisonOperator getOperator() {
            return operator;
        }

        public BigDecimal getThreshold() {
            return threshold;
        }

        public BigDecimal getThresholdEnd() {
            return thresholdEnd;
        }

        public String getExpectedValue() {
            return expectedValue;
        }

        public String getUnit() {
            return unit;
        }
    }
}
