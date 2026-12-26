package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.spi.enums.DbType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Compiles a frozen quality rule into read-only aggregate SQL for the target datasource dialect. */
public class DataQualitySqlCompiler {

    private static final Pattern READ_ONLY_SELECT = Pattern.compile("(?is)^\\s*SELECT\\b.*");
    private static final Pattern UNSAFE_SQL = Pattern.compile(
            "(?is)(;|--|/\\*|\\*/|#|\\b(INSERT|UPDATE|DELETE|DROP|ALTER|TRUNCATE|CREATE|GRANT|REVOKE|"
                    + "MERGE|CALL|EXEC|EXECUTE|REPLACE|UPSERT|COPY|VACUUM|ATTACH|DETACH|PRAGMA|"
                    + "INTO|OUTFILE|DUMPFILE|UNION|INTERSECT|EXCEPT|LOCK|SHOW|DESCRIBE|EXPLAIN|"
                    + "LOAD_FILE|SLEEP|BENCHMARK|PG_SLEEP|PG_READ_FILE|PG_READ_BINARY_FILE|PG_LS_DIR|"
                    + "LO_IMPORT|LO_EXPORT)\\b|\\bFOR\\s+UPDATE\\b)");
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[\\p{L}_][\\p{L}\\p{N}_$]*$");
    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\$\\{([^}]*)}");
    private static final Pattern BIZDATE_EXPRESSION =
            Pattern.compile("^bizdate(?:([+-])(\\d{1,4}))?(?::([A-Za-z0-9/_-]+))?$");
    private static final int MAX_BIZDATE_OFFSET_DAYS = 3660;
    private static final Map<String, DateTimeFormatter> DATE_FORMATTERS = Arrays
            .asList("yyyyMMdd", "yyyy-MM", "yyyy-MM-dd", "yyyy/MM/dd").stream()
            .collect(Collectors.toMap(format -> format, format -> DateTimeFormatter.ofPattern(format, Locale.ROOT)));
    private static final Set<String> CUSTOM_SQL_PLACEHOLDERS = new HashSet<>(
            Arrays.asList("table", "where", "schedule.time"));
    private static final Set<DbType> REGEX_SUPPORTED_TYPES = EnumSet.of(
            DbType.MYSQL, DbType.POSTGRESQL, DbType.DORIS, DbType.STARROCKS,
            DbType.OCEANBASE, DbType.REDSHIFT, DbType.H2);
    private static final Set<DbType> FRESHNESS_SUPPORTED_TYPES = EnumSet.of(
            DbType.MYSQL, DbType.POSTGRESQL, DbType.DORIS, DbType.STARROCKS,
            DbType.OCEANBASE, DbType.REDSHIFT, DbType.H2);
    private static final int MAX_REGEX_PATTERN_LENGTH = 500;

    public CompiledRule compile(DataQualityParameters monitor, DataQualityParameters.Rule rule) {
        if (monitor == null || rule == null) {
            throw new IllegalArgumentException("质量规则快照不能为空");
        }
        DataQualityTemplateCatalog.Template template = DataQualityTemplateCatalog.get(rule.getTemplateCode());
        if (template == null) {
            throw new IllegalArgumentException("不支持的质量规则模板：" + rule.getTemplateCode());
        }
        DbType dbType = dbType(monitor.getType());
        String table = tableReference(monitor, dbType);
        String filter = resolveWhereFilter(monitor.getWhereClause(), monitor.getBusinessDate());
        String where = whereClause(filter);
        String column = null;
        if (template.getScope() == DataQualityRuleScope.COLUMN) {
            column = columnReference(rule.getFieldName(), dbType);
        } else if (trimToNull(rule.getFieldName()) != null) {
            throw new IllegalArgumentException("表级规则不能指定字段");
        }
        switch (template.getCode()) {
            case "TABLE_ROW_COUNT_FIXED":
            case "TABLE_ROW_COUNT_GT_ZERO":
                return new CompiledRule("SELECT COUNT(*) AS metric_value FROM " + table + where, template.getUnit());
            case "COLUMN_NULL_COUNT_FIXED":
            case "COLUMN_NULL_COUNT_ZERO":
                return new CompiledRule(
                        "SELECT COUNT(*) AS metric_value FROM " + table
                                + combineWhere(where, column + " IS NULL"),
                        template.getUnit());
            case "COLUMN_NULL_RATIO_FIXED":
                return new CompiledRule(
                        "SELECT CASE WHEN COUNT(*) = 0 THEN 0 ELSE COALESCE(SUM(CASE WHEN "
                                + column + " IS NULL THEN 1 ELSE 0 END), 0) * 1.0 / COUNT(*)"
                                + " END AS metric_value FROM " + table + where,
                        template.getUnit());
            case "COLUMN_DUPLICATE_COUNT_FIXED":
            case "COLUMN_DUPLICATE_COUNT_ZERO":
                return new CompiledRule(
                        "SELECT COUNT(" + column + ") - COUNT(DISTINCT " + column
                                + ") AS metric_value FROM " + table + where,
                        template.getUnit());
            case "COLUMN_DUPLICATE_RATIO_FIXED":
                return new CompiledRule(
                        "SELECT CASE WHEN COUNT(" + column + ") = 0 THEN 0 ELSE (COUNT(" + column
                                + ") - COUNT(DISTINCT " + column + ")) * 1.0 / COUNT(" + column
                                + ") END AS metric_value FROM " + table + where,
                        template.getUnit());
            case "COLUMN_UNIQUE_COUNT_FIXED":
                return new CompiledRule(
                        "SELECT COUNT(DISTINCT " + column + ") AS metric_value FROM " + table + where,
                        template.getUnit());
            case "COLUMN_SUM_FIXED":
                return new CompiledRule(
                        "SELECT COALESCE(SUM(" + column + "), 0) AS metric_value FROM " + table + where,
                        template.getUnit());
            case "COLUMN_AVG_FIXED":
                return new CompiledRule(
                        "SELECT COALESCE(AVG(" + column + "), 0) AS metric_value FROM " + table + where,
                        template.getUnit());
            case "COLUMN_RANGE_CHECK":
                return rangeRule(table, where, column, rule, template.getUnit());
            case "COLUMN_ENUM_CHECK":
                return enumRule(table, where, column, rule, template.getUnit());
            case "COLUMN_REGEX_CHECK":
                return regexRule(table, where, column, rule, dbType, template.getUnit());
            case "COLUMN_FRESHNESS_MINUTES":
                return freshnessRule(table, where, column, dbType, template.getUnit());
            case "TABLE_ROW_COUNT_COMPARE_DIFF":
            case "TABLE_ROW_COUNT_COMPARE_RATIO":
                return compareRowCountRule(monitor, rule, table, where, dbType);
            case "CUSTOM_SQL":
                return customSql(monitor, rule, table, filter, template.getUnit());
            default:
                throw new IllegalArgumentException("不支持的质量规则模板：" + template.getCode());
        }
    }

    private CompiledRule rangeRule(String table, String where, String column, DataQualityParameters.Rule rule,
                                   String unit) {
        BigDecimal minimum = requiredDecimal(param(rule, "min"), "数值范围校验缺少最小值");
        BigDecimal maximum = requiredDecimal(param(rule, "max"), "数值范围校验缺少最大值");
        if (minimum.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("数值范围最小值不能大于最大值");
        }
        String condition = column + " IS NOT NULL AND (" + column + " < " + literal(minimum)
                + " OR " + column + " > " + literal(maximum) + ")";
        String sql = "SELECT COALESCE(SUM(CASE WHEN " + condition
                + " THEN 1 ELSE 0 END), 0) AS metric_value FROM " + table + where;
        return new CompiledRule(sql, unit);
    }

    private CompiledRule enumRule(String table, String where, String column, DataQualityParameters.Rule rule,
                                  String unit) {
        Set<String> values = enumValues(rule);
        if (values.isEmpty()) {
            throw new IllegalArgumentException("枚举值校验至少需要一个允许值");
        }
        StringBuilder allowed = new StringBuilder();
        for (String value : values) {
            validateEnumLiteral(value);
            if (allowed.length() > 0) {
                allowed.append(", ");
            }
            allowed.append(stringLiteral(value));
        }
        String sql = "SELECT COALESCE(SUM(CASE WHEN " + column + " IS NOT NULL AND " + column
                + " NOT IN (" + allowed + ") THEN 1 ELSE 0 END), 0) AS metric_value FROM " + table + where;
        return new CompiledRule(sql, unit);
    }

    private CompiledRule regexRule(String table, String where, String column, DataQualityParameters.Rule rule,
                                   DbType dbType, String unit) {
        if (!REGEX_SUPPORTED_TYPES.contains(dbType)) {
            throw new IllegalArgumentException("当前数据源类型暂不支持正则表达式校验：" + dbType.name());
        }
        String pattern = paramText(rule, "pattern");
        if (pattern == null) {
            throw new IllegalArgumentException("正则表达式校验缺少正则表达式");
        }
        if (pattern.length() > MAX_REGEX_PATTERN_LENGTH) {
            throw new IllegalArgumentException("正则表达式长度不能超过 " + MAX_REGEX_PATTERN_LENGTH + " 个字符");
        }
        for (int index = 0; index < pattern.length(); index++) {
            char current = pattern.charAt(index);
            if (current < 0x20 || current == 0x7f) {
                throw new IllegalArgumentException("正则表达式不能包含控制字符");
            }
        }
        String operator = dbType == DbType.POSTGRESQL || dbType == DbType.REDSHIFT ? " !~ " : " NOT REGEXP ";
        String condition = column + " IS NOT NULL AND " + column + operator + regexLiteral(pattern, dbType);
        String sql = "SELECT COALESCE(SUM(CASE WHEN " + condition
                + " THEN 1 ELSE 0 END), 0) AS metric_value FROM " + table + where;
        return new CompiledRule(sql, unit);
    }

    private CompiledRule freshnessRule(String table, String where, String column, DbType dbType, String unit) {
        if (!FRESHNESS_SUPPORTED_TYPES.contains(dbType)) {
            throw new IllegalArgumentException("当前数据源类型暂不支持数据新鲜度校验：" + dbType.name());
        }
        String expression;
        if (dbType == DbType.POSTGRESQL || dbType == DbType.REDSHIFT) {
            expression = "EXTRACT(EPOCH FROM (CURRENT_TIMESTAMP - MAX(" + column + "))) / 60.0";
        } else if (dbType == DbType.H2) {
            expression = "DATEDIFF('MINUTE', MAX(" + column + "), CURRENT_TIMESTAMP)";
        } else {
            expression = "TIMESTAMPDIFF(MINUTE, MAX(" + column + "), NOW())";
        }
        return new CompiledRule("SELECT " + expression + " AS metric_value FROM " + table + where, unit);
    }

    private static String regexLiteral(String pattern, DbType dbType) {
        String escaped = pattern;
        if (dbType == DbType.MYSQL || dbType == DbType.DORIS || dbType == DbType.STARROCKS
                || dbType == DbType.OCEANBASE) {
            escaped = escaped.replace("\\", "\\\\");
        }
        return "'" + escaped.replace("'", "''") + "'";
    }

    private CompiledRule compareRowCountRule(DataQualityParameters monitor, DataQualityParameters.Rule rule,
                                             String targetTable, String targetWhere, DbType dbType) {
        String compareName = paramText(rule, "compareDatasetName");
        if (compareName == null) {
            throw new IllegalArgumentException("对比校验缺少对比数据集名称");
        }
        DataQualityParameters.CompareDataset compare = findCompareDataset(monitor, compareName);
        if (compare == null) {
            throw new IllegalArgumentException("对比数据集不存在或未配置：" + compareName);
        }
        String compareTable = tableReference(compare.getDatabase(), compare.getTable(), dbType);
        String compareFilter = resolveWhereFilter(compare.getFilterCondition(), monitor.getBusinessDate());
        String targetSql = "SELECT COUNT(*) AS metric_value FROM " + targetTable + targetWhere;
        String compareSql = "SELECT COUNT(*) AS metric_value FROM " + compareTable + whereClause(compareFilter);
        return new CompiledRule(targetSql, null, compareSql);
    }

    private DataQualityParameters.CompareDataset findCompareDataset(DataQualityParameters monitor, String name) {
        if (monitor.getCompareDatasets() == null) {
            return null;
        }
        for (DataQualityParameters.CompareDataset dataset : monitor.getCompareDatasets()) {
            if (dataset != null && name.equals(trimToNull(dataset.getCompareName()))) {
                return dataset;
            }
        }
        return null;
    }

    private CompiledRule customSql(DataQualityParameters monitor, DataQualityParameters.Rule rule, String table,
                                   String filter, String unit) {
        String rawSql = paramText(rule, "sql");
        if (rawSql == null) {
            throw new IllegalArgumentException("自定义 SQL 规则没有可执行 SQL");
        }
        String withDates = resolveDateVariables(rawSql, monitor.getBusinessDate(), true);
        String sql = withDates
                .replace("${table}", table)
                .replace("${where}", filter == null ? "1 = 1" : filter)
                .trim();
        checkReadOnlySql(sql);
        return new CompiledRule(sql, unit);
    }

    private Set<String> enumValues(DataQualityParameters.Rule rule) {
        Object raw = rule.getParams() == null ? null : rule.getParams().get("enumValues");
        Set<String> values = new LinkedHashSet<>();
        if (raw instanceof Collection) {
            for (Object item : (Collection<?>) raw) {
                if (item != null && !item.toString().trim().isEmpty()) {
                    values.add(item.toString().trim());
                }
            }
        } else if (raw != null) {
            for (String part : raw.toString().split("[,\\n，]")) {
                if (!part.trim().isEmpty()) {
                    values.add(part.trim());
                }
            }
        }
        return values;
    }

    private Object param(DataQualityParameters.Rule rule, String key) {
        if (rule == null || rule.getParams() == null) {
            return null;
        }
        return rule.getParams().get(key);
    }

    private String paramText(DataQualityParameters.Rule rule, String key) {
        Object value = param(rule, key);
        return value == null ? null : trimToNull(value.toString());
    }

    private BigDecimal requiredDecimal(Object value, String message) {
        if (value == null) {
            throw new IllegalArgumentException(message);
        }
        return DataQualityMetricEvaluator.parseDecimal(value.toString(), message);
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
        return tableReference(monitor.getDatabase(), monitor.getTable(), dbType);
    }

    private String tableReference(String databaseValue, String tableValue, DbType dbType) {
        List<String> segments = new ArrayList<>();
        String database = trimToNull(databaseValue);
        if (database != null) {
            addIdentifierSegments(segments, database, "数据库名称");
        }
        addIdentifierSegments(segments, tableValue, "表名称");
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

    private String combineWhere(String existingWhere, String condition) {
        if (existingWhere == null || existingWhere.isEmpty()) {
            return " WHERE (" + condition + ")";
        }
        return existingWhere + " AND (" + condition + ")";
    }

    private String resolveWhereFilter(String whereClause, String businessDate) {
        return normalizeWhere(resolveDateVariables(whereClause, businessDate, false));
    }

    private String resolveDateVariables(String text, String businessDate, boolean allowCustomPlaceholders) {
        String normalized = trimToNull(text);
        if (normalized == null || !normalized.contains("${")) {
            return normalized;
        }
        Matcher matcher = VARIABLE_PATTERN.matcher(normalized);
        StringBuffer result = new StringBuffer();
        LocalDate baseDate = null;
        while (matcher.find()) {
            String token = matcher.group(1).trim();
            if (allowCustomPlaceholders && CUSTOM_SQL_PLACEHOLDERS.contains(token)) {
                continue;
            }
            Matcher expression = BIZDATE_EXPRESSION.matcher(token);
            if (!expression.matches()) {
                throw new IllegalArgumentException("不支持的日期变量：${" + token + "}");
            }
            int offset = parseOffset(expression.group(1), expression.group(2));
            String format = expression.group(3) == null ? "yyyyMMdd" : expression.group(3);
            DateTimeFormatter formatter = DATE_FORMATTERS.get(format);
            if (formatter == null) {
                throw new IllegalArgumentException("不支持的日期格式：" + format);
            }
            if (baseDate == null) {
                baseDate = parseBusinessDate(businessDate);
            }
            String value = baseDate.plusDays(offset).format(formatter);
            matcher.appendReplacement(result, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private int parseOffset(String sign, String digits) {
        if (sign == null || digits == null) {
            return 0;
        }
        int value;
        try {
            value = Integer.parseInt(digits);
        } catch (NumberFormatException invalidOffset) {
            throw new IllegalArgumentException("业务日期偏移量格式不正确");
        }
        if (value <= 0 || value > MAX_BIZDATE_OFFSET_DAYS) {
            throw new IllegalArgumentException("业务日期偏移量超出支持范围");
        }
        return "-".equals(sign) ? -value : value;
    }

    private LocalDate parseBusinessDate(String businessDate) {
        String normalized = trimToNull(businessDate);
        if (normalized == null) {
            throw new IllegalArgumentException("质量检查配置了业务日期变量，但执行快照缺少 businessDate");
        }
        try {
            return LocalDate.parse(normalized, DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (DateTimeParseException invalidDate) {
            throw new IllegalArgumentException("业务日期格式不正确，应为 yyyy-MM-dd");
        }
    }

    private String whereClause(String filter) {
        return filter == null ? "" : " WHERE (" + filter + ")";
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

    private static String literal(BigDecimal value) {
        return DataQualityMetricEvaluator.format(value);
    }

    private static String stringLiteral(String value) {
        return "'" + value.replace("'", "''") + "'";
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    /** Compiled read-only aggregate SQL and its metric unit. */
    public static class CompiledRule {

        private final String sql;
        private final String unit;
        private final String compareSql;

        public CompiledRule(String sql, String unit) {
            this(sql, unit, null);
        }

        public CompiledRule(String sql, String unit, String compareSql) {
            this.sql = sql;
            this.unit = unit;
            this.compareSql = compareSql;
        }

        public String getSql() {
            return sql;
        }

        public String getUnit() {
            return unit;
        }

        public String getCompareSql() {
            return compareSql;
        }
    }
}
