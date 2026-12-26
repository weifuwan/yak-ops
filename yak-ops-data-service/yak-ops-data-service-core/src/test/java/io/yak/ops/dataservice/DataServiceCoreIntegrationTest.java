package io.yak.ops.dataservice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.CommonConfiguration;
import io.yak.ops.dao.DaoConfiguration;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceCallLogPO;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiVersionDao;
import io.yak.ops.dao.repository.dataservice.DataServiceCallLogDao;
import io.yak.ops.dataservice.api.dto.DataServiceAlertEventQuery;
import io.yak.ops.dataservice.api.dto.DataServiceAlertRuleRequest;
import io.yak.ops.dataservice.api.dto.DataServiceApiRequest;
import io.yak.ops.dataservice.api.dto.DataServiceConsumerAccessRequest;
import io.yak.ops.dataservice.api.dto.DataServiceConsumerRequest;
import io.yak.ops.dataservice.api.dto.DataServiceDocumentationRequest;
import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.dto.DataServiceKeyRequest;
import io.yak.ops.dataservice.api.dto.DataServiceLogQuery;
import io.yak.ops.dataservice.api.dto.DataServiceMaskPolicyRequest;
import io.yak.ops.dataservice.api.dto.DataServiceRuntimePolicyRequest;
import io.yak.ops.dataservice.api.dto.ParameterDoc;
import io.yak.ops.dataservice.api.dto.ResponseFieldDoc;
import io.yak.ops.dataservice.api.vo.CreatedDataServiceKeyVO;
import io.yak.ops.dataservice.api.vo.DataServiceAlertEventVO;
import io.yak.ops.dataservice.api.vo.DataServiceAlertRuleVO;
import io.yak.ops.dataservice.api.vo.DataServiceApiVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerUsageVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerVO;
import io.yak.ops.dataservice.api.vo.DataServiceDocumentationVO;
import io.yak.ops.dataservice.api.vo.DataServiceMaskPolicyVO;
import io.yak.ops.dataservice.api.vo.DataServiceOverviewVO;
import io.yak.ops.dataservice.api.vo.DataServiceRuntimeStatusVO;
import io.yak.ops.dataservice.api.vo.DataServiceVersionDiffVO;
import io.yak.ops.dataservice.api.vo.DataServiceVersionVO;
import io.yak.ops.dataservice.config.DataServiceCoreConfiguration;
import io.yak.ops.dataservice.service.DataServiceAccessService;
import io.yak.ops.dataservice.service.DataServiceAlertService;
import io.yak.ops.dataservice.service.DataServiceApiService;
import io.yak.ops.dataservice.service.DataServiceConsumerService;
import io.yak.ops.dataservice.service.DataServiceDocumentationService;
import io.yak.ops.dataservice.service.DataServiceMaskPolicyService;
import io.yak.ops.dataservice.service.DataServiceObservabilityService;
import io.yak.ops.dataservice.service.DataServiceRuntimeService;
import io.yak.ops.dataservice.service.DataServiceVersionService;
import io.yak.ops.spi.enums.DbType;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(classes = DataServiceCoreIntegrationTest.TestApp.class)
@Transactional
class DataServiceCoreIntegrationTest {

    @Autowired
    private DataServiceApiService apiService;
    @Autowired
    private DataServiceAccessService accessService;
    @Autowired
    private DataServiceConsumerService consumerService;
    @Autowired
    private DataServiceDocumentationService documentationService;
    @Autowired
    private DataServiceRuntimeService runtimeService;
    @Autowired
    private DataSourceDao dataSourceDao;
    @Autowired
    private DataServiceApiDao apiDao;
    @Autowired
    private DataServiceCallLogDao callLogDao;
    @Autowired
    private DataServiceObservabilityService observabilityService;
    @Autowired
    private DataServiceVersionService versionService;
    @Autowired
    private DataServiceApiVersionDao versionDao;
    @Autowired
    private DataServiceAlertService alertService;
    @Autowired
    private DataServiceMaskPolicyService maskPolicyService;

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @org.springframework.context.annotation.Import({
            CommonConfiguration.class,
            DaoConfiguration.class,
            DataServiceCoreConfiguration.class})
    static class TestApp {
    }

    @Test
    void managesDefinitionAccessDocumentationAndRuntimePolicy() {
        long projectCode = 92001L;
        DataSource dataSource = new DataSource();
        dataSource.setName("ds-test");
        dataSource.setType(DbType.H2);
        dataSource.setUserId(1);
        dataSource.setProjectCode(projectCode);
        dataSource.setConnectionParams("{}");
        dataSource.setCreateTime(new java.util.Date());
        dataSourceDao.insert(dataSource);

        DataServiceApiRequest request = new DataServiceApiRequest();
        request.setName("订单查询");
        request.setPath("/test/order");
        request.setDataSourceId(dataSource.getId().longValue());
        request.setSql("select id from orders where id = :id");
        request.setMaxRows(100);
        request.setTimeoutSeconds(30);
        request.setPaginationEnabled(false);
        request.setEnabled(true);
        DataServiceApiVO created = apiService.createApi(projectCode, request);
        assertNotNull(created.getId());
        assertEquals("/api/v1/data-service/runtime/test/order", created.getRuntimePath());
        assertEquals(Collections.singletonList("id"), created.getParameterNames());

        assertThrows(IllegalArgumentException.class, () -> apiService.createApi(projectCode, request));

        DataServiceDocumentationRequest doc = new DataServiceDocumentationRequest();
        doc.setParameters(Collections.singletonList(new ParameterDoc("id", "INTEGER", true, "订单ID", "1")));
        doc.setResponseFields(Collections.singletonList(
                new ResponseFieldDoc("id", "INTEGER", false, "订单ID", "1")));
        DataServiceDocumentationVO documentation = documentationService.save(projectCode, created.getId(), doc);
        assertTrue(documentation.isDocumented());
        assertEquals(1, documentation.getParameters().size());
        assertTrue(documentationService.openApi(projectCode, created.getId()).containsKey("openapi"));

        DataServiceKeyRequest keyRequest = new DataServiceKeyRequest();
        keyRequest.setName("caller-a");
        keyRequest.setRateLimitPerMinute(10);
        CreatedDataServiceKeyVO key = accessService.createKey(projectCode, created.getId(), keyRequest);
        assertNotNull(key.getSecret());
        assertEquals("API_KEY", accessService.setAuthMode(projectCode, created.getId(), "API_KEY"));
        assertEquals(1, accessService.listKeys(projectCode, created.getId()).size());

        DataServiceConsumerRequest consumerRequest = new DataServiceConsumerRequest();
        consumerRequest.setName("consumer-a");
        DataServiceConsumerVO consumer = consumerService.createConsumer(projectCode, consumerRequest);
        assertEquals(1, consumerService.listConsumers(projectCode).size());

        DataServiceRuntimePolicyRequest policy = new DataServiceRuntimePolicyRequest();
        policy.setCacheEnabled(true);
        policy.setCacheTtlSeconds(30);
        policy.setCacheMaxEntries(10);
        policy.setCircuitBreakerEnabled(true);
        policy.setFailureThreshold(3);
        policy.setRecoverySeconds(15);
        DataServiceRuntimeStatusVO status = runtimeService.updatePolicy(projectCode, created.getId(), policy);
        assertTrue(status.getCacheEnabled());
        assertEquals(30, status.getCacheTtlSeconds());
        assertNotNull(status.getMetricsScope());

        DataServiceApiPO stored = apiDao.queryByIdAndProject(created.getId(), projectCode);
        assertTrue(stored.getRuntimeGeneration() > 1L);

        IllegalArgumentException deleteOnline = assertThrows(IllegalArgumentException.class,
                () -> apiService.deleteApi(projectCode, created.getId()));
        assertTrue(deleteOnline.getMessage().contains("下线"));
        versionService.takeOffline(projectCode, created.getId());
        apiService.deleteApi(projectCode, created.getId());
        assertNull(apiDao.queryByIdAndProject(created.getId(), projectCode));
    }

    @Test
    void managesDraftPublishCompareRollbackAndOfflineLifecycle() {
        long projectCode = 92003L;
        DataSource dataSource = new DataSource();
        dataSource.setName("ds-version-test");
        dataSource.setType(DbType.H2);
        dataSource.setUserId(1);
        dataSource.setProjectCode(projectCode);
        dataSource.setConnectionParams("{}");
        dataSource.setCreateTime(new java.util.Date());
        dataSourceDao.insert(dataSource);

        DataServiceApiRequest request = new DataServiceApiRequest();
        request.setName("版本服务");
        request.setPath("/test/versioned");
        request.setDataSourceId(dataSource.getId().longValue());
        request.setSql("select id from orders where id = :id");
        request.setMaxRows(100);
        request.setTimeoutSeconds(30);
        request.setPaginationEnabled(false);
        request.setEnabled(true);
        DataServiceApiVO created = apiService.createApi(projectCode, request);
        assertTrue(created.getEnabled());
        assertTrue(Boolean.FALSE.equals(created.getDraftDirty()));
        assertEquals(1, created.getPublishedVersionNo());
        DataServiceApiPO published = apiDao.queryPublishedByPath("/test/versioned");
        assertNotNull(published);
        assertEquals("select id from orders where id = :id", published.getSqlText());

        List<DataServiceVersionVO> initialVersions = versionService.listVersions(projectCode, created.getId());
        assertEquals(1, initialVersions.size());
        Long v1Id = initialVersions.get(0).getId();
        assertTrue(Boolean.TRUE.equals(initialVersions.get(0).getCurrent()));
        assertEquals("PUBLISHED", initialVersions.get(0).getStatus());

        DataServiceApiRequest update = new DataServiceApiRequest();
        update.setName("版本服务 V2");
        update.setPath("/test/versioned");
        update.setDataSourceId(dataSource.getId().longValue());
        update.setSql("select id, name from orders where id = :id");
        update.setMaxRows(200);
        update.setTimeoutSeconds(20);
        update.setPaginationEnabled(false);
        update.setEnabled(false);
        IllegalArgumentException onlineEdit = assertThrows(IllegalArgumentException.class,
                () -> apiService.updateApi(projectCode, created.getId(), update));
        assertTrue(onlineEdit.getMessage().contains("下线"));
        versionService.takeOffline(projectCode, created.getId());
        assertNull(apiDao.queryPublishedByPath("/test/versioned"));
        DataServiceApiVO draft = apiService.updateApi(projectCode, created.getId(), update);
        assertTrue(Boolean.TRUE.equals(draft.getDraftDirty()));
        assertEquals(1, draft.getPublishedVersionNo());

        DataServiceVersionVO publishedV2 = versionService.publish(projectCode, created.getId());
        assertEquals(2, publishedV2.getVersionNo());
        assertEquals("PUBLISHED", publishedV2.getStatus());
        DataServiceApiPO liveV2 = apiDao.queryPublishedByPath("/test/versioned");
        assertNotNull(liveV2);
        assertEquals("select id, name from orders where id = :id", liveV2.getSqlText());
        assertEquals("版本服务 V2", liveV2.getName());
        assertTrue(versionService.listVersions(projectCode, created.getId()).stream()
                .anyMatch(version -> v1Id.equals(version.getId()) && "ARCHIVED".equals(version.getStatus())));

        List<DataServiceVersionDiffVO> diff = versionService.compare(
                projectCode, created.getId(), v1Id, publishedV2.getId());
        assertTrue(diff.stream().anyMatch(item -> "sqlText".equals(item.getField()) && item.isChanged()));
        assertTrue(diff.stream().anyMatch(item -> "name".equals(item.getField()) && item.isChanged()));
        assertTrue(diff.stream().anyMatch(item -> "maxRows".equals(item.getField()) && item.isChanged()));

        DataServiceVersionVO rolledBack = versionService.rollback(projectCode, created.getId(), v1Id);
        assertEquals(1, rolledBack.getVersionNo());
        assertEquals("PUBLISHED", rolledBack.getStatus());
        assertTrue(Boolean.TRUE.equals(rolledBack.getCurrent()));
        DataServiceApiPO liveV1 = apiDao.queryPublishedByPath("/test/versioned");
        assertNotNull(liveV1);
        assertEquals("select id from orders where id = :id", liveV1.getSqlText());
        assertEquals("版本服务", liveV1.getName());

        versionService.takeOffline(projectCode, created.getId());
        assertNull(apiDao.queryPublishedByPath("/test/versioned"));
        assertEquals("OFFLINE", versionService.listVersions(projectCode, created.getId()).stream()
                .filter(version -> Boolean.TRUE.equals(version.getCurrent()))
                .findFirst().get().getStatus());

        versionService.bringOnline(projectCode, created.getId());
        assertNotNull(apiDao.queryPublishedByPath("/test/versioned"));

        versionService.takeOffline(projectCode, created.getId());
        apiService.deleteApi(projectCode, created.getId());
        assertTrue(versionDao.queryByApiId(created.getId()).isEmpty());
    }

    @Test
    void rollsUpExpiredRawCallLogsIntoHourlyEvidence() {
        long projectCode = 92002L;
        java.util.Date now = new java.util.Date();
        java.util.Date old = new java.util.Date(now.getTime() - 31L * 24L * 3600L * 1000L);
        DataServiceCallLogPO log = new DataServiceCallLogPO();
        log.setProjectCode(projectCode);
        log.setApiId(22L);
        log.setServiceName("svc");
        log.setServicePath("/test/rollup");
        log.setCallerType("PUBLIC");
        log.setSuccess(true);
        log.setDurationMs(12L);
        log.setRowCount(1);
        log.setParamsJson("{}");
        log.setCreateTime(old);
        callLogDao.insert(log);

        observabilityService.maintainAt(now);

        java.util.Date hour = new java.util.Date(old.getTime() - old.getTime() % 3600_000L);
        assertNotNull(callLogDao.queryHourly(projectCode, 22L, hour));
        assertEquals(1L, callLogDao.queryHourly(projectCode, 22L, hour).getTotalCalls());
        assertTrue(callLogDao.queryRawBetween(projectCode, 22L,
                new java.util.Date(old.getTime() - 1000L), new java.util.Date(old.getTime() + 1000L)).isEmpty());
    }

    @Test
    void pagesAndFiltersInvocationLogs() {
        long projectCode = 92004L;
        Date now = new Date();
        DataServiceCallLogPO successLog = new DataServiceCallLogPO();
        successLog.setProjectCode(projectCode);
        successLog.setApiId(31L);
        successLog.setServiceName("订单查询");
        successLog.setServicePath("/order");
        successLog.setRequestId("req-abc");
        successLog.setCallerType("PUBLIC");
        successLog.setSuccess(true);
        successLog.setHttpStatus(200);
        successLog.setDurationMs(12L);
        successLog.setRowCount(2);
        successLog.setParamsJson("{}");
        successLog.setCreateTime(now);
        callLogDao.insert(successLog);

        DataServiceCallLogPO failureLog = new DataServiceCallLogPO();
        failureLog.setProjectCode(projectCode);
        failureLog.setApiId(32L);
        failureLog.setServiceName("用户查询");
        failureLog.setServicePath("/user");
        failureLog.setRequestId("req-def");
        failureLog.setCallerType("API_KEY");
        failureLog.setApiKeyName("caller-a");
        failureLog.setSuccess(false);
        failureLog.setHttpStatus(500);
        failureLog.setErrorCode("500");
        failureLog.setDurationMs(250L);
        failureLog.setRowCount(0);
        failureLog.setErrorMessage("boom");
        failureLog.setParamsJson("{}");
        failureLog.setCreateTime(now);
        callLogDao.insert(failureLog);

        DataServiceLogQuery keywordQuery = new DataServiceLogQuery();
        keywordQuery.setKeyword("req-abc");
        keywordQuery.setPageNo(1);
        keywordQuery.setPageSize(10);
        assertTrue(observabilityService.pageLogs(projectCode, keywordQuery).getTotal() == 1L);
        assertEquals("req-abc",
                observabilityService.pageLogs(projectCode, keywordQuery).getRecords().get(0).getRequestId());

        DataServiceLogQuery failedQuery = new DataServiceLogQuery();
        failedQuery.setSuccess(false);
        failedQuery.setMinDurationMs(100L);
        assertTrue(observabilityService.pageLogs(projectCode, failedQuery).getTotal() == 1L);
        assertEquals("用户查询",
                observabilityService.pageLogs(projectCode, failedQuery).getRecords().get(0).getServiceName());
        assertEquals(Integer.valueOf(500),
                observabilityService.pageLogs(projectCode, failedQuery).getRecords().get(0).getHttpStatus());
        assertEquals("500",
                observabilityService.pageLogs(projectCode, failedQuery).getRecords().get(0).getErrorCode());

        DataServiceOverviewVO overview = observabilityService.overview(projectCode, "24h");
        assertTrue(overview.getStatusDistribution().stream()
                .anyMatch(stat -> Integer.valueOf(200).equals(stat.getStatus()) && stat.getCalls() == 1L));
        assertTrue(overview.getStatusDistribution().stream()
                .anyMatch(stat -> Integer.valueOf(500).equals(stat.getStatus()) && stat.getCalls() == 1L));
        assertTrue(overview.getErrorDistribution().stream()
                .anyMatch(stat -> "500".equals(stat.getCode()) && stat.getCalls() == 1L));

        String today = new SimpleDateFormat("yyyy-MM-dd").format(now);
        DataServiceLogQuery dateQuery = new DataServiceLogQuery();
        dateQuery.setStartDate(today);
        dateQuery.setEndDate(today);
        dateQuery.setCallerType("API_KEY");
        assertTrue(observabilityService.pageLogs(projectCode, dateQuery).getTotal() == 1L);
        assertEquals("req-def",
                observabilityService.pageLogs(projectCode, dateQuery).getRecords().get(0).getRequestId());
    }

    @Test
    void savesParameterContractAndSyncsResponseFields() {
        long projectCode = 92005L;
        DataSource dataSource = new DataSource();
        dataSource.setName("ds-contract");
        dataSource.setType(DbType.H2);
        dataSource.setUserId(1);
        dataSource.setProjectCode(projectCode);
        dataSource.setConnectionParams("{}");
        dataSource.setCreateTime(new Date());
        dataSourceDao.insert(dataSource);

        DataServiceApiRequest request = new DataServiceApiRequest();
        request.setName("契约服务");
        request.setPath("/test/contract");
        request.setDataSourceId(dataSource.getId().longValue());
        request.setSql("select id, name, amount from orders where id >= :id and name like :name");
        request.setMaxRows(100);
        request.setTimeoutSeconds(30);
        request.setPaginationEnabled(false);
        request.setEnabled(true);
        DataServiceApiVO created = apiService.createApi(projectCode, request);

        ParameterDoc id = new ParameterDoc();
        id.setName("id");
        id.setType("INTEGER");
        id.setRequired(true);
        id.setDefaultValue("1");
        id.setOperator("GE");
        id.setLocation("QUERY");
        id.setDescription("订单 ID");
        id.setExample("10");
        ParameterDoc name = new ParameterDoc();
        name.setName("name");
        name.setType("STRING");
        name.setRequired(false);
        name.setDefaultValue("amm");
        name.setOperator("LIKE");
        name.setLocation("BODY");
        name.setDescription("名称模糊匹配");
        DataServiceDocumentationRequest doc = new DataServiceDocumentationRequest();
        doc.setParameters(Arrays.asList(id, name));
        doc.setResponseFields(Collections.singletonList(
                new ResponseFieldDoc("id", "INTEGER", false, "订单ID", "1")));
        DataServiceDocumentationVO saved = documentationService.save(projectCode, created.getId(), doc);
        ParameterDoc savedId = saved.getParameters().get(0);
        assertEquals("GE", savedId.getOperator());
        assertEquals("1", savedId.getDefaultValue());
        assertEquals("QUERY", savedId.getLocation());
        ParameterDoc savedName = saved.getParameters().get(1);
        assertTrue(Boolean.FALSE.equals(savedName.getRequired()));
        assertEquals("LIKE", savedName.getOperator());
        assertEquals("BODY", savedName.getLocation());
        assertEquals("amm", savedName.getDefaultValue());

        Map<String, Object> openApi = documentationService.openApi(projectCode, created.getId());
        Map<String, Object> get = operation(openApi, created.getRuntimePath());
        List<Map<String, Object>> queryParams = (List<Map<String, Object>>) get.get("parameters");
        assertEquals(1, queryParams.size());
        @SuppressWarnings("unchecked")
        Map<String, Object> idSchema = (Map<String, Object>) queryParams.get(0).get("schema");
        assertEquals("1", idSchema.get("default"));
        assertEquals("GE", idSchema.get("x-yak-operator"));
        assertNotNull(get.get("requestBody"));

        ParameterDoc invalid = new ParameterDoc();
        invalid.setName("id");
        invalid.setType("INTEGER");
        invalid.setRequired(true);
        invalid.setOperator("LIKE");
        DataServiceDocumentationRequest invalidDoc = new DataServiceDocumentationRequest();
        invalidDoc.setParameters(Collections.singletonList(invalid));
        assertThrows(IllegalArgumentException.class,
                () -> documentationService.save(projectCode, created.getId(), invalidDoc));

        Map<String, String> columnTypes = new LinkedHashMap<>();
        columnTypes.put("id", "INTEGER");
        columnTypes.put("name", "STRING");
        columnTypes.put("amount", "NUMBER");
        DataServiceDocumentationVO synced = documentationService.syncResponseFields(
                projectCode, created.getId(), Arrays.asList("id", "name", "amount"), columnTypes);
        assertEquals(3, synced.getResponseFields().size());
        assertEquals("INTEGER", synced.getResponseFields().get(0).getType());
        assertEquals("订单ID", synced.getResponseFields().get(0).getDescription());
        assertEquals("NUMBER", synced.getResponseFields().get(2).getType());
        assertTrue(Boolean.FALSE.equals(synced.isSchemaStale()));
    }

    @Test
    void evaluatesAlertRulesWithCooldownAndAcknowledgesEvents() {
        long projectCode = 92006L;
        DataSource dataSource = new DataSource();
        dataSource.setName("ds-alert");
        dataSource.setType(DbType.H2);
        dataSource.setUserId(1);
        dataSource.setProjectCode(projectCode);
        dataSource.setConnectionParams("{}");
        dataSource.setCreateTime(new Date());
        dataSourceDao.insert(dataSource);

        DataServiceApiRequest request = new DataServiceApiRequest();
        request.setName("告警服务");
        request.setPath("/test/alert");
        request.setDataSourceId(dataSource.getId().longValue());
        request.setSql("select id from orders where id = :id");
        request.setMaxRows(100);
        request.setTimeoutSeconds(30);
        request.setPaginationEnabled(false);
        request.setEnabled(true);
        DataServiceApiVO created = apiService.createApi(projectCode, request);

        DataServiceAlertRuleRequest ruleRequest = new DataServiceAlertRuleRequest();
        ruleRequest.setName("失败率过高");
        ruleRequest.setMetric("FAILURE_RATE");
        ruleRequest.setThresholdValue(new BigDecimal("50"));
        ruleRequest.setWindowMinutes(5);
        ruleRequest.setMinSamples(2);
        ruleRequest.setCooldownSeconds(300);
        ruleRequest.setNotifyInSite(true);
        ruleRequest.setEnabled(true);
        DataServiceAlertRuleVO rule = alertService.createRule(projectCode, created.getId(), ruleRequest);
        assertNotNull(rule.getId());
        DataServiceAlertRuleRequest serverRuleRequest = new DataServiceAlertRuleRequest();
        serverRuleRequest.setName("服务端错误率");
        serverRuleRequest.setMetric("SERVER_ERROR_RATE");
        serverRuleRequest.setThresholdValue(new BigDecimal("50"));
        serverRuleRequest.setEnabled(false);
        assertNotNull(alertService.createRule(projectCode, created.getId(), serverRuleRequest).getId());

        Date now = new Date();
        for (int i = 0; i < 2; i++) {
            DataServiceCallLogPO log = new DataServiceCallLogPO();
            log.setProjectCode(projectCode);
            log.setApiId(created.getId());
            log.setServiceName("告警服务");
            log.setServicePath("/test/alert");
            log.setRequestId("alert-req-" + i);
            log.setCallerType("PUBLIC");
            log.setSuccess(false);
            log.setHttpStatus(500);
            log.setErrorCode("500");
            log.setDurationMs(10L);
            log.setRowCount(0);
            log.setErrorMessage("boom");
            log.setParamsJson("{}");
            log.setCreateTime(now);
            callLogDao.insert(log);
        }

        assertEquals(2L, callLogDao.countServerFailuresByApiSince(
                projectCode, created.getId(), new Date(now.getTime() - 1000L)));
        assertEquals(2L, callLogDao.countFailuresByApiSince(
                projectCode, created.getId(), new Date(now.getTime() - 1000L)));

        DataServiceApiPO definition = apiDao.queryByIdAndProject(created.getId(), projectCode);
        alertService.evaluate(definition);
        DataServiceAlertEventQuery query = new DataServiceAlertEventQuery();
        query.setApiId(created.getId());
        List<DataServiceAlertEventVO> events = alertService.pageEvents(projectCode, query).getRecords();
        assertEquals(1, events.size());
        assertEquals("FAILURE_RATE", events.get(0).getMetric());
        assertTrue(events.get(0).getMessage().contains("失败率"));
        assertTrue(events.get(0).getMessage().contains("达到阈值"));
        assertTrue(alertService.listRules(projectCode, created.getId()).stream()
                .anyMatch(item -> rule.getId().equals(item.getId())
                        && item.getLastTriggeredAt() != null));
        assertEquals(1L, alertService.unreadCount(projectCode, created.getId()));

        alertService.evaluate(definition);
        assertEquals(1L, alertService.pageEvents(projectCode, query).getTotal());
        assertEquals(1, alertService.acknowledgeAll(projectCode, created.getId()));
        assertEquals(0L, alertService.unreadCount(projectCode, created.getId()));
        assertTrue(alertService.acknowledgeEvent(projectCode, events.get(0).getId()));

        versionService.takeOffline(projectCode, created.getId());
        apiService.deleteApi(projectCode, created.getId());
        DataServiceAlertEventQuery projectQuery = new DataServiceAlertEventQuery();
        assertEquals(0L, alertService.pageEvents(projectCode, projectQuery).getTotal());
    }

    @Test
    void aggregatesConsumerUsageAndFiltersLogsByConsumer() {
        long projectCode = 92007L;
        DataSource dataSource = new DataSource();
        dataSource.setName("ds-consumer-usage");
        dataSource.setType(DbType.H2);
        dataSource.setUserId(1);
        dataSource.setProjectCode(projectCode);
        dataSource.setConnectionParams("{}");
        dataSource.setCreateTime(new Date());
        dataSourceDao.insert(dataSource);

        DataServiceApiRequest request = new DataServiceApiRequest();
        request.setName("消费方用量服务");
        request.setPath("/test/consumer-usage");
        request.setDataSourceId(dataSource.getId().longValue());
        request.setSql("select id from orders where id = :id");
        request.setMaxRows(100);
        request.setTimeoutSeconds(30);
        request.setPaginationEnabled(false);
        request.setEnabled(true);
        DataServiceApiVO created = apiService.createApi(projectCode, request);

        DataServiceConsumerRequest consumerRequest = new DataServiceConsumerRequest();
        consumerRequest.setName("consumer-usage");
        DataServiceConsumerVO consumer = consumerService.createConsumer(projectCode, consumerRequest);
        DataServiceConsumerAccessRequest access = new DataServiceConsumerAccessRequest();
        access.setAccessScope("SELECTED");
        access.setApiIds(Collections.singletonList(created.getId()));
        consumerService.updateAccess(projectCode, consumer.getId(), access);

        DataServiceKeyRequest keyRequest = new DataServiceKeyRequest();
        keyRequest.setName("usage-key");
        keyRequest.setRateLimitPerMinute(10);
        CreatedDataServiceKeyVO key = consumerService.createKey(projectCode, consumer.getId(), keyRequest);

        Date now = new Date();
        callLogDao.insert(consumerLog(projectCode, created, consumer, key, "req-success",
                true, 10L, 2, now));
        callLogDao.insert(consumerLog(projectCode, created, consumer, key, "req-failure",
                false, 30L, 0, now));
        DataServiceCallLogPO other = consumerLog(projectCode, created, consumer, key, "req-other",
                true, 99L, 5, now);
        other.setConsumerId(99999L);
        other.setApiKeyId(88888L);
        callLogDao.insert(other);

        DataServiceConsumerUsageVO usage = consumerService.getUsage(projectCode, consumer.getId(), "24h");
        assertEquals(2L, usage.getTotalCalls());
        assertEquals(1L, usage.getSuccessCalls());
        assertEquals(1L, usage.getFailureCalls());
        assertEquals(50.0D, usage.getSuccessRate(), 0.001D);
        assertEquals(20L, usage.getAverageDurationMs());
        assertEquals(2L, usage.getTotalRows());
        assertEquals(1, usage.getTopApis().size());
        assertEquals(2L, usage.getTopApis().get(0).getCalls());
        assertEquals(1, usage.getKeys().size());
        assertEquals(key.getKey().getId(), usage.getKeys().get(0).getKeyId());
        assertEquals(2L, usage.getKeys().get(0).getCalls());
        assertThrows(IllegalArgumentException.class,
                () -> consumerService.getUsage(projectCode, consumer.getId(), "2h"));

        DataServiceLogQuery query = new DataServiceLogQuery();
        query.setConsumerId(consumer.getId());
        query.setPageNo(1);
        query.setPageSize(10);
        assertEquals(2L, observabilityService.pageLogs(projectCode, query).getTotal());
        assertEquals(consumer.getId(),
                observabilityService.pageLogs(projectCode, query).getRecords().get(0).getConsumerId());
    }

    private DataServiceCallLogPO consumerLog(long projectCode, DataServiceApiVO api,
                                             DataServiceConsumerVO consumer,
                                             CreatedDataServiceKeyVO key, String requestId,
                                             boolean success, long durationMs, int rowCount,
                                             Date createTime) {
        DataServiceCallLogPO log = new DataServiceCallLogPO();
        log.setProjectCode(projectCode);
        log.setApiId(api.getId());
        log.setServiceName(api.getName());
        log.setServicePath(api.getPath());
        log.setRequestId(requestId);
        log.setCallerType("API_KEY");
        log.setApiKeyId(key.getKey().getId());
        log.setApiKeyName(consumer.getName());
        log.setApiKeyPrefix(key.getKey().getKeyPrefix());
        log.setConsumerId(consumer.getId());
        log.setParamsJson("{}");
        log.setSuccess(success);
        log.setHttpStatus(success ? 200 : 500);
        log.setDurationMs(durationMs);
        log.setRowCount(rowCount);
        log.setCreateTime(createTime);
        return log;
    }

    @Test
    void managesCatalogMetadataAndVisibility() {
        long projectCode = 92008L;
        DataSource dataSource = new DataSource();
        dataSource.setName("ds-catalog");
        dataSource.setType(DbType.H2);
        dataSource.setUserId(1);
        dataSource.setProjectCode(projectCode);
        dataSource.setConnectionParams("{}");
        dataSource.setCreateTime(new Date());
        dataSourceDao.insert(dataSource);

        DataServiceApiRequest publicRequest = catalogRequest("订单查询", "/test/catalog-public",
                dataSource.getId().longValue());
        publicRequest.setDirectory("交易/订单");
        publicRequest.setTags(Arrays.asList("订单", "核心", "订单"));
        publicRequest.setOwner("owner-a");
        publicRequest.setVisibility("PROJECT");
        DataServiceApiVO publicApi = apiService.createApi(projectCode, publicRequest);
        assertEquals("/交易/订单", publicApi.getDirectory());
        assertEquals(Arrays.asList("订单", "核心"), publicApi.getTags());
        assertEquals("owner-a", publicApi.getOwner());
        assertEquals("PROJECT", publicApi.getVisibility());

        DataServiceApiRequest privateRequest = catalogRequest("用户查询", "/test/catalog-private",
                dataSource.getId().longValue());
        privateRequest.setDirectory("/用户/查询");
        privateRequest.setTags(Collections.singletonList("用户"));
        privateRequest.setOwner("owner-b");
        privateRequest.setVisibility("PRIVATE");
        DataServiceApiVO privateApi = apiService.createApi(projectCode, privateRequest);
        assertEquals("PRIVATE", privateApi.getVisibility());

        DataServiceApiRequest invalidTags = catalogRequest("非法标签", "/test/catalog-invalid-tags",
                dataSource.getId().longValue());
        invalidTags.setTags(Arrays.asList("1", "2", "3", "4", "5", "6"));
        assertThrows(IllegalArgumentException.class,
                () -> apiService.createApi(projectCode, invalidTags));
        DataServiceApiRequest invalidVisibility = catalogRequest("非法可见性", "/test/catalog-invalid-vis",
                dataSource.getId().longValue());
        invalidVisibility.setVisibility("PUBLIC");
        assertThrows(IllegalArgumentException.class,
                () -> apiService.createApi(projectCode, invalidVisibility));

        List<DataServiceApiVO> viewerVisible = apiService.listApis(
                projectCode, null, null, null, null, "viewer-x", false, 1, 20).getRecords();
        assertEquals(1, viewerVisible.size());
        assertEquals(publicApi.getId(), viewerVisible.get(0).getId());

        List<DataServiceApiVO> ownerVisible = apiService.listApis(
                projectCode, null, null, null, null, "owner-b", false, 1, 20).getRecords();
        assertEquals(2, ownerVisible.size());

        List<DataServiceApiVO> adminVisible = apiService.listApis(
                projectCode, null, null, null, null, "viewer-x", true, 1, 20).getRecords();
        assertEquals(2, adminVisible.size());

        assertEquals(Collections.singletonList("/交易/订单"),
                apiService.listDirectories(projectCode, "viewer-x", false));
        assertTrue(apiService.listDirectories(projectCode, "viewer-x", true)
                .containsAll(Arrays.asList("/交易/订单", "/用户/查询")));
        assertFalse(apiService.isApiVisible(projectCode, privateApi.getId(), "viewer-x", false));
        assertTrue(apiService.isApiVisible(projectCode, privateApi.getId(), "owner-b", false));
        assertTrue(apiService.isApiVisible(projectCode, privateApi.getId(), "viewer-x", true));

        DataServiceApiRequest update = catalogRequest("订单查询 V2", "/test/catalog-public",
                dataSource.getId().longValue());
        DataServiceApiVO updated = apiService.updateApi(projectCode, publicApi.getId(), update);
        assertEquals("/交易/订单", updated.getDirectory());
        assertEquals(Arrays.asList("订单", "核心"), updated.getTags());
        assertEquals("owner-a", updated.getOwner());
        updated = apiService.updateApi(projectCode, publicApi.getId(), update);
        assertEquals("PROJECT", updated.getVisibility());
    }

    @Test
    void managesFilterConfigAcrossVersions() {
        long projectCode = 92009L;
        DataSource dataSource = new DataSource();
        dataSource.setName("ds-filter");
        dataSource.setType(DbType.H2);
        dataSource.setUserId(1);
        dataSource.setProjectCode(projectCode);
        dataSource.setConnectionParams("{}");
        dataSource.setCreateTime(new Date());
        dataSourceDao.insert(dataSource);

        DataServiceApiRequest request = catalogRequest("过滤服务", "/test/filter",
                dataSource.getId().longValue());
        request.setEnabled(true);
        DataServiceFilterConfig config = new DataServiceFilterConfig();
        DataServiceFilterConfig.RequestFilterRule rule = new DataServiceFilterConfig.RequestFilterRule();
        rule.setTarget("id");
        rule.setEngine("FUNCTION");
        rule.setExpression("trim(id)");
        config.setRequest(new ArrayList<>(Collections.singletonList(rule)));
        DataServiceFilterConfig.ResponseFilter responseFilter = new DataServiceFilterConfig.ResponseFilter();
        responseFilter.setIncludeFields(new ArrayList<>(Collections.singletonList("id")));
        DataServiceFilterConfig.MaskRule mask = new DataServiceFilterConfig.MaskRule();
        mask.setField("id");
        mask.setType("CUSTOM");
        mask.setPattern("\\d");
        mask.setReplacement("*");
        responseFilter.setMasks(new ArrayList<>(Collections.singletonList(mask)));
        config.setResponse(responseFilter);
        request.setFilterConfig(config);

        DataServiceApiVO created = apiService.createApi(projectCode, request);
        assertNotNull(created.getPublishedVersionId());
        assertEquals("trim(id)", created.getFilterConfig().getRequest().get(0).getExpression());
        assertEquals("FUNCTION", created.getFilterConfig().getRequest().get(0).getEngine());
        assertEquals(Collections.singletonList("id"),
                created.getFilterConfig().getResponse().getIncludeFields());
        assertEquals("CUSTOM", created.getFilterConfig().getResponse().getMasks().get(0).getType());

        DataServiceVersionVO version = versionService.getVersion(
                projectCode, created.getId(), created.getPublishedVersionId());
        assertEquals("trim(id)", version.getFilterConfig().getRequest().get(0).getExpression());

        DataServiceApiRequest invalidTarget = catalogRequest("非法过滤服务", "/test/filter-invalid",
                dataSource.getId().longValue());
        DataServiceFilterConfig invalidConfig = new DataServiceFilterConfig();
        DataServiceFilterConfig.RequestFilterRule invalidRule =
                new DataServiceFilterConfig.RequestFilterRule();
        invalidRule.setTarget("missing");
        invalidRule.setExpression("trim(missing)");
        invalidConfig.setRequest(new ArrayList<>(Collections.singletonList(invalidRule)));
        invalidTarget.setFilterConfig(invalidConfig);
        IllegalArgumentException targetError = assertThrows(IllegalArgumentException.class,
                () -> apiService.createApi(projectCode, invalidTarget));
        assertTrue(targetError.getMessage().contains("不在 SQL 参数中"));

        versionService.takeOffline(projectCode, created.getId());
        DataServiceApiRequest removeParameter = catalogRequest("过滤服务", "/test/filter",
                dataSource.getId().longValue());
        removeParameter.setSql("select id from orders");
        IllegalArgumentException filterTargetError = assertThrows(IllegalArgumentException.class,
                () -> apiService.updateApi(projectCode, created.getId(), removeParameter));
        assertTrue(filterTargetError.getMessage().contains("不在 SQL 参数中"));

        DataServiceApiRequest draft = catalogRequest("过滤服务 V2", "/test/filter",
                dataSource.getId().longValue());
        draft.setFilterConfig(new DataServiceFilterConfig());
        DataServiceApiVO updated = apiService.updateApi(projectCode, created.getId(), draft);
        assertTrue(updated.getFilterConfig().getRequest().isEmpty());
        assertTrue(updated.getDraftDirty());
        assertEquals(1, versionService.getVersion(projectCode, created.getId(),
                created.getPublishedVersionId()).getFilterConfig().getRequest().size());

        List<DataServiceVersionDiffVO> diffs = versionService.compare(
                projectCode, created.getId(), created.getPublishedVersionId(), null);
        DataServiceVersionDiffVO filterDiff = diffs.stream()
                .filter(item -> "filterConfig".equals(item.getField()))
                .findFirst().orElse(null);
        assertNotNull(filterDiff);
        assertTrue(filterDiff.isChanged());
        assertTrue(filterDiff.getLeft().contains("trim(id)"));

        versionService.rollback(projectCode, created.getId(), created.getPublishedVersionId());
        DataServiceApiVO rolledBack = apiService.getApi(projectCode, created.getId());
        assertEquals("trim(id)", rolledBack.getFilterConfig().getRequest().get(0).getExpression());
        assertEquals(Collections.singletonList("id"),
                rolledBack.getFilterConfig().getResponse().getIncludeFields());
    }

    @Test
    void managesReusableMaskPoliciesAndProtectsReferencedPolicies() {
        long projectCode = 92010L;
        List<DataServiceMaskPolicyVO> defaults = maskPolicyService.listPolicies(projectCode);
        assertEquals(5, defaults.size());
        for (DataServiceMaskPolicyVO policy : defaults) {
            assertTrue(policy.getBuiltin());
            assertTrue(policy.getEnabled());
        }
        DataServiceMaskPolicyVO phone = defaults.stream()
                .filter(policy -> "手机号".equals(policy.getName()))
                .findFirst().orElse(null);
        assertNotNull(phone);
        assertEquals("PHONE", phone.getMaskType());

        DataServiceMaskPolicyRequest customRequest = new DataServiceMaskPolicyRequest();
        customRequest.setName("订单号脱敏");
        customRequest.setMaskType("custom");
        customRequest.setPattern("\\d{4}");
        customRequest.setReplacement("****");
        customRequest.setDescription("隐藏订单号后四位");
        DataServiceMaskPolicyVO custom = maskPolicyService.createPolicy(projectCode, customRequest);
        assertFalse(custom.getBuiltin());
        assertTrue(custom.getEnabled());
        assertEquals("CUSTOM", custom.getMaskType());
        assertEquals("****", custom.getReplacement());

        assertThrows(IllegalArgumentException.class,
                () -> maskPolicyService.createPolicy(projectCode, customRequest));
        DataServiceMaskPolicyRequest badRegex = new DataServiceMaskPolicyRequest();
        badRegex.setName("非法正则");
        badRegex.setMaskType("CUSTOM");
        badRegex.setPattern("[");
        assertThrows(IllegalArgumentException.class,
                () -> maskPolicyService.createPolicy(projectCode, badRegex));
        DataServiceMaskPolicyRequest builtinUpdate = new DataServiceMaskPolicyRequest();
        builtinUpdate.setName(phone.getName());
        builtinUpdate.setMaskType(phone.getMaskType());
        assertThrows(IllegalArgumentException.class,
                () -> maskPolicyService.updatePolicy(projectCode, phone.getId(), builtinUpdate));
        assertThrows(IllegalArgumentException.class,
                () -> maskPolicyService.deletePolicy(projectCode, phone.getId()));

        DataSource dataSource = new DataSource();
        dataSource.setName("ds-mask-policy");
        dataSource.setType(DbType.H2);
        dataSource.setUserId(1);
        dataSource.setProjectCode(projectCode);
        dataSource.setConnectionParams("{}");
        dataSource.setCreateTime(new Date());
        dataSourceDao.insert(dataSource);

        DataServiceApiRequest apiRequest = catalogRequest("策略引用服务", "/test/mask-policy",
                dataSource.getId().longValue());
        DataServiceFilterConfig config = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter responseFilter = new DataServiceFilterConfig.ResponseFilter();
        DataServiceFilterConfig.MaskRule mask = new DataServiceFilterConfig.MaskRule();
        mask.setField("id");
        mask.setPolicyId(custom.getId());
        responseFilter.setMasks(new ArrayList<>(Collections.singletonList(mask)));
        config.setResponse(responseFilter);
        apiRequest.setFilterConfig(config);
        DataServiceApiVO created = apiService.createApi(projectCode, apiRequest);
        assertEquals(custom.getId(),
                created.getFilterConfig().getResponse().getMasks().get(0).getPolicyId());
        assertNull(created.getFilterConfig().getResponse().getMasks().get(0).getType());

        DataServiceApiRequest missingPolicy = catalogRequest("缺失策略服务", "/test/mask-policy-missing",
                dataSource.getId().longValue());
        DataServiceFilterConfig missingConfig = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter missingResponse =
                new DataServiceFilterConfig.ResponseFilter();
        DataServiceFilterConfig.MaskRule missingMask = new DataServiceFilterConfig.MaskRule();
        missingMask.setField("id");
        missingMask.setPolicyId(999999L);
        missingResponse.setMasks(new ArrayList<>(Collections.singletonList(missingMask)));
        missingConfig.setResponse(missingResponse);
        missingPolicy.setFilterConfig(missingConfig);
        IllegalArgumentException missingError = assertThrows(IllegalArgumentException.class,
                () -> apiService.createApi(projectCode, missingPolicy));
        assertTrue(missingError.getMessage().contains("脱敏策略不存在"));

        customRequest.setEnabled(false);
        IllegalArgumentException disableError = assertThrows(IllegalArgumentException.class,
                () -> maskPolicyService.updatePolicy(projectCode, custom.getId(), customRequest));
        assertTrue(disableError.getMessage().contains("正在被 API"));
        IllegalArgumentException deleteError = assertThrows(IllegalArgumentException.class,
                () -> maskPolicyService.deletePolicy(projectCode, custom.getId()));
        assertTrue(deleteError.getMessage().contains("正在被 API"));

        apiService.deleteApi(projectCode, created.getId());
        maskPolicyService.deletePolicy(projectCode, custom.getId());
        assertEquals(5, maskPolicyService.listPolicies(projectCode).size());
    }

    private DataServiceApiRequest catalogRequest(String name, String path, long dataSourceId) {
        DataServiceApiRequest request = new DataServiceApiRequest();
        request.setName(name);
        request.setPath(path);
        request.setDataSourceId(dataSourceId);
        request.setSql("select id from orders where id = :id");
        request.setMaxRows(100);
        request.setTimeoutSeconds(30);
        request.setPaginationEnabled(false);
        request.setEnabled(false);
        return request;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> operation(Map<String, Object> openApi, String runtimePath) {
        Map<String, Object> paths = (Map<String, Object>) openApi.get("paths");
        Map<String, Object> pathItem = (Map<String, Object>) paths.get(runtimePath);
        return (Map<String, Object>) pathItem.get("get");
    }

    private static void assertNull(Object value) {
        org.junit.jupiter.api.Assertions.assertNull(value);
    }
}
