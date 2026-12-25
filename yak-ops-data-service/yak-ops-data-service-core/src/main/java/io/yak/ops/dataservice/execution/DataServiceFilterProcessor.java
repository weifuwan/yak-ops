package io.yak.ops.dataservice.execution;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataServiceMaskPolicyPO;
import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Validates and executes Data Service request/response filters. */
@Component
public class DataServiceFilterProcessor {

    public static final String MASK_PHONE = "PHONE";
    public static final String MASK_EMAIL = "EMAIL";
    public static final String MASK_ID_CARD = "ID_CARD";
    public static final String MASK_NAME = "NAME";
    public static final String MASK_BANK_CARD = "BANK_CARD";
    public static final String MASK_CUSTOM = "CUSTOM";

    public static final Set<String> MASK_TYPES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            MASK_PHONE, MASK_EMAIL, MASK_ID_CARD, MASK_NAME, MASK_BANK_CARD, MASK_CUSTOM)));

    private static final int MAX_REQUEST_RULES = 20;
    private static final int MAX_RESPONSE_FIELDS = 100;
    private static final int MAX_MASKS = 100;
    private static final int MAX_FIELD_LENGTH = 128;
    private static final int MAX_PATTERN_LENGTH = 300;
    private static final int MAX_REPLACEMENT_LENGTH = 100;
    private static final int MAX_COMPILED_EXPRESSIONS = 1000;

    private final ConcurrentHashMap<String, DataServiceFilterExpressions.ExpressionEvaluator> expressions =
            new ConcurrentHashMap<>();

    public DataServiceFilterConfig emptyConfig() {
        return ensureShape(new DataServiceFilterConfig());
    }

    public DataServiceFilterConfig parse(String json) {
        if (StringUtils.isBlank(json)) {
            return emptyConfig();
        }
        try {
            DataServiceFilterConfig parsed = JSONUtils.parseObject(json, DataServiceFilterConfig.class);
            return ensureShape(parsed == null ? new DataServiceFilterConfig() : parsed);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("过滤器配置解析失败", exception);
        }
    }

    public DataServiceFilterConfig parseOrEmpty(String json) {
        try {
            return parse(json);
        } catch (RuntimeException exception) {
            return emptyConfig();
        }
    }

    public String serialize(DataServiceFilterConfig config) {
        if (isEmpty(config)) {
            return null;
        }
        return JSONUtils.toJsonString(config);
    }

    public String describe(DataServiceFilterConfig config) {
        if (isEmpty(config)) {
            return "-";
        }
        return JSONUtils.toJsonString(config);
    }

    public boolean isEmpty(DataServiceFilterConfig config) {
        if (config == null) {
            return true;
        }
        boolean noRequest = config.getRequest() == null || config.getRequest().isEmpty();
        DataServiceFilterConfig.ResponseFilter response = config.getResponse();
        boolean noResponse = response == null
                || ((response.getIncludeFields() == null || response.getIncludeFields().isEmpty())
                && (response.getExcludeFields() == null || response.getExcludeFields().isEmpty())
                && (response.getMasks() == null || response.getMasks().isEmpty()));
        return noRequest && noResponse;
    }

    public DataServiceFilterConfig normalize(DataServiceFilterConfig input, List<String> parameterNames) {
        DataServiceFilterConfig result = new DataServiceFilterConfig();
        if (input == null) {
            return ensureShape(result);
        }
        List<DataServiceFilterConfig.RequestFilterRule> rules = input.getRequest() == null
                ? Collections.<DataServiceFilterConfig.RequestFilterRule>emptyList() : input.getRequest();
        if (rules.size() > MAX_REQUEST_RULES) {
            throw new IllegalArgumentException("请求过滤器数量不能超过 " + MAX_REQUEST_RULES + " 个");
        }
        List<DataServiceFilterConfig.RequestFilterRule> normalizedRules = new ArrayList<>(rules.size());
        for (int index = 0; index < rules.size(); index++) {
            DataServiceFilterConfig.RequestFilterRule rule = rules.get(index);
            if (rule == null) {
                throw new IllegalArgumentException("第 " + (index + 1) + " 条请求过滤器不能为空");
            }
            String target = StringUtils.trimToNull(rule.getTarget());
            if (target == null) {
                throw new IllegalArgumentException("第 " + (index + 1) + " 条请求过滤器的目标参数不能为空");
            }
            if (target.length() > 64) {
                throw new IllegalArgumentException("请求过滤器目标参数不能超过 64 个字符：" + target);
            }
            if (parameterNames != null && !parameterNames.contains(target)) {
                throw new IllegalArgumentException("请求过滤器目标参数不在 SQL 参数中：" + target);
            }
            String engine = DataServiceFilterExpressions.normalizeEngine(rule.getEngine());
            String expression = StringUtils.trimToNull(rule.getExpression());
            if (expression == null) {
                throw new IllegalArgumentException("第 " + (index + 1) + " 条请求过滤器的表达式不能为空");
            }
            try {
                DataServiceFilterExpressions.compile(engine, expression);
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(
                        "第 " + (index + 1) + " 条请求过滤器表达式无效：" + exception.getMessage(), exception);
            }
            DataServiceFilterConfig.RequestFilterRule normalized = new DataServiceFilterConfig.RequestFilterRule();
            normalized.setTarget(target);
            normalized.setEngine(engine);
            normalized.setExpression(expression);
            normalizedRules.add(normalized);
        }

        DataServiceFilterConfig.ResponseFilter response = input.getResponse();
        DataServiceFilterConfig.ResponseFilter normalizedResponse = new DataServiceFilterConfig.ResponseFilter();
        if (response != null) {
            List<String> includeFields = normalizeFields(response.getIncludeFields(), "保留字段");
            List<String> excludeFields = normalizeFields(response.getExcludeFields(), "排除字段");
            for (String field : includeFields) {
                if (excludeFields.contains(field)) {
                    throw new IllegalArgumentException("字段不能同时出现在保留与排除列表中：" + field);
                }
            }
            List<DataServiceFilterConfig.MaskRule> masks = response.getMasks() == null
                    ? Collections.<DataServiceFilterConfig.MaskRule>emptyList() : response.getMasks();
            if (masks.size() > MAX_MASKS) {
                throw new IllegalArgumentException("脱敏规则数量不能超过 " + MAX_MASKS + " 个");
            }
            List<DataServiceFilterConfig.MaskRule> normalizedMasks = new ArrayList<>(masks.size());
            Set<String> maskFields = new LinkedHashSet<>();
            for (int index = 0; index < masks.size(); index++) {
                DataServiceFilterConfig.MaskRule mask = masks.get(index);
                if (mask == null) {
                    throw new IllegalArgumentException("第 " + (index + 1) + " 条脱敏规则不能为空");
                }
                String field = StringUtils.trimToNull(mask.getField());
                if (field == null) {
                    throw new IllegalArgumentException("第 " + (index + 1) + " 条脱敏规则的字段不能为空");
                }
                if (field.length() > MAX_FIELD_LENGTH) {
                    throw new IllegalArgumentException("脱敏字段不能超过 " + MAX_FIELD_LENGTH + " 个字符：" + field);
                }
                if (!maskFields.add(field)) {
                    throw new IllegalArgumentException("脱敏字段重复：" + field);
                }
                Long policyId = mask.getPolicyId();
                if (policyId != null) {
                    if (policyId <= 0L) {
                        throw new IllegalArgumentException("脱敏策略 ID 无效：" + policyId);
                    }
                    DataServiceFilterConfig.MaskRule policyMask = new DataServiceFilterConfig.MaskRule();
                    policyMask.setField(field);
                    policyMask.setPolicyId(policyId);
                    normalizedMasks.add(policyMask);
                    continue;
                }
                String type = StringUtils.trimToEmpty(mask.getType()).toUpperCase(Locale.ROOT);
                if (!MASK_TYPES.contains(type)) {
                    throw new IllegalArgumentException("不支持的脱敏类型：" + mask.getType());
                }
                String pattern = StringUtils.trimToNull(mask.getPattern());
                String replacement = StringUtils.trimToNull(mask.getReplacement());
                if (pattern != null && pattern.length() > MAX_PATTERN_LENGTH) {
                    throw new IllegalArgumentException("脱敏正则表达式不能超过 " + MAX_PATTERN_LENGTH + " 个字符");
                }
                if (replacement != null && replacement.length() > MAX_REPLACEMENT_LENGTH) {
                    throw new IllegalArgumentException("脱敏替换内容不能超过 " + MAX_REPLACEMENT_LENGTH + " 个字符");
                }
                DataServiceFilterConfig.MaskRule normalizedMask = new DataServiceFilterConfig.MaskRule();
                normalizedMask.setField(field);
                normalizedMask.setType(type);
                if (MASK_CUSTOM.equals(type)) {
                    if (pattern != null) {
                        try {
                            Pattern.compile(pattern);
                        } catch (PatternSyntaxException exception) {
                            throw new IllegalArgumentException(
                                    "脱敏正则表达式无效：" + exception.getDescription(), exception);
                        }
                    }
                    normalizedMask.setPattern(pattern);
                    normalizedMask.setReplacement(replacement == null ? "****" : replacement);
                }
                normalizedMasks.add(normalizedMask);
            }
            normalizedResponse.setIncludeFields(includeFields);
            normalizedResponse.setExcludeFields(excludeFields);
            normalizedResponse.setMasks(normalizedMasks);
        }
        result.setRequest(normalizedRules);
        result.setResponse(normalizedResponse);
        return result;
    }

    public Map<String, String> applyRequest(DataServiceFilterConfig config,
                                            Map<String, String> parameters) {
        List<DataServiceFilterConfig.RequestFilterRule> rules =
                config == null ? null : config.getRequest();
        if (rules == null || rules.isEmpty()) {
            return parameters;
        }
        Map<String, String> result = new LinkedHashMap<>();
        if (parameters != null) {
            result.putAll(parameters);
        }
        for (DataServiceFilterConfig.RequestFilterRule rule : rules) {
            if (rule == null || StringUtils.isBlank(rule.getTarget())
                    || StringUtils.isBlank(rule.getExpression())) {
                continue;
            }
            String target = rule.getTarget().trim();
            String engine = DataServiceFilterExpressions.normalizeEngine(rule.getEngine());
            String expression = rule.getExpression().trim();
            DataServiceFilterExpressions.ExpressionEvaluator evaluator = evaluator(engine, expression);
            Object value;
            try {
                value = evaluator.evaluate(result);
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(
                        "请求参数过滤器执行失败（" + target + "）：" + exception.getMessage(), exception);
            }
            String converted = DataServiceFilterExpressions.stringify(value);
            if (converted == null) {
                result.remove(target);
            } else {
                result.put(target, converted);
            }
        }
        return result;
    }

    public DataServiceQueryResponse applyResponse(DataServiceFilterConfig config,
                                                  DataServiceQueryResponse response) {
        return applyResponse(config, response, Collections.<Long, DataServiceMaskPolicyPO>emptyMap());
    }

    public DataServiceQueryResponse applyResponse(DataServiceFilterConfig config,
                                                  DataServiceQueryResponse response,
                                                  Map<Long, DataServiceMaskPolicyPO> policies) {
        DataServiceFilterConfig.ResponseFilter filter = config == null ? null : config.getResponse();
        if (response == null || filter == null || isEmptyResponseFilter(filter)) {
            return response;
        }
        Map<Long, DataServiceMaskPolicyPO> resolvedPolicies = policies == null
                ? Collections.<Long, DataServiceMaskPolicyPO>emptyMap() : policies;
        Set<String> includeFields = new LinkedHashSet<>(nonNull(filter.getIncludeFields()));
        Set<String> excludeFields = new LinkedHashSet<>(nonNull(filter.getExcludeFields()));
        Map<String, DataServiceFilterConfig.MaskRule> masks = new LinkedHashMap<>();
        if (filter.getMasks() != null) {
            for (DataServiceFilterConfig.MaskRule mask : filter.getMasks()) {
                if (mask == null || StringUtils.isBlank(mask.getField())) {
                    continue;
                }
                String field = mask.getField().trim();
                if (mask.getPolicyId() != null) {
                    DataServiceMaskPolicyPO policy = resolvedPolicies.get(mask.getPolicyId());
                    if (policy == null || !Boolean.TRUE.equals(policy.getEnabled())) {
                        throw new IllegalStateException("脱敏策略不存在或已禁用：" + mask.getPolicyId());
                    }
                    masks.put(field, maskFromPolicy(field, policy));
                } else {
                    masks.put(field, mask.getType() == null ? mask : normalizeMaskType(mask));
                }
            }
        }
        List<String> sourceColumns = response.getColumns() == null
                ? Collections.<String>emptyList() : response.getColumns();
        List<String> columns = new ArrayList<>();
        for (String column : sourceColumns) {
            if (!includeFields.isEmpty() && !includeFields.contains(column)) {
                continue;
            }
            if (excludeFields.contains(column)) {
                continue;
            }
            columns.add(column);
        }
        Map<String, String> columnTypes = new LinkedHashMap<>();
        Map<String, String> sourceTypes = response.getColumnTypes();
        for (String column : columns) {
            if (sourceTypes != null && sourceTypes.containsKey(column)) {
                columnTypes.put(column, sourceTypes.get(column));
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        if (response.getRows() != null) {
            for (Map<String, Object> sourceRow : response.getRows()) {
                Map<String, Object> row = new LinkedHashMap<>();
                if (sourceRow != null) {
                    for (String column : columns) {
                        if (!sourceRow.containsKey(column)) {
                            continue;
                        }
                        Object value = sourceRow.get(column);
                        DataServiceFilterConfig.MaskRule mask = masks.get(column);
                        if (mask != null && value != null) {
                            value = maskValue(String.valueOf(value), mask);
                        }
                        row.put(column, value);
                    }
                }
                rows.add(row);
            }
        }
        DataServiceQueryResponse result = response.copyWithDuration(response.getDurationMs());
        result.setColumns(columns);
        result.setColumnTypes(columnTypes);
        result.setRows(rows);
        result.setRowCount(rows.size());
        return result;
    }

    private DataServiceFilterConfig.MaskRule maskFromPolicy(String field, DataServiceMaskPolicyPO policy) {
        DataServiceFilterConfig.MaskRule mask = new DataServiceFilterConfig.MaskRule();
        mask.setField(field);
        String type = StringUtils.trimToEmpty(policy.getMaskType()).toUpperCase(Locale.ROOT);
        mask.setType(type);
        if (MASK_CUSTOM.equals(type)) {
            mask.setPattern(StringUtils.trimToNull(policy.getPattern()));
            String replacement = StringUtils.trimToNull(policy.getReplacement());
            mask.setReplacement(replacement == null ? "****" : replacement);
        }
        return mask;
    }

    private DataServiceFilterConfig.MaskRule normalizeMaskType(DataServiceFilterConfig.MaskRule mask) {
        DataServiceFilterConfig.MaskRule normalized = new DataServiceFilterConfig.MaskRule();
        normalized.setField(mask.getField().trim());
        normalized.setType(mask.getType().trim().toUpperCase(Locale.ROOT));
        normalized.setPattern(StringUtils.trimToNull(mask.getPattern()));
        normalized.setReplacement(StringUtils.trimToNull(mask.getReplacement()));
        return normalized;
    }

    private boolean isEmptyResponseFilter(DataServiceFilterConfig.ResponseFilter filter) {
        return (filter.getIncludeFields() == null || filter.getIncludeFields().isEmpty())
                && (filter.getExcludeFields() == null || filter.getExcludeFields().isEmpty())
                && (filter.getMasks() == null || filter.getMasks().isEmpty());
    }

    private List<String> normalizeFields(List<String> input, String label) {
        if (input == null) {
            return new ArrayList<>();
        }
        if (input.size() > MAX_RESPONSE_FIELDS) {
            throw new IllegalArgumentException(label + "数量不能超过 " + MAX_RESPONSE_FIELDS + " 个");
        }
        List<String> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String item : input) {
            String field = StringUtils.trimToNull(item);
            if (field == null) {
                continue;
            }
            if (field.length() > MAX_FIELD_LENGTH) {
                throw new IllegalArgumentException(label + "不能超过 " + MAX_FIELD_LENGTH + " 个字符：" + field);
            }
            if (seen.add(field)) {
                result.add(field);
            }
        }
        if (result.size() > MAX_RESPONSE_FIELDS) {
            throw new IllegalArgumentException(label + "数量不能超过 " + MAX_RESPONSE_FIELDS + " 个");
        }
        return result;
    }

    private List<String> nonNull(List<String> values) {
        return values == null ? Collections.<String>emptyList() : values;
    }

    private DataServiceFilterExpressions.ExpressionEvaluator evaluator(String engine, String expression) {
        String key = engine + '\u0000' + expression;
        DataServiceFilterExpressions.ExpressionEvaluator cached = expressions.get(key);
        if (cached != null) {
            return cached;
        }
        DataServiceFilterExpressions.ExpressionEvaluator compiled =
                DataServiceFilterExpressions.compile(engine, expression);
        if (expressions.size() >= MAX_COMPILED_EXPRESSIONS) {
            expressions.clear();
        }
        expressions.put(key, compiled);
        return compiled;
    }

    private String maskValue(String value, DataServiceFilterConfig.MaskRule mask) {
        String type = mask.getType() == null ? MASK_CUSTOM : mask.getType().toUpperCase(Locale.ROOT);
        if (MASK_PHONE.equals(type)) {
            return maskPhone(value);
        }
        if (MASK_EMAIL.equals(type)) {
            return maskEmail(value);
        }
        if (MASK_ID_CARD.equals(type)) {
            return maskIdCard(value);
        }
        if (MASK_NAME.equals(type)) {
            return maskName(value);
        }
        if (MASK_BANK_CARD.equals(type)) {
            return maskBankCard(value);
        }
        return maskCustom(value, mask);
    }

    private String maskPhone(String value) {
        if (value.length() < 7) {
            return repeat('*', value.length());
        }
        return value.substring(0, 3) + "****" + value.substring(value.length() - 4);
    }

    private String maskEmail(String value) {
        int at = value.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return value.charAt(0) + "***" + value.substring(at);
    }

    private String maskIdCard(String value) {
        if (value.length() < 10) {
            return repeat('*', value.length());
        }
        return value.substring(0, 6) + repeat('*', value.length() - 10)
                + value.substring(value.length() - 4);
    }

    private String maskName(String value) {
        if (value.length() <= 1) {
            return value;
        }
        return value.charAt(0) + repeat('*', Math.min(value.length() - 1, 4));
    }

    private String maskBankCard(String value) {
        if (value.length() <= 4) {
            return repeat('*', value.length());
        }
        return repeat('*', value.length() - 4) + value.substring(value.length() - 4);
    }

    private String maskCustom(String value, DataServiceFilterConfig.MaskRule mask) {
        String replacement = StringUtils.isBlank(mask.getReplacement()) ? "****" : mask.getReplacement();
        String pattern = StringUtils.trimToNull(mask.getPattern());
        if (pattern == null) {
            return replacement;
        }
        try {
            return Pattern.compile(pattern).matcher(value).replaceAll(replacement);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("脱敏正则表达式执行失败：" + exception.getMessage(), exception);
        }
    }

    private String repeat(char value, int count) {
        if (count <= 0) {
            return "";
        }
        StringBuilder builder = new StringBuilder(count);
        for (int index = 0; index < count; index++) {
            builder.append(value);
        }
        return builder.toString();
    }

    private DataServiceFilterConfig ensureShape(DataServiceFilterConfig config) {
        if (config.getRequest() == null) {
            config.setRequest(new ArrayList<>());
        }
        if (config.getResponse() == null) {
            config.setResponse(new DataServiceFilterConfig.ResponseFilter());
        }
        DataServiceFilterConfig.ResponseFilter response = config.getResponse();
        if (response.getIncludeFields() == null) {
            response.setIncludeFields(new ArrayList<>());
        }
        if (response.getExcludeFields() == null) {
            response.setExcludeFields(new ArrayList<>());
        }
        if (response.getMasks() == null) {
            response.setMasks(new ArrayList<>());
        }
        return config;
    }
}
