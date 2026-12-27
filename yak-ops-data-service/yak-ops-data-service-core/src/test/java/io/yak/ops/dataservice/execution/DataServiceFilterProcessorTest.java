package io.yak.ops.dataservice.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.dao.entity.DataServiceMaskPolicyPO;
import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class DataServiceFilterProcessorTest {

    private final DataServiceFilterProcessor processor = new DataServiceFilterProcessor();

    @Test
    void normalizesAndSerializesFilterConfig() {
        DataServiceFilterConfig config = new DataServiceFilterConfig();
        DataServiceFilterConfig.RequestFilterRule rule = rule(" amount ", null, " default(amount, '0') ");
        config.setRequest(new ArrayList<>(Collections.singletonList(rule)));
        DataServiceFilterConfig.ResponseFilter response = new DataServiceFilterConfig.ResponseFilter();
        response.setIncludeFields(new ArrayList<>(Arrays.asList(" id ", "name", "id")));
        response.setExcludeFields(new ArrayList<>(Collections.singletonList(" secret ")));
        DataServiceFilterConfig.MaskRule mask = new DataServiceFilterConfig.MaskRule();
        mask.setField(" code ");
        mask.setType(" custom ");
        mask.setPattern(" \\d ");
        response.setMasks(new ArrayList<>(Collections.singletonList(mask)));
        config.setResponse(response);

        DataServiceFilterConfig normalized = processor.normalize(config,
                Arrays.asList("amount", "name"));
        assertEquals("amount", normalized.getRequest().get(0).getTarget());
        assertEquals("FUNCTION", normalized.getRequest().get(0).getEngine());
        assertEquals("default(amount, '0')", normalized.getRequest().get(0).getExpression());
        assertEquals(Arrays.asList("id", "name"), normalized.getResponse().getIncludeFields());
        assertEquals(Collections.singletonList("secret"), normalized.getResponse().getExcludeFields());
        DataServiceFilterConfig.MaskRule normalizedMask = normalized.getResponse().getMasks().get(0);
        assertEquals("code", normalizedMask.getField());
        assertEquals("CUSTOM", normalizedMask.getType());
        assertEquals("\\d", normalizedMask.getPattern());
        assertEquals("****", normalizedMask.getReplacement());

        String json = processor.serialize(normalized);
        assertNotNull(json);
        DataServiceFilterConfig parsed = processor.parse(json);
        assertEquals("default(amount, '0')", parsed.getRequest().get(0).getExpression());
        assertEquals("CUSTOM", parsed.getResponse().getMasks().get(0).getType());

        assertNull(processor.serialize(processor.emptyConfig()));
        assertTrue(processor.isEmpty(processor.emptyConfig()));
        assertEquals("-", processor.describe(processor.emptyConfig()));
        assertEquals("{}", processor.parse("{}").getRequest().isEmpty() ? "{}" : "failed");
    }

    @Test
    void evaluatesBuiltInFunctionsAndSafeSpelInOrder() {
        DataServiceFilterConfig config = new DataServiceFilterConfig();
        List<String> names = Arrays.asList(
                "name", "status", "amount", "code", "rawDate", "nowText", "extra",
                "spelStatus", "spelMissing", "spelConcat", "formatted", "cleared");
        config.setRequest(new ArrayList<>(Arrays.asList(
                rule("name", "FUNCTION", "trim(upper(name))"),
                rule("status", "FUNCTION", "default(status, 'NEW')"),
                rule("amount", "FUNCTION", "default(amount, '0')"),
                rule("code", "FUNCTION", "prefix(replace(code, '1', 'X'), 'P-')"),
                rule("code", "FUNCTION", "regexReplace(code, '\\d', '*')"),
                rule("rawDate", "FUNCTION", "addDays(rawDate, 2, 'yyyy/MM/dd')"),
                rule("formatted", "FUNCTION", "formatDate(nowText, 'yyyyMMdd')"),
                rule("extra", "FUNCTION", "concat(upper(name), '-', rawDate)"),
                rule("spelStatus", "SPEL", "status == 'paid' ? 'PAID' : status"),
                rule("spelMissing", "SPEL", "missing == null ? 'DEFAULT' : missing"),
                rule("spelConcat", "SPEL", "name + '-' + status"),
                rule("cleared", "FUNCTION", "null"))));

        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("name", "  alice  ");
        parameters.put("status", "paid");
        parameters.put("amount", "");
        parameters.put("code", "123");
        parameters.put("rawDate", "2026-01-02");
        parameters.put("nowText", "2026-01-02 10:20:30");
        parameters.put("cleared", "remove-me");

        Map<String, String> result = processor.applyRequest(
                processor.normalize(config, names), parameters);

        assertEquals("ALICE", result.get("name"));
        assertEquals("paid", result.get("status"));
        assertEquals("0", result.get("amount"));
        assertEquals("P-X**", result.get("code"));
        assertEquals("2026/01/04", result.get("rawDate"));
        assertEquals("20260102", result.get("formatted"));
        assertEquals("ALICE-2026/01/04", result.get("extra"));
        assertEquals("PAID", result.get("spelStatus"));
        assertEquals("DEFAULT", result.get("spelMissing"));
        assertEquals("ALICE-paid", result.get("spelConcat"));
        assertFalse(result.containsKey("cleared"));
        assertEquals("  alice  ", parameters.get("name"));
    }

    @Test
    void evaluatesAdditionalBuiltInFunctions() {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("text", "  hello  ");
        parameters.put("value", "");
        parameters.put("date", "2026-01-02");
        DataServiceFilterConfig config = new DataServiceFilterConfig();
        List<String> names = Arrays.asList(
                "text", "value", "date", "lowered", "suffixed", "coalesced", "sub",
                "todayValue", "nowValue", "tomorrow");
        config.setRequest(new ArrayList<>(Arrays.asList(
                rule("lowered", "FUNCTION", "lower(trim(text))"),
                rule("suffixed", "FUNCTION", "suffix(text, '!')"),
                rule("coalesced", "FUNCTION", "coalesce(value, 'fallback')"),
                rule("sub", "FUNCTION", "substring(text, 2, 4)"),
                rule("todayValue", "FUNCTION", "today()"),
                rule("nowValue", "FUNCTION", "now()"),
                rule("tomorrow", "FUNCTION", "addDays(date, 1)"))));

        Map<String, String> result = processor.applyRequest(
                processor.normalize(config, names), parameters);
        assertEquals("hello", result.get("lowered"));
        assertEquals("  hello  !", result.get("suffixed"));
        assertEquals("fallback", result.get("coalesced"));
        assertEquals("he", result.get("sub"));
        assertTrue(result.get("todayValue").matches("\\d{4}-\\d{2}-\\d{2}"));
        assertTrue(result.get("nowValue").matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"));
        assertEquals("2026-01-03", result.get("tomorrow"));
    }

    @Test
    void rejectsUnsafeOrUnsupportedExpressions() {
        Map<String, String> parameters = Collections.singletonMap("name", "alice");
        assertThrows(IllegalArgumentException.class, () -> processor.applyRequest(
                singleRule("name", "SPEL", "T(java.lang.Runtime).getRuntime().exec('whoami')"),
                parameters));
        assertThrows(IllegalArgumentException.class, () -> processor.applyRequest(
                singleRule("name", "SPEL", "name.toUpperCase()"), parameters));
        assertThrows(IllegalArgumentException.class, () -> processor.applyRequest(
                singleRule("name", "FUNCTION", "unknown(name)"), parameters));
    }

    @Test
    void truncatesAndMasksResponseFieldsWithoutMutatingSource() {
        DataServiceQueryResponse response = new DataServiceQueryResponse();
        response.setColumns(new ArrayList<>(Arrays.asList(
                "id", "name", "phone", "email", "idCard", "bankCard", "code", "secret")));
        Map<String, String> types = new LinkedHashMap<>();
        for (String column : response.getColumns()) {
            types.put(column, "id".equals(column) ? "INTEGER" : "STRING");
        }
        response.setColumnTypes(types);
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("id", 1L);
        first.put("name", "张三丰");
        first.put("phone", "13812345678");
        first.put("email", "alice@example.com");
        first.put("idCard", "110101199001011234");
        first.put("bankCard", "6222021234567890");
        first.put("code", "AB123");
        first.put("secret", "top-secret");
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("id", 2L);
        second.put("name", null);
        second.put("phone", null);
        second.put("email", null);
        second.put("idCard", null);
        second.put("bankCard", null);
        second.put("code", null);
        second.put("secret", "other-secret");
        response.setRows(new ArrayList<>(Arrays.asList(first, second)));
        response.setRowCount(2);

        DataServiceFilterConfig config = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter filter = new DataServiceFilterConfig.ResponseFilter();
        filter.setIncludeFields(new ArrayList<>(Arrays.asList(
                "id", "name", "phone", "email", "idCard", "bankCard", "code")));
        filter.setMasks(new ArrayList<>(Arrays.asList(
                mask("name", "NAME", null, null),
                mask("phone", "PHONE", null, null),
                mask("email", "EMAIL", null, null),
                mask("idCard", "ID_CARD", null, null),
                mask("bankCard", "BANK_CARD", null, null),
                mask("code", "CUSTOM", "\\d+", "###"))));
        config.setResponse(filter);

        DataServiceQueryResponse filtered = processor.applyResponse(
                processor.normalize(config, Collections.<String>emptyList()), response);

        assertEquals(Arrays.asList("id", "name", "phone", "email", "idCard", "bankCard", "code"),
                filtered.getColumns());
        assertFalse(filtered.getColumnTypes().containsKey("secret"));
        assertEquals("INTEGER", filtered.getColumnTypes().get("id"));
        assertEquals(2, filtered.getRowCount());
        Map<String, Object> masked = filtered.getRows().get(0);
        assertEquals(1L, masked.get("id"));
        assertEquals("张**", masked.get("name"));
        assertEquals("138****5678", masked.get("phone"));
        assertEquals("a***@example.com", masked.get("email"));
        assertEquals("110101********1234", masked.get("idCard"));
        assertEquals("************7890", masked.get("bankCard"));
        assertEquals("AB###", masked.get("code"));
        assertFalse(masked.containsKey("secret"));
        assertNull(filtered.getRows().get(1).get("phone"));

        assertEquals("13812345678", first.get("phone"));
        assertEquals("top-secret", first.get("secret"));
        assertEquals("secret", response.getColumns().get(7));

        DataServiceFilterConfig fixed = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter fixedFilter = new DataServiceFilterConfig.ResponseFilter();
        fixedFilter.setMasks(new ArrayList<>(Collections.singletonList(
                mask("secret", "CUSTOM", null, "###"))));
        fixed.setResponse(fixedFilter);
        DataServiceQueryResponse fixedResult = processor.applyResponse(
                processor.normalize(fixed, Collections.<String>emptyList()), response);
        assertEquals("###", fixedResult.getRows().get(0).get("secret"));
    }

    @Test
    void validatesFilterConfiguration() {
        DataServiceFilterConfig.ResponseFilter responseFilter = new DataServiceFilterConfig.ResponseFilter();
        responseFilter.setIncludeFields(new ArrayList<>(Collections.singletonList("id")));
        responseFilter.setExcludeFields(new ArrayList<>(Collections.singletonList("id")));
        DataServiceFilterConfig overlapping = new DataServiceFilterConfig();
        overlapping.setResponse(responseFilter);
        IllegalArgumentException overlap = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(overlapping, Collections.singletonList("id")));
        assertTrue(overlap.getMessage().contains("不能同时出现在保留与排除列表中"));

        IllegalArgumentException missingTarget = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(singleRule("missing", "FUNCTION", "trim(missing)"),
                        Collections.singletonList("id")));
        assertTrue(missingTarget.getMessage().contains("不在 SQL 参数中"));

        IllegalArgumentException badEngine = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(singleRule("id", "GROOVY", "id"),
                        Collections.singletonList("id")));
        assertTrue(badEngine.getMessage().contains("不支持的过滤器表达式引擎"));

        IllegalArgumentException badFunction = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(singleRule("id", "FUNCTION", "unknown(id)"),
                        Collections.singletonList("id")));
        assertTrue(badFunction.getMessage().contains("不支持的函数"));

        IllegalArgumentException badArity = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(singleRule("id", "FUNCTION", "upper(id, 'x')"),
                        Collections.singletonList("id")));
        assertTrue(badArity.getMessage().contains("需要 1 个参数"));

        IllegalArgumentException badRegex = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(singleRule("id", "FUNCTION", "regexReplace(id, '[', 'x')"),
                        Collections.singletonList("id")));
        assertTrue(badRegex.getMessage().contains("正则表达式无效"));

        IllegalArgumentException longExpression = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(singleRule("id", "FUNCTION",
                        "concat(" + String.join(",", Collections.nCopies(250, "id")) + ")"),
                        Collections.singletonList("id")));
        assertTrue(longExpression.getMessage().contains("不能超过 500"));

        DataServiceFilterConfig badMaskType = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter filter = new DataServiceFilterConfig.ResponseFilter();
        filter.setMasks(new ArrayList<>(Collections.singletonList(
                mask("phone", "UNKNOWN", null, null))));
        badMaskType.setResponse(filter);
        IllegalArgumentException maskType = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(badMaskType, Collections.<String>emptyList()));
        assertTrue(maskType.getMessage().contains("不支持的脱敏类型"));

        DataServiceFilterConfig duplicateMask = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter duplicateFilter = new DataServiceFilterConfig.ResponseFilter();
        duplicateFilter.setMasks(new ArrayList<>(Arrays.asList(
                mask("phone", "PHONE", null, null),
                mask("phone", "EMAIL", null, null))));
        duplicateMask.setResponse(duplicateFilter);
        IllegalArgumentException duplicate = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(duplicateMask, Collections.<String>emptyList()));
        assertTrue(duplicate.getMessage().contains("脱敏字段重复"));

        DataServiceFilterConfig badMaskRegex = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter regexFilter = new DataServiceFilterConfig.ResponseFilter();
        regexFilter.setMasks(new ArrayList<>(Collections.singletonList(
                mask("phone", "CUSTOM", "[", "*"))));
        badMaskRegex.setResponse(regexFilter);
        IllegalArgumentException maskRegex = assertThrows(IllegalArgumentException.class,
                () -> processor.normalize(badMaskRegex, Collections.<String>emptyList()));
        assertTrue(maskRegex.getMessage().contains("脱敏正则表达式无效"));
    }

    @Test
    void appliesReusableMaskPolicyByIdAndFailsClosedWhenUnavailable() {
        DataServiceQueryResponse response = new DataServiceQueryResponse();
        response.setColumns(new ArrayList<>(Arrays.asList("id", "name")));
        Map<String, String> types = new LinkedHashMap<>();
        types.put("id", "INTEGER");
        types.put("name", "STRING");
        response.setColumnTypes(types);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 1L);
        row.put("name", "张三丰");
        response.setRows(new ArrayList<>(Collections.singletonList(row)));
        response.setRowCount(1);

        DataServiceFilterConfig config = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter filter = new DataServiceFilterConfig.ResponseFilter();
        DataServiceFilterConfig.MaskRule mask = new DataServiceFilterConfig.MaskRule();
        mask.setField("name");
        mask.setPolicyId(7L);
        filter.setMasks(new ArrayList<>(Collections.singletonList(mask)));
        config.setResponse(filter);
        DataServiceFilterConfig normalized = processor.normalize(
                config, Collections.<String>emptyList());
        assertEquals(7L, normalized.getResponse().getMasks().get(0).getPolicyId());
        assertNull(normalized.getResponse().getMasks().get(0).getType());

        DataServiceMaskPolicyPO policy = new DataServiceMaskPolicyPO();
        policy.setId(7L);
        policy.setName("姓名");
        policy.setMaskType("NAME");
        policy.setEnabled(true);
        DataServiceQueryResponse masked = processor.applyResponse(
                normalized, response, Collections.singletonMap(7L, policy));
        assertEquals("张**", masked.getRows().get(0).get("name"));
        assertEquals("张三丰", row.get("name"));

        assertThrows(IllegalStateException.class,
                () -> processor.applyResponse(normalized, response, Collections.emptyMap()));
        policy.setEnabled(false);
        assertThrows(IllegalStateException.class,
                () -> processor.applyResponse(normalized, response,
                        Collections.singletonMap(7L, policy)));

        policy.setEnabled(true);
        policy.setMaskType("CUSTOM");
        policy.setPattern("\\d+");
        policy.setReplacement("###");
        DataServiceQueryResponse customConfig = new DataServiceQueryResponse();
        customConfig.setColumns(new ArrayList<>(Collections.singletonList("code")));
        customConfig.setColumnTypes(new LinkedHashMap<>(Collections.singletonMap("code", "STRING")));
        Map<String, Object> codeRow = new LinkedHashMap<>();
        codeRow.put("code", "AB123");
        customConfig.setRows(new ArrayList<>(Collections.singletonList(codeRow)));
        customConfig.setRowCount(1);
        DataServiceFilterConfig codeFilters = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter codeResponse =
                new DataServiceFilterConfig.ResponseFilter();
        DataServiceFilterConfig.MaskRule codeMask = new DataServiceFilterConfig.MaskRule();
        codeMask.setField("code");
        codeMask.setPolicyId(7L);
        codeResponse.setMasks(new ArrayList<>(Collections.singletonList(codeMask)));
        codeFilters.setResponse(codeResponse);
        DataServiceQueryResponse codeMasked = processor.applyResponse(
                processor.normalize(codeFilters, Collections.<String>emptyList()),
                customConfig, Collections.singletonMap(7L, policy));
        assertEquals("AB###", codeMasked.getRows().get(0).get("code"));
    }

    private DataServiceFilterConfig singleRule(String target, String engine, String expression) {
        DataServiceFilterConfig config = new DataServiceFilterConfig();
        config.setRequest(new ArrayList<>(Collections.singletonList(rule(target, engine, expression))));
        return config;
    }

    private DataServiceFilterConfig.RequestFilterRule rule(String target, String engine,
                                                          String expression) {
        DataServiceFilterConfig.RequestFilterRule rule = new DataServiceFilterConfig.RequestFilterRule();
        rule.setTarget(target);
        rule.setEngine(engine);
        rule.setExpression(expression);
        return rule;
    }

    private DataServiceFilterConfig.MaskRule mask(String field, String type, String pattern,
                                                 String replacement) {
        DataServiceFilterConfig.MaskRule mask = new DataServiceFilterConfig.MaskRule();
        mask.setField(field);
        mask.setType(type);
        mask.setPattern(pattern);
        mask.setReplacement(replacement);
        return mask;
    }
}
