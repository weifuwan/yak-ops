package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceDocumentationPO;
import io.yak.ops.dao.entity.DataServiceMaskPolicyPO;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceDocumentationDao;
import io.yak.ops.dao.repository.dataservice.DataServiceMaskPolicyDao;
import io.yak.ops.dataservice.api.dto.DataServiceDocumentationRequest;
import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.dto.ParameterDoc;
import io.yak.ops.dataservice.api.dto.ResponseFieldDoc;
import io.yak.ops.dataservice.api.vo.DataServiceDocumentationVO;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.execution.DataServiceDynamicSqlRenderer;
import io.yak.ops.dataservice.execution.DataServiceFilterProcessor;
import io.yak.ops.dataservice.execution.DataServiceParameterBinder;
import io.yak.ops.dataservice.execution.DataServiceSqlCompiler;
import io.yak.ops.dataservice.service.DataServiceDocumentationService;

import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataServiceDocumentationServiceImpl extends BaseServiceImpl
        implements
            DataServiceDocumentationService {

    private static final Set<String> PARAMETER_TYPES = new HashSet<>(Arrays.asList(
            "STRING", "INTEGER", "NUMBER", "BOOLEAN", "DATE", "DATETIME"));
    private static final Set<String> RESPONSE_TYPES = new HashSet<>(Arrays.asList(
            "STRING", "INTEGER", "NUMBER", "BOOLEAN", "DATE", "DATETIME", "OBJECT"));
    private static final Set<String> PAGINATION_NAMES = new HashSet<>(Arrays.asList(
            "pageNum", "pageSize", "returnTotalNum"));

    private final DataServiceApiDao apiDao;
    private final DataServiceDocumentationDao documentationDao;
    private final DataServiceSqlCompiler sqlCompiler;
    private final DataServiceFilterProcessor filterProcessor;
    private final DataServiceMaskPolicyDao maskPolicyDao;

    @Override
    public DataServiceDocumentationVO get(long projectCode, long apiId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        DataServiceDocumentationPO stored = documentationDao.queryByApiId(apiId);
        List<ParameterDoc> current = currentParameters(api);
        List<ParameterDoc> parameters = mergeParameters(current, stored == null
                ? Collections.<ParameterDoc>emptyList()
                : storedParameters(stored));
        DataServiceDocumentationVO vo = new DataServiceDocumentationVO();
        vo.setApiId(api.getId());
        vo.setName(api.getName());
        vo.setRuntimePath(runtimePath(api.getPath()));
        vo.setAuthMode(api.getAuthMode());
        vo.setDescription(api.getDescription());
        vo.setDocumented(stored != null);
        vo.setSchemaStale(stored != null && StringUtils.isNotBlank(stored.getSqlHash())
                && !stored.getSqlHash().equals(sqlHash(api.getSqlText())));
        vo.setParameters(parameters);
        vo.setResponseFields(stored == null ? new ArrayList<>() : storedResponseFields(stored));
        vo.setFilterConfig(filterProcessor.parseOrEmpty(api.getFilterConfigJson()));
        vo.setUpdateTime(stored == null ? null : stored.getUpdateTime());
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceDocumentationVO save(long projectCode, long apiId,
                                           DataServiceDocumentationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("API 文档配置不能为空");
        }
        DataServiceApiPO api = requireApi(projectCode, apiId);
        List<ParameterDoc> current = currentParameters(api);
        List<ParameterDoc> parameters = normalizeParameters(current, request.getParameters());
        List<ResponseFieldDoc> responseFields = normalizeResponseFields(request.getResponseFields());
        persist(apiId, api, parameters, responseFields);
        return get(projectCode, apiId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceDocumentationVO syncResponseFields(long projectCode, long apiId,
                                                         List<String> columns,
                                                         Map<String, String> columnTypes) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        DataServiceDocumentationPO stored = documentationDao.queryByApiId(apiId);
        List<ParameterDoc> current = currentParameters(api);
        List<ParameterDoc> parameters = mergeParameters(current, stored == null
                ? Collections.<ParameterDoc>emptyList()
                : storedParameters(stored));
        Map<String, ResponseFieldDoc> previous = new LinkedHashMap<>();
        if (stored != null) {
            for (ResponseFieldDoc field : storedResponseFields(stored)) {
                if (field != null && StringUtils.isNotBlank(field.getName())) {
                    previous.put(field.getName().trim(), field);
                }
            }
        }
        List<ResponseFieldDoc> responseFields = new ArrayList<>();
        if (columns != null) {
            Set<String> seen = new LinkedHashSet<>();
            for (String column : columns) {
                if (StringUtils.isBlank(column) || !seen.add(column.trim())) {
                    continue;
                }
                String name = column.trim();
                ResponseFieldDoc old = previous.get(name);
                String detected = columnTypes == null ? null : columnTypes.get(column);
                String type = detected != null && RESPONSE_TYPES.contains(detected)
                        ? detected
                        : (old != null && RESPONSE_TYPES.contains(old.getType())
                                ? old.getType()
                                : "STRING");
                responseFields.add(new ResponseFieldDoc(
                        name,
                        type,
                        old != null && Boolean.TRUE.equals(old.getNullable()),
                        old == null ? null : old.getDescription(),
                        old == null ? null : old.getExample()));
            }
        }
        persist(apiId, api, parameters, responseFields);
        return get(projectCode, apiId);
    }

    @Override
    public Map<String, Object> openApi(long projectCode, long apiId) {
        DataServiceDocumentationVO doc = get(projectCode, apiId);
        DataServiceFilterConfig filterConfig = doc.getFilterConfig() == null
                ? new DataServiceFilterConfig()
                : doc.getFilterConfig();
        Map<String, DataServiceFilterConfig.RequestFilterRule> requestRules = new LinkedHashMap<>();
        if (filterConfig.getRequest() != null) {
            for (DataServiceFilterConfig.RequestFilterRule rule : filterConfig.getRequest()) {
                if (rule != null && StringUtils.isNotBlank(rule.getTarget())) {
                    requestRules.put(rule.getTarget().trim(), rule);
                }
            }
        }
        Map<String, DataServiceFilterConfig.MaskRule> maskRules = new LinkedHashMap<>();
        if (filterConfig.getResponse() != null && filterConfig.getResponse().getMasks() != null) {
            for (DataServiceFilterConfig.MaskRule rule : filterConfig.getResponse().getMasks()) {
                if (rule != null && StringUtils.isNotBlank(rule.getField())) {
                    maskRules.put(rule.getField().trim(), rule);
                }
            }
        }
        Map<Long, DataServiceMaskPolicyPO> maskPolicies = loadMaskPolicies(projectCode, maskRules.values());
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("openapi", "3.0.3");
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("title", doc.getName());
        info.put("version", "1.0.0");
        info.put("description", StringUtils.isNotBlank(doc.getDescription())
                ? doc.getDescription()
                : "Yak Ops Data Service");
        root.put("info", info);
        root.put("x-yak-documented", doc.isDocumented());
        root.put("x-yak-schema-stale", doc.isSchemaStale());

        List<Map<String, Object>> parameters = new ArrayList<>();
        Map<String, Object> bodyProperties = new LinkedHashMap<>();
        List<String> bodyRequired = new ArrayList<>();
        for (ParameterDoc parameter : doc.getParameters()) {
            Map<String, Object> parameterSchema = schema(parameter.getType(), false);
            if (StringUtils.isNotBlank(parameter.getDefaultValue())) {
                parameterSchema.put("default", parameter.getDefaultValue());
            }
            if (StringUtils.isNotBlank(parameter.getOperator())) {
                parameterSchema.put("x-yak-operator", parameter.getOperator());
            }
            if (StringUtils.isNotBlank(parameter.getDescription())) {
                parameterSchema.put("description", parameter.getDescription());
            }
            if (StringUtils.isNotBlank(parameter.getExample())) {
                parameterSchema.put("example", parameter.getExample());
            }
            DataServiceFilterConfig.RequestFilterRule transform = requestRules.get(parameter.getName());
            if (transform != null) {
                parameterSchema.put("x-yak-transform", transform.getExpression());
                if (StringUtils.isNotBlank(transform.getEngine())) {
                    parameterSchema.put("x-yak-transform-engine", transform.getEngine());
                }
            }
            boolean body = DataServiceParameterBinder.LOCATION_BODY.equalsIgnoreCase(parameter.getLocation());
            if (body) {
                bodyProperties.put(parameter.getName(), parameterSchema);
                if (Boolean.TRUE.equals(parameter.getRequired())) {
                    bodyRequired.add(parameter.getName());
                }
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", parameter.getName());
            item.put("in", "query");
            item.put("required", Boolean.TRUE.equals(parameter.getRequired()));
            if (StringUtils.isNotBlank(parameter.getDescription())) {
                item.put("description", parameter.getDescription());
            }
            item.put("schema", parameterSchema);
            if (StringUtils.isNotBlank(parameter.getExample())) {
                item.put("example", parameter.getExample());
            }
            parameters.add(item);
        }
        Map<String, Object> operation = new LinkedHashMap<>();
        operation.put("summary", doc.getName());
        operation.put("operationId", "dataService_" + doc.getApiId());
        operation.put("x-yak-schema-stale", doc.isSchemaStale());
        if (StringUtils.isNotBlank(doc.getDescription())) {
            operation.put("description", doc.getDescription());
        }
        if (!requestRules.isEmpty()) {
            List<Map<String, Object>> transforms = new ArrayList<>();
            for (DataServiceFilterConfig.RequestFilterRule rule : requestRules.values()) {
                Map<String, Object> transform = new LinkedHashMap<>();
                transform.put("target", rule.getTarget());
                transform.put("engine", rule.getEngine());
                transform.put("expression", rule.getExpression());
                transforms.add(transform);
            }
            operation.put("x-yak-request-transforms", transforms);
        }
        if (filterConfig.getResponse() != null) {
            List<String> excludeFields = filterConfig.getResponse().getExcludeFields() == null
                    ? Collections.<String>emptyList()
                    : filterConfig.getResponse().getExcludeFields();
            if (!excludeFields.isEmpty()) {
                operation.put("x-yak-response-exclude-fields", excludeFields);
            }
        }
        if (!maskRules.isEmpty()) {
            List<Map<String, Object>> masks = new ArrayList<>();
            for (DataServiceFilterConfig.MaskRule rule : maskRules.values()) {
                Map<String, Object> mask = new LinkedHashMap<>();
                mask.put("field", rule.getField());
                DataServiceMaskPolicyPO policy = rule.getPolicyId() == null
                        ? null
                        : maskPolicies.get(rule.getPolicyId());
                String maskType = policy != null ? policy.getMaskType() : rule.getType();
                mask.put("maskType", maskType);
                mask.put("policy", maskLabel(rule, maskPolicies));
                masks.add(mask);
            }
            operation.put("x-yak-response-masks", masks);
        }
        operation.put("parameters", parameters);
        if (!bodyProperties.isEmpty()) {
            Map<String, Object> bodySchema = new LinkedHashMap<>();
            bodySchema.put("type", "object");
            bodySchema.put("properties", bodyProperties);
            if (!bodyRequired.isEmpty()) {
                bodySchema.put("required", bodyRequired);
            }
            Map<String, Object> media = new LinkedHashMap<>();
            media.put("schema", bodySchema);
            Map<String, Object> content = new LinkedHashMap<>();
            content.put("application/json", media);
            Map<String, Object> requestBody = new LinkedHashMap<>();
            requestBody.put("required", true);
            requestBody.put("content", content);
            operation.put("requestBody", requestBody);
        }
        if ("API_KEY".equalsIgnoreCase(doc.getAuthMode())) {
            operation.put("security", Collections.singletonList(
                    Collections.singletonMap("ApiKeyAuth", Collections.emptyList())));
        }
        operation.put("responses", responses(doc.isSchemaStale()
                ? Collections.<ResponseFieldDoc>emptyList()
                : doc.getResponseFields(),
                maskRules, maskPolicies));
        root.put("paths", Collections.singletonMap(doc.getRuntimePath(),
                Collections.singletonMap("get", operation)));
        if ("API_KEY".equalsIgnoreCase(doc.getAuthMode())) {
            Map<String, Object> scheme = new LinkedHashMap<>();
            scheme.put("type", "apiKey");
            scheme.put("in", "header");
            scheme.put("name", "X-API-Key");
            root.put("components", Collections.singletonMap("securitySchemes",
                    Collections.singletonMap("ApiKeyAuth", scheme)));
        }
        return root;
    }

    @Override
    public void deleteForApi(long apiId) {
        documentationDao.deleteByApiId(apiId);
    }

    private void persist(long apiId, DataServiceApiPO api, List<ParameterDoc> parameters,
                         List<ResponseFieldDoc> responseFields) {
        DataServiceDocumentationPO po = new DataServiceDocumentationPO();
        po.setApiId(apiId);
        po.setSqlHash(sqlHash(api.getSqlText()));
        po.setParameterSchemaJson(JSONUtils.toJsonString(parameters));
        po.setResponseSchemaJson(JSONUtils.toJsonString(responseFields));
        po.setUpdateTime(new Date());
        if (documentationDao.queryByApiId(apiId) == null) {
            documentationDao.insert(po);
        } else {
            documentationDao.updateById(po);
        }
    }

    private DataServiceApiPO requireApi(long projectCode, long apiId) {
        DataServiceApiPO api = apiDao.queryByIdAndProject(apiId, projectCode);
        if (api == null) {
            throw new DataServiceNotFoundException("数据服务不存在：" + apiId);
        }
        return api;
    }

    private List<ParameterDoc> currentParameters(DataServiceApiPO api) {
        List<String> sqlNames = sqlCompiler.parameterNames(api.getSqlText());
        if (Boolean.TRUE.equals(api.getPaginationEnabled())) {
            for (String name : sqlNames) {
                if (PAGINATION_NAMES.contains(name)) {
                    throw new IllegalArgumentException("开启分页时 SQL 参数不能使用系统分页参数名：" + name);
                }
            }
        }
        boolean dynamic = DataServiceDynamicSqlRenderer.isDynamic(api.getSqlText());
        List<ParameterDoc> result = new ArrayList<>();
        for (String name : sqlNames) {
            result.add(new ParameterDoc(name, "STRING", !dynamic, null,
                    DataServiceParameterBinder.OPERATOR_EQ, DataServiceParameterBinder.LOCATION_QUERY,
                    null, null));
        }
        if (Boolean.TRUE.equals(api.getPaginationEnabled())) {
            result.add(new ParameterDoc("returnTotalNum", "BOOLEAN", false, "true",
                    DataServiceParameterBinder.OPERATOR_EQ, DataServiceParameterBinder.LOCATION_QUERY,
                    "是否返回分页总数，默认 true", "true"));
            result.add(new ParameterDoc("pageNum", "INTEGER", false, "1",
                    DataServiceParameterBinder.OPERATOR_EQ, DataServiceParameterBinder.LOCATION_QUERY,
                    "页码，从 1 开始，默认 1", "1"));
            result.add(new ParameterDoc("pageSize", "INTEGER", false, "20",
                    DataServiceParameterBinder.OPERATOR_EQ, DataServiceParameterBinder.LOCATION_QUERY,
                    "每页条数，默认 20，不超过服务最大行数", "20"));
        }
        return result;
    }

    private List<ParameterDoc> mergeParameters(List<ParameterDoc> current, List<ParameterDoc> saved) {
        Map<String, ParameterDoc> savedByName = new LinkedHashMap<>();
        for (ParameterDoc item : saved) {
            if (item != null && StringUtils.isNotBlank(item.getName())) {
                savedByName.put(item.getName().trim(), item);
            }
        }
        List<ParameterDoc> result = new ArrayList<>(current.size());
        for (ParameterDoc canonical : current) {
            ParameterDoc item = savedByName.get(canonical.getName());
            if (item == null) {
                result.add(canonical);
                continue;
            }
            boolean pagination = PAGINATION_NAMES.contains(canonical.getName());
            String type = pagination
                    ? canonical.getType()
                    : normalizeType(item.getType(), PARAMETER_TYPES, "STRING");
            String operator = pagination
                    ? canonical.getOperator()
                    : normalizeOperator(firstText(item.getOperator(), canonical.getOperator()));
            String location = pagination
                    ? canonical.getLocation()
                    : normalizeLocation(firstText(item.getLocation(), canonical.getLocation()));
            result.add(new ParameterDoc(
                    canonical.getName(),
                    type,
                    pagination ? canonical.getRequired()
                            : (item.getRequired() == null
                                    ? canonical.getRequired()
                                    : item.getRequired()),
                    pagination ? canonical.getDefaultValue() : trim(item.getDefaultValue(), 500),
                    operator,
                    location,
                    firstText(trim(item.getDescription(), 500), canonical.getDescription()),
                    firstText(trim(item.getExample(), 500), canonical.getExample())));
        }
        return result;
    }

    private List<ParameterDoc> normalizeParameters(List<ParameterDoc> current, List<ParameterDoc> input) {
        Map<String, ParameterDoc> canonicalByName = new LinkedHashMap<>();
        for (ParameterDoc parameter : current) {
            canonicalByName.put(parameter.getName(), parameter);
        }
        List<ParameterDoc> supplied = input == null ? Collections.<ParameterDoc>emptyList() : input;
        Set<String> seen = new LinkedHashSet<>();
        Map<String, ParameterDoc> byName = new LinkedHashMap<>();
        for (ParameterDoc parameter : supplied) {
            if (parameter == null || StringUtils.isBlank(parameter.getName())) {
                throw new IllegalArgumentException("参数名称不能为空");
            }
            String name = parameter.getName().trim();
            ParameterDoc canonical = canonicalByName.get(name);
            if (canonical == null) {
                throw new IllegalArgumentException("SQL 中不存在参数：" + name);
            }
            if (!seen.add(name)) {
                throw new IllegalArgumentException("参数文档重复：" + name);
            }
            boolean pagination = PAGINATION_NAMES.contains(name);
            String type = pagination
                    ? canonical.getType()
                    : normalizeType(parameter.getType(), PARAMETER_TYPES, "STRING");
            String operator = pagination
                    ? canonical.getOperator()
                    : normalizeOperator(firstText(parameter.getOperator(), canonical.getOperator()));
            String location = pagination
                    ? canonical.getLocation()
                    : normalizeLocation(firstText(parameter.getLocation(), canonical.getLocation()));
            String defaultValue = pagination
                    ? canonical.getDefaultValue()
                    : trim(parameter.getDefaultValue(), 500);
            if (DataServiceParameterBinder.OPERATOR_LIKE.equals(operator) && !"STRING".equals(type)) {
                throw new IllegalArgumentException("LIKE 操作符仅支持 STRING 类型参数：" + name);
            }
            Boolean required = pagination ? canonical.getRequired()
                    : (parameter.getRequired() == null ? canonical.getRequired() : parameter.getRequired());
            ParameterDoc normalized = new ParameterDoc(
                    name,
                    type,
                    required,
                    defaultValue,
                    operator,
                    location,
                    firstText(trim(parameter.getDescription(), 500), canonical.getDescription()),
                    firstText(trim(parameter.getExample(), 500), canonical.getExample()));
            if (StringUtils.isNotBlank(defaultValue)) {
                DataServiceParameterBinder.convertValue(name, normalized, defaultValue);
            }
            byName.put(name, normalized);
        }
        List<ParameterDoc> result = new ArrayList<>(current.size());
        for (ParameterDoc canonical : current) {
            result.add(byName.getOrDefault(canonical.getName(), canonical));
        }
        return result;
    }

    private List<ResponseFieldDoc> normalizeResponseFields(List<ResponseFieldDoc> input) {
        List<ResponseFieldDoc> supplied = input == null ? Collections.<ResponseFieldDoc>emptyList() : input;
        if (supplied.size() > 200) {
            throw new IllegalArgumentException("响应字段不能超过 200 个");
        }
        Set<String> seen = new LinkedHashSet<>();
        List<ResponseFieldDoc> result = new ArrayList<>(supplied.size());
        for (ResponseFieldDoc field : supplied) {
            if (field == null || StringUtils.isBlank(field.getName())) {
                throw new IllegalArgumentException("响应字段名称不能为空");
            }
            String name = field.getName().trim();
            if (!seen.add(name)) {
                throw new IllegalArgumentException("响应字段重复：" + name);
            }
            result.add(new ResponseFieldDoc(
                    name,
                    normalizeType(field.getType(), RESPONSE_TYPES, "STRING"),
                    Boolean.TRUE.equals(field.getNullable()),
                    trim(field.getDescription(), 500),
                    trim(field.getExample(), 500)));
        }
        return result;
    }

    private List<ParameterDoc> storedParameters(DataServiceDocumentationPO stored) {
        if (StringUtils.isBlank(stored.getParameterSchemaJson())) {
            return Collections.emptyList();
        }
        List<ParameterDoc> list = JSONUtils.toList(stored.getParameterSchemaJson(), ParameterDoc.class);
        return list == null ? Collections.<ParameterDoc>emptyList() : list;
    }

    private List<ResponseFieldDoc> storedResponseFields(DataServiceDocumentationPO stored) {
        if (StringUtils.isBlank(stored.getResponseSchemaJson())) {
            return new ArrayList<>();
        }
        List<ResponseFieldDoc> list = JSONUtils.toList(stored.getResponseSchemaJson(), ResponseFieldDoc.class);
        return list == null ? new ArrayList<>() : list;
    }

    private String normalizeType(String type, Set<String> allowed, String fallback) {
        String normalized = StringUtils.isBlank(type) ? fallback : type.trim().toUpperCase();
        if (!allowed.contains(normalized)) {
            throw new IllegalArgumentException("不支持的 Schema 类型：" + normalized);
        }
        return normalized;
    }

    private String normalizeOperator(String operator) {
        String normalized = StringUtils.isBlank(operator)
                ? DataServiceParameterBinder.OPERATOR_EQ
                : operator.trim().toUpperCase(Locale.ROOT);
        if (!DataServiceParameterBinder.OPERATORS.contains(normalized)) {
            throw new IllegalArgumentException("不支持的参数操作符：" + normalized);
        }
        return normalized;
    }

    private String normalizeLocation(String location) {
        String normalized = StringUtils.isBlank(location)
                ? DataServiceParameterBinder.LOCATION_QUERY
                : location.trim().toUpperCase(Locale.ROOT);
        if (!DataServiceParameterBinder.LOCATIONS.contains(normalized)) {
            throw new IllegalArgumentException("不支持的参数位置：" + normalized);
        }
        return normalized;
    }

    private String firstText(String preferred, String fallback) {
        return StringUtils.isNotBlank(preferred) ? preferred : fallback;
    }

    private String trim(String value, int maxLength) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        String result = value.trim();
        return result.length() <= maxLength ? result : result.substring(0, maxLength);
    }

    private Map<String, Object> responses(List<ResponseFieldDoc> fields,
                                          Map<String, DataServiceFilterConfig.MaskRule> maskRules,
                                          Map<Long, DataServiceMaskPolicyPO> maskPolicies) {
        Map<String, Object> rowProperties = new LinkedHashMap<>();
        for (ResponseFieldDoc field : fields) {
            Map<String, Object> fieldSchema = schema(field.getType(), Boolean.TRUE.equals(field.getNullable()));
            DataServiceFilterConfig.MaskRule mask = maskRules.get(field.getName());
            if (mask != null) {
                String label = maskLabel(mask, maskPolicies);
                DataServiceMaskPolicyPO policy = mask.getPolicyId() == null
                        ? null
                        : maskPolicies.get(mask.getPolicyId());
                String maskType = policy != null ? policy.getMaskType() : mask.getType();
                fieldSchema.put("x-yak-masked", true);
                fieldSchema.put("x-yak-mask-policy", label);
                if (StringUtils.isNotBlank(maskType)) {
                    fieldSchema.put("x-yak-mask-type", maskType);
                }
                String description = field.getDescription();
                fieldSchema.put("description", StringUtils.isBlank(description)
                        ? "脱敏：" + label
                        : description + "（脱敏：" + label + "）");
            } else if (StringUtils.isNotBlank(field.getDescription())) {
                fieldSchema.put("description", field.getDescription());
            }
            if (StringUtils.isNotBlank(field.getExample())) {
                fieldSchema.put("example", field.getExample());
            }
            rowProperties.put(field.getName(), fieldSchema);
        }
        Map<String, Object> dataProperties = new LinkedHashMap<>();
        Map<String, Object> columnsSchema = new LinkedHashMap<>();
        columnsSchema.put("type", "array");
        columnsSchema.put("items", Collections.singletonMap("type", "string"));
        dataProperties.put("columns", columnsSchema);
        Map<String, Object> rowsSchema = new LinkedHashMap<>();
        rowsSchema.put("type", "array");
        Map<String, Object> rowSchema = new LinkedHashMap<>();
        rowSchema.put("type", "object");
        rowSchema.put("properties", rowProperties);
        rowSchema.put("additionalProperties", true);
        rowsSchema.put("items", rowSchema);
        dataProperties.put("rows", rowsSchema);
        dataProperties.put("truncated", Collections.singletonMap("type", "boolean"));
        Map<String, Object> rowCount = new LinkedHashMap<>();
        rowCount.put("type", "integer");
        rowCount.put("format", "int32");
        dataProperties.put("rowCount", rowCount);
        Map<String, Object> durationMs = new LinkedHashMap<>();
        durationMs.put("type", "integer");
        durationMs.put("format", "int64");
        dataProperties.put("durationMs", durationMs);
        dataProperties.put("totalNum", Collections.singletonMap("type", "integer"));
        dataProperties.put("totalNumCapped", Collections.singletonMap("type", "boolean"));
        dataProperties.put("pageNum", Collections.singletonMap("type", "integer"));
        dataProperties.put("pageSize", Collections.singletonMap("type", "integer"));
        Map<String, Object> dataSchema = new LinkedHashMap<>();
        dataSchema.put("type", "object");
        dataSchema.put("properties", dataProperties);
        Map<String, Object> codeSchema = new LinkedHashMap<>();
        codeSchema.put("type", "integer");
        codeSchema.put("format", "int32");
        Map<String, Object> envelopeProperties = new LinkedHashMap<>();
        envelopeProperties.put("code", codeSchema);
        envelopeProperties.put("data", dataSchema);
        envelopeProperties.put("msg", Collections.singletonMap("type", "string"));
        envelopeProperties.put("message", Collections.singletonMap("type", "string"));
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("type", "object");
        envelope.put("properties", envelopeProperties);
        Map<String, Object> content = new LinkedHashMap<>();
        Map<String, Object> media = new LinkedHashMap<>();
        media.put("schema", envelope);
        content.put("application/json", media);
        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("description", "Success");
        ok.put("content", content);
        Map<String, Object> responses = new LinkedHashMap<>();
        responses.put("200", ok);
        responses.put("401", Collections.singletonMap("description", "Missing or invalid API Key"));
        responses.put("403", Collections.singletonMap("description", "Source IP rejected by IP access policy"));
        responses.put("429", Collections.singletonMap("description", "Rate limit exceeded"));
        responses.put("503",
                Collections.singletonMap("description", "Runtime protection or shared coordination unavailable"));
        return responses;
    }

    private Map<Long, DataServiceMaskPolicyPO> loadMaskPolicies(
                                                                long projectCode,
                                                                java.util.Collection<DataServiceFilterConfig.MaskRule> rules) {
        boolean needed = false;
        for (DataServiceFilterConfig.MaskRule rule : rules) {
            if (rule.getPolicyId() != null) {
                needed = true;
                break;
            }
        }
        if (!needed) {
            return Collections.emptyMap();
        }
        List<DataServiceMaskPolicyPO> rows = maskPolicyDao.queryByProject(projectCode);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, DataServiceMaskPolicyPO> result = new LinkedHashMap<>();
        for (DataServiceMaskPolicyPO row : rows) {
            if (row != null && row.getId() != null) {
                result.put(row.getId(), row);
            }
        }
        return result;
    }

    private String maskLabel(DataServiceFilterConfig.MaskRule rule,
                             Map<Long, DataServiceMaskPolicyPO> policies) {
        if (rule.getPolicyId() != null) {
            DataServiceMaskPolicyPO policy = policies.get(rule.getPolicyId());
            if (policy != null) {
                return StringUtils.defaultIfBlank(policy.getName(),
                        StringUtils.defaultIfBlank(policy.getMaskType(), "CUSTOM"));
            }
        }
        return StringUtils.defaultIfBlank(rule.getType(), "CUSTOM");
    }

    private Map<String, Object> schema(String type, boolean nullable) {
        String normalized = StringUtils.isBlank(type) ? "STRING" : type.trim().toUpperCase();
        Map<String, Object> schema = new LinkedHashMap<>();
        if ("INTEGER".equals(normalized)) {
            schema.put("type", "integer");
            schema.put("format", "int64");
        } else if ("NUMBER".equals(normalized)) {
            schema.put("type", "number");
            schema.put("format", "double");
        } else if ("BOOLEAN".equals(normalized)) {
            schema.put("type", "boolean");
        } else if ("DATE".equals(normalized)) {
            schema.put("type", "string");
            schema.put("format", "date");
        } else if ("DATETIME".equals(normalized)) {
            schema.put("type", "string");
            schema.put("format", "date-time");
        } else if ("OBJECT".equals(normalized)) {
            schema.put("type", "object");
            schema.put("additionalProperties", true);
        } else {
            schema.put("type", "string");
        }
        if (nullable) {
            schema.put("nullable", true);
        }
        return schema;
    }

    private String runtimePath(String path) {
        return "/api/v1/data-service/runtime" + path;
    }

    private String sqlHash(String sql) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(StringUtils.defaultString(sql).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                String part = Integer.toHexString(b & 0xff);
                if (part.length() == 1) {
                    hex.append('0');
                }
                hex.append(part);
            }
            return hex.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("无法生成 SQL 指纹", exception);
        }
    }
}
