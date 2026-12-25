package io.yak.ops.dataservice.execution;

import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.Select;

import org.springframework.stereotype.Component;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Validates read-only service SQL and compiles named parameters to JDBC placeholders. */
@Component
public class DataServiceSqlCompiler {

    public CompiledSql compile(String sql, Map<String, ?> parameters) {
        if (sql == null || sql.trim().isEmpty()) {
            throw new IllegalArgumentException("SQL 不能为空");
        }
        Map<String, Object> values = new LinkedHashMap<>();
        if (parameters != null) {
            values.putAll(parameters);
        }
        String effectiveSql = sql;
        if (DataServiceDynamicSqlRenderer.isDynamic(sql)) {
            DataServiceDynamicSqlRenderer.validateTemplate(sql);
            effectiveSql = DataServiceDynamicSqlRenderer.render(sql, values);
        }
        validateStaticSelect(effectiveSql);
        List<ParameterOccurrence> occurrences = occurrences(effectiveSql);
        Set<String> names = new LinkedHashSet<>();
        for (ParameterOccurrence occurrence : occurrences) {
            names.add(occurrence.name);
        }
        for (String name : names) {
            if (!values.containsKey(name)) {
                throw new IllegalArgumentException("缺少请求参数：" + name);
            }
        }
        StringBuilder jdbcSql = new StringBuilder(effectiveSql.length() + 16);
        List<Object> bindings = new ArrayList<>();
        int lastIndex = 0;
        for (ParameterOccurrence occurrence : occurrences) {
            jdbcSql.append(effectiveSql, lastIndex, occurrence.start);
            Object value = values.get(occurrence.name);
            if (value instanceof Iterable) {
                appendIterable(jdbcSql, bindings, occurrence.name, (Iterable<?>) value);
            } else if (value != null && value.getClass().isArray()) {
                int length = Array.getLength(value);
                if (length == 0) {
                    throw new IllegalArgumentException("参数 " + occurrence.name + " 的 IN 取值不能为空");
                }
                for (int i = 0; i < length; i++) {
                    if (i > 0) {
                        jdbcSql.append(", ");
                    }
                    jdbcSql.append('?');
                    bindings.add(Array.get(value, i));
                }
            } else {
                jdbcSql.append('?');
                bindings.add(value);
            }
            lastIndex = occurrence.end;
        }
        jdbcSql.append(effectiveSql, lastIndex, effectiveSql.length());
        return new CompiledSql(jdbcSql.toString(), bindings);
    }

    private void appendIterable(StringBuilder jdbcSql, List<Object> bindings, String name,
                                Iterable<?> value) {
        int count = 0;
        for (Object item : value) {
            if (count > 0) {
                jdbcSql.append(", ");
            }
            jdbcSql.append('?');
            bindings.add(item);
            count++;
        }
        if (count == 0) {
            throw new IllegalArgumentException("参数 " + name + " 的 IN 取值不能为空");
        }
    }

    public List<String> parameterNames(String sql) {
        validateSelectOnly(sql);
        Set<String> names = new LinkedHashSet<>();
        for (ParameterOccurrence occurrence : occurrences(sql)) {
            names.add(occurrence.name);
        }
        if (DataServiceDynamicSqlRenderer.isDynamic(sql)) {
            names.addAll(DataServiceDynamicSqlRenderer.parameterNames(sql));
        }
        return new ArrayList<>(names);
    }

    private List<ParameterOccurrence> occurrences(String sql) {
        List<ParameterOccurrence> result = new ArrayList<>();
        boolean singleQuote = false;
        boolean doubleQuote = false;
        boolean backtick = false;
        boolean lineComment = false;
        boolean blockComment = false;
        for (int index = 0; index < sql.length(); index++) {
            char current = sql.charAt(index);
            char next = index + 1 < sql.length() ? sql.charAt(index + 1) : '\0';
            if (lineComment) {
                if (current == '\n' || current == '\r') {
                    lineComment = false;
                }
                continue;
            }
            if (blockComment) {
                if (current == '*' && next == '/') {
                    blockComment = false;
                    index++;
                }
                continue;
            }
            if (!singleQuote && !doubleQuote && !backtick) {
                if (current == '-' && next == '-') {
                    lineComment = true;
                    index++;
                    continue;
                }
                if (current == '/' && next == '*') {
                    blockComment = true;
                    index++;
                    continue;
                }
            }
            if (!doubleQuote && !backtick && current == '\'') {
                if (singleQuote && next == '\'') {
                    index++;
                    continue;
                }
                singleQuote = !singleQuote;
                continue;
            }
            if (!singleQuote && !backtick && current == '"') {
                doubleQuote = !doubleQuote;
                continue;
            }
            if (!singleQuote && !doubleQuote && current == '`') {
                backtick = !backtick;
                continue;
            }
            if (singleQuote || doubleQuote || backtick || current != ':') {
                continue;
            }
            if (next == ':' || (index > 0 && sql.charAt(index - 1) == ':')) {
                continue;
            }
            if (!(Character.isLetter(next) || next == '_')) {
                continue;
            }
            int end = index + 2;
            while (end < sql.length()) {
                char candidate = sql.charAt(end);
                if (!(Character.isLetterOrDigit(candidate) || candidate == '_')) {
                    break;
                }
                end++;
            }
            result.add(new ParameterOccurrence(index, end, sql.substring(index + 1, end)));
            index = end - 1;
        }
        return result;
    }

    public void validateSelectOnly(String sql) {
        if (sql == null || sql.trim().isEmpty()) {
            throw new IllegalArgumentException("SQL 不能为空");
        }
        if (DataServiceDynamicSqlRenderer.isDynamic(sql)) {
            DataServiceDynamicSqlRenderer.validateTemplate(sql);
            String rendered = DataServiceDynamicSqlRenderer.render(
                    sql, new LinkedHashMap<String, Object>()).trim();
            if (rendered.isEmpty()) {
                throw new IllegalArgumentException(
                        "动态 SQL 在无参数时不是有效的 SELECT 查询，请将基础 SELECT 语句保留在动态标签外");
            }
            validateStaticSelect(rendered);
            return;
        }
        validateStaticSelect(sql);
    }

    private void validateStaticSelect(String sql) {
        try {
            Statements statements = CCJSqlParserUtil.parseStatements(sql);
            if (statements.getStatements().size() != 1
                    || !(statements.getStatements().get(0) instanceof Select)) {
                throw new IllegalArgumentException("数据服务仅支持单条 SELECT 查询");
            }
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("SQL 解析失败：" + exception.getMessage(), exception);
        }
    }

    private static final class ParameterOccurrence {

        private final int start;

        private final int end;

        private final String name;

        private ParameterOccurrence(int start, int end, String name) {
            this.start = start;
            this.end = end;
            this.name = name;
        }
    }

    public static final class CompiledSql {

        private final String sql;
        private final List<Object> parameters;

        public CompiledSql(String sql, List<Object> parameters) {
            this.sql = sql;
            this.parameters = parameters;
        }

        public String getSql() {
            return sql;
        }

        public List<Object> getParameters() {
            return parameters;
        }
    }
}
