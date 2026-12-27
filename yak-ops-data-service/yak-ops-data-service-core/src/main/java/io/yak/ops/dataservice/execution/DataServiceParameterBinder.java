package io.yak.ops.dataservice.execution;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceDocumentationPO;
import io.yak.ops.dao.repository.dataservice.DataServiceDocumentationDao;
import io.yak.ops.dataservice.api.dto.ParameterDoc;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import lombok.RequiredArgsConstructor;

/** Applies request parameter contracts (types, defaults, operators) before SQL binding. */
@Component
@RequiredArgsConstructor
public class DataServiceParameterBinder {

    public static final String OPERATOR_EQ = "EQ";
    public static final String OPERATOR_NE = "NE";
    public static final String OPERATOR_GT = "GT";
    public static final String OPERATOR_GE = "GE";
    public static final String OPERATOR_LT = "LT";
    public static final String OPERATOR_LE = "LE";
    public static final String OPERATOR_LIKE = "LIKE";
    public static final String OPERATOR_IN = "IN";

    public static final String LOCATION_QUERY = "QUERY";
    public static final String LOCATION_BODY = "BODY";

    public static final Set<String> OPERATORS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            OPERATOR_EQ, OPERATOR_NE, OPERATOR_GT, OPERATOR_GE,
            OPERATOR_LT, OPERATOR_LE, OPERATOR_LIKE, OPERATOR_IN)));
    public static final Set<String> LOCATIONS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            LOCATION_QUERY, LOCATION_BODY)));

    private static final Logger LOG = LoggerFactory.getLogger(DataServiceParameterBinder.class);
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATETIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final DataServiceSqlCompiler sqlCompiler;
    private final DataServiceDocumentationDao documentationDao;

    public Map<String, Object> resolve(DataServiceApiPO definition, Map<String, String> parameters) {
        List<String> names = sqlCompiler.parameterNames(definition.getSqlText());
        Map<String, ParameterDoc> contracts = contractByApiId(definition.getId());
        Map<String, String> input = parameters == null
                ? Collections.<String, String>emptyMap() : parameters;
        boolean dynamic = DataServiceDynamicSqlRenderer.isDynamic(definition.getSqlText());
        Map<String, Object> resolved = new LinkedHashMap<>();
        for (String name : names) {
            ParameterDoc contract = contracts.get(name);
            String raw = input.get(name);
            if (StringUtils.isEmpty(raw)) {
                String defaultValue = contract == null ? null : contract.getDefaultValue();
                if (StringUtils.isNotEmpty(defaultValue)) {
                    raw = defaultValue;
                } else if (dynamic
                        ? (contract != null && Boolean.TRUE.equals(contract.getRequired()))
                        : (contract == null || !Boolean.FALSE.equals(contract.getRequired()))) {
                    throw new IllegalArgumentException("缺少请求参数：" + name);
                } else {
                    resolved.put(name, null);
                    continue;
                }
            }
            resolved.put(name, convertValue(name, contract, raw));
        }
        return resolved;
    }

    /** Converts one raw input value according to the contract; also used to validate saved defaults. */
    public static Object convertValue(String name, ParameterDoc contract, String raw) {
        if (raw == null) {
            return null;
        }
        String type = contract == null || StringUtils.isBlank(contract.getType())
                ? "STRING" : contract.getType().trim().toUpperCase(Locale.ROOT);
        String operator = contract == null || StringUtils.isBlank(contract.getOperator())
                ? OPERATOR_EQ : contract.getOperator().trim().toUpperCase(Locale.ROOT);
        if (OPERATOR_IN.equals(operator)) {
            List<Object> values = new ArrayList<>();
            for (String part : StringUtils.split(raw, ',')) {
                String item = part.trim();
                if (item.isEmpty()) {
                    continue;
                }
                values.add(scalar(name, type, item));
            }
            if (values.isEmpty()) {
                throw new IllegalArgumentException("参数 " + name + " 的 IN 取值不能为空");
            }
            return values;
        }
        if (OPERATOR_LIKE.equals(operator)) {
            return "%" + raw + "%";
        }
        return scalar(name, type, raw.trim());
    }

    private static Object scalar(String name, String type, String raw) {
        try {
            if ("INTEGER".equals(type)) {
                return Long.valueOf(raw);
            }
            if ("NUMBER".equals(type)) {
                return new BigDecimal(raw);
            }
            if ("BOOLEAN".equals(type)) {
                if ("true".equalsIgnoreCase(raw) || "1".equals(raw)) {
                    return Boolean.TRUE;
                }
                if ("false".equalsIgnoreCase(raw) || "0".equals(raw)) {
                    return Boolean.FALSE;
                }
                throw new IllegalArgumentException("参数 " + name + " 必须是 true/false 或 1/0");
            }
            if ("DATE".equals(type)) {
                return Date.valueOf(LocalDate.parse(raw, DATE_FORMAT));
            }
            if ("DATETIME".equals(type)) {
                String normalized = raw.contains("T") ? raw.replace('T', ' ') : raw;
                if (normalized.endsWith("Z") || normalized.indexOf('+') > 0) {
                    normalized = normalized.substring(0, Math.min(normalized.length(), 19));
                }
                if (normalized.length() > 19) {
                    normalized = normalized.substring(0, 19);
                }
                return Timestamp.valueOf(LocalDateTime.parse(normalized, DATETIME_FORMAT));
            }
            return raw;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("参数 " + name + " 必须是数字");
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("参数 " + name + " 的日期格式不正确");
        }
    }

    private Map<String, ParameterDoc> contractByApiId(long apiId) {
        DataServiceDocumentationPO stored = documentationDao.queryByApiId(apiId);
        if (stored == null || StringUtils.isBlank(stored.getParameterSchemaJson())) {
            return Collections.emptyMap();
        }
        try {
            List<ParameterDoc> list = JSONUtils.toList(stored.getParameterSchemaJson(), ParameterDoc.class);
            if (list == null || list.isEmpty()) {
                return Collections.emptyMap();
            }
            Map<String, ParameterDoc> result = new LinkedHashMap<>();
            for (ParameterDoc item : list) {
                if (item != null && StringUtils.isNotBlank(item.getName())) {
                    result.put(item.getName().trim(), item);
                }
            }
            return result;
        } catch (RuntimeException exception) {
            LOG.warn("Invalid data service parameter contract ignored: apiId={}, cause={}",
                    apiId, exception.getMessage());
            return Collections.emptyMap();
        }
    }
}
