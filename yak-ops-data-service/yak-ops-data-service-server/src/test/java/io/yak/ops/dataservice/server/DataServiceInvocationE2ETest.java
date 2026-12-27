package io.yak.ops.dataservice.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.dao.entity.DataServiceCallLogPO;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.dataservice.DataServiceCallLogDao;
import io.yak.ops.dataservice.api.dto.DataServiceAlertEventQuery;
import io.yak.ops.dataservice.api.dto.DataServiceAlertRuleRequest;
import io.yak.ops.dataservice.api.dto.DataServiceApiRequest;
import io.yak.ops.dataservice.api.dto.DataServiceConsumerAccessRequest;
import io.yak.ops.dataservice.api.dto.DataServiceConsumerRequest;
import io.yak.ops.dataservice.api.dto.DataServiceDocumentationRequest;
import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.dto.DataServiceKeyRequest;
import io.yak.ops.dataservice.api.dto.DataServiceMaskPolicyRequest;
import io.yak.ops.dataservice.api.dto.DataServiceRuntimePolicyRequest;
import io.yak.ops.dataservice.api.dto.DataServiceSqlPrecheckRequest;
import io.yak.ops.dataservice.api.dto.ParameterDoc;
import io.yak.ops.dataservice.api.dto.ResponseFieldDoc;
import io.yak.ops.dataservice.api.vo.CreatedDataServiceKeyVO;
import io.yak.ops.dataservice.api.vo.DataServiceAlertEventVO;
import io.yak.ops.dataservice.api.vo.DataServiceApiVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerUsageVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerVO;
import io.yak.ops.dataservice.api.vo.DataServiceDocumentationVO;
import io.yak.ops.dataservice.api.vo.DataServiceMaskPolicyVO;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.dataservice.api.vo.DataServiceRuntimeStatusVO;
import io.yak.ops.dataservice.execution.DataServiceInvoker;
import io.yak.ops.dataservice.service.DataServiceAccessService;
import io.yak.ops.dataservice.service.DataServiceAlertService;
import io.yak.ops.dataservice.service.DataServiceApiService;
import io.yak.ops.dataservice.service.DataServiceConsumerService;
import io.yak.ops.dataservice.service.DataServiceDocumentationService;
import io.yak.ops.dataservice.service.DataServiceMaskPolicyService;
import io.yak.ops.dataservice.service.DataServicePrecheckService;
import io.yak.ops.dataservice.service.DataServiceRuntimeService;
import io.yak.ops.dataservice.service.DataServiceVersionService;
import io.yak.ops.spi.enums.DbType;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

@SpringBootTest(classes = DataServiceServer.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.profiles.active=h2",
        "spring.datasource.url=jdbc:h2:mem:ds-e2e-internal;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true;",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:sql/yak-ops_h2.sql",
        "registry.type=jdbc",
        "data-service.rpc-port=50963"
})
class DataServiceInvocationE2ETest {

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private DataSourceDao dataSourceDao;
    @Autowired
    private DataServiceApiService apiService;
    @Autowired
    private DataServiceAccessService accessService;
    @Autowired
    private DataServiceRuntimeService runtimeService;
    @Autowired
    private DataServiceCallLogDao callLogDao;
    @Autowired
    private DataServiceVersionService versionService;
    @Autowired
    private DataServiceInvoker invoker;
    @Autowired
    private DataServiceDocumentationService documentationService;
    @Autowired
    private DataServiceAlertService alertService;
    @Autowired
    private DataServiceConsumerService consumerService;
    @Autowired
    private DataServicePrecheckService precheckService;
    @Autowired
    private DataServiceMaskPolicyService maskPolicyService;

    @Test
    void invokesPublicServiceWithPaginationAndAudit() throws Exception {
        long projectCode = 94101L;
        ExternalDatabase database = createOrdersDatabase("public");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/public-orders",
                "select id, name, amount from orders where amount >= :minAmount order by id", true, 100);

        ResponseEntity<String> response = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?minAmount=20&pageNum=2&pageSize=2&returnTotalNum=true",
                String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode body = objectMapper.readTree(response.getBody());
        assertEquals(0, body.path("code").asInt());
        JsonNode data = body.path("data");
        assertEquals("id", data.path("columns").get(0).asText());
        assertEquals(2, data.path("rows").size());
        assertEquals(4, data.path("rows").get(0).path("id").asInt());
        assertEquals("delta", data.path("rows").get(0).path("name").asText());
        assertEquals(5, data.path("rows").get(1).path("id").asInt());
        assertEquals(4, data.path("totalNum").asInt());
        assertEquals(2, data.path("rowCount").asInt());
        assertEquals(2, data.path("pageNum").asInt());
        assertEquals(2, data.path("pageSize").asInt());
        assertFalse(data.path("truncated").asBoolean());
        assertFalse(data.path("totalNumCapped").asBoolean());
        String requestId = data.path("requestId").asText();
        assertFalse(requestId.isEmpty());

        ResponseEntity<String> oversized = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?minAmount=20&pageSize=101", String.class);
        assertEquals(HttpStatus.BAD_REQUEST, oversized.getStatusCode());
        assertEquals(10001, objectMapper.readTree(oversized.getBody()).path("code").asInt());

        ResponseEntity<String> missing = restTemplate.getForEntity(
                runtimeUrl("/e2e/not-exist"), String.class);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        assertEquals(404, objectMapper.readTree(missing.getBody()).path("code").asInt());

        List<DataServiceCallLogPO> logs = callLogDao.queryRecent(projectCode, api.getId(), 10);
        assertEquals(2, logs.size());
        assertTrue(logs.stream().anyMatch(log -> Boolean.TRUE.equals(log.getSuccess())
                && "PUBLIC".equals(log.getCallerType())
                && requestId.equals(log.getRequestId())
                && log.getClientIp() != null && !log.getClientIp().isEmpty()
                && Integer.valueOf(2).equals(log.getRowCount())));
        assertTrue(logs.stream().anyMatch(log -> Boolean.FALSE.equals(log.getSuccess())
                && log.getErrorMessage() != null
                && log.getErrorMessage().contains("pageSize")));
        assertEquals(50.0D, runtimeService.snapshot(projectCode, api.getId()).getSuccessRate(), 0.001D);
    }

    @Test
    void enforcesApiKeyAndRateLimitThroughHttp() throws Exception {
        awaitFreshMinute();
        long projectCode = 94102L;
        ExternalDatabase database = createOrdersDatabase("auth");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/auth-orders",
                "select id, name from orders order by id", false, 100);
        DataServiceKeyRequest keyRequest = new DataServiceKeyRequest();
        keyRequest.setName("e2e-caller");
        keyRequest.setRateLimitPerMinute(2);
        CreatedDataServiceKeyVO created = accessService.createKey(projectCode, api.getId(), keyRequest);
        assertEquals("API_KEY", accessService.setAuthMode(projectCode, api.getId(), "API_KEY"));
        String url = runtimeUrl(api.getPath());

        ResponseEntity<String> noKey = restTemplate.getForEntity(url, String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, noKey.getStatusCode());
        assertEquals(401, objectMapper.readTree(noKey.getBody()).path("code").asInt());

        ResponseEntity<String> badKey = restTemplate.exchange(url, HttpMethod.GET,
                new HttpEntity<>(headers("yak_ds_invalid_value")), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, badKey.getStatusCode());

        ResponseEntity<String> first = restTemplate.exchange(url, HttpMethod.GET,
                new HttpEntity<>(headers(created.getSecret())), String.class);
        assertEquals(HttpStatus.OK, first.getStatusCode());
        JsonNode firstData = objectMapper.readTree(first.getBody()).path("data");
        assertEquals(5, firstData.path("rows").size());
        assertEquals(5, firstData.path("rowCount").asInt());
        assertTrue(firstData.path("totalNum").isNull());

        ResponseEntity<String> second = restTemplate.exchange(url, HttpMethod.GET,
                new HttpEntity<>(headers(created.getSecret())), String.class);
        assertEquals(HttpStatus.OK, second.getStatusCode());

        ResponseEntity<String> limited = restTemplate.exchange(url, HttpMethod.GET,
                new HttpEntity<>(headers(created.getSecret())), String.class);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, limited.getStatusCode());
        assertEquals(429, objectMapper.readTree(limited.getBody()).path("code").asInt());

        List<DataServiceCallLogPO> logs = callLogDao.queryRecent(projectCode, api.getId(), 20);
        assertEquals(5, logs.size());
        assertEquals(2, logs.stream().filter(log -> Boolean.TRUE.equals(log.getSuccess())).count());
        assertTrue(logs.stream().anyMatch(log -> Boolean.FALSE.equals(log.getSuccess())
                && log.getErrorMessage() != null && log.getErrorMessage().contains("每分钟")));
    }

    @Test
    void runtimeStatusSplitsClientAndServerErrors() throws Exception {
        long projectCode = 94112L;
        ExternalDatabase database = createOrdersDatabase("runtime-split");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/runtime-split-orders",
                "select id, name from orders where amount >= :minAmount order by id", false, 100);
        String url = runtimeUrl(api.getPath());
        ResponseEntity<String> success = restTemplate.getForEntity(url + "?minAmount=20", String.class);
        assertEquals(HttpStatus.OK, success.getStatusCode());
        ResponseEntity<String> missingParameter = restTemplate.getForEntity(url, String.class);
        assertEquals(HttpStatus.BAD_REQUEST, missingParameter.getStatusCode());

        DataServiceRuntimeStatusVO status = runtimeService.snapshot(projectCode, api.getId());
        assertEquals(2L, status.getTotalCalls());
        assertEquals(1L, status.getSuccessCalls());
        assertEquals(1L, status.getFailureCalls());
        assertEquals(1L, status.getClientErrorCalls());
        assertEquals(0L, status.getServerFailureCalls());

        ExternalDatabase failingDatabase = createOrdersDatabase("runtime-split-fail");
        DataServiceApiVO failing = createApi(projectCode, failingDatabase, "/e2e/runtime-split-missing",
                "select id from not_exist_orders where id = :id", false, 100);
        ResponseEntity<String> failed = restTemplate.getForEntity(
                runtimeUrl(failing.getPath()) + "?id=1", String.class);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, failed.getStatusCode());
        DataServiceRuntimeStatusVO failingStatus = runtimeService.snapshot(projectCode, failing.getId());
        assertEquals(1L, failingStatus.getFailureCalls());
        assertEquals(0L, failingStatus.getClientErrorCalls());
        assertEquals(1L, failingStatus.getServerFailureCalls());
    }

    @Test
    void cachesQueryResultsUntilPolicyChanges() throws Exception {
        long projectCode = 94103L;
        ExternalDatabase database = createOrdersDatabase("cache");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/cached-orders",
                "select id, name from orders order by id", false, 100);
        DataServiceRuntimePolicyRequest policy = new DataServiceRuntimePolicyRequest();
        policy.setCacheEnabled(true);
        policy.setCacheTtlSeconds(60);
        policy.setCacheMaxEntries(10);
        policy.setCircuitBreakerEnabled(true);
        policy.setFailureThreshold(5);
        policy.setRecoverySeconds(30);
        DataServiceRuntimeStatusVO status = runtimeService.updatePolicy(projectCode, api.getId(), policy);
        assertTrue(status.getCacheEnabled());
        String url = runtimeUrl(api.getPath());

        ResponseEntity<String> first = restTemplate.getForEntity(url, String.class);
        assertEquals(HttpStatus.OK, first.getStatusCode());
        assertEquals(5, objectMapper.readTree(first.getBody()).path("data").path("rowCount").asInt());

        execute(database.jdbcUrl, "INSERT INTO orders (id, name, amount) VALUES (6, 'zeta', 60)");

        ResponseEntity<String> second = restTemplate.getForEntity(url, String.class);
        assertEquals(HttpStatus.OK, second.getStatusCode());
        assertEquals(5, objectMapper.readTree(second.getBody()).path("data").path("rowCount").asInt());

        policy.setCacheTtlSeconds(120);
        runtimeService.updatePolicy(projectCode, api.getId(), policy);
        ResponseEntity<String> third = restTemplate.getForEntity(url, String.class);
        assertEquals(HttpStatus.OK, third.getStatusCode());
        assertEquals(6, objectMapper.readTree(third.getBody()).path("data").path("rowCount").asInt());
    }

    @Test
    void servesPublishedVersionUntilDraftIsPublished() throws Exception {
        long projectCode = 94104L;
        ExternalDatabase database = createOrdersDatabase("version");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/versioned-orders",
                "select id, name from orders where amount >= :minAmount order by id", false, 100);
        String url = runtimeUrl(api.getPath());

        ResponseEntity<String> before = restTemplate.getForEntity(url + "?minAmount=20", String.class);
        assertEquals(HttpStatus.OK, before.getStatusCode());
        JsonNode beforeData = objectMapper.readTree(before.getBody()).path("data");
        assertEquals(4, beforeData.path("rowCount").asInt());
        assertEquals(2, beforeData.path("rows").get(0).path("id").asInt());

        DataServiceApiRequest draft = new DataServiceApiRequest();
        draft.setName(api.getName());
        draft.setPath(api.getPath());
        draft.setDataSourceId(api.getDataSourceId());
        draft.setSql("select id, name from orders where amount <= :minAmount order by id desc");
        draft.setMaxRows(100);
        draft.setTimeoutSeconds(5);
        draft.setPaginationEnabled(false);
        draft.setEnabled(true);
        versionService.takeOffline(projectCode, api.getId());
        DataServiceApiVO savedDraft = apiService.updateApi(projectCode, api.getId(), draft);
        assertTrue(Boolean.TRUE.equals(savedDraft.getDraftDirty()));
        versionService.bringOnline(projectCode, api.getId());

        ResponseEntity<String> stillPublished = restTemplate.getForEntity(url + "?minAmount=20", String.class);
        assertEquals(HttpStatus.OK, stillPublished.getStatusCode());
        assertEquals(4, objectMapper.readTree(stillPublished.getBody()).path("data").path("rowCount").asInt());

        versionService.publish(projectCode, api.getId());
        ResponseEntity<String> afterPublish = restTemplate.getForEntity(url + "?minAmount=20", String.class);
        assertEquals(HttpStatus.OK, afterPublish.getStatusCode());
        JsonNode afterPublishData = objectMapper.readTree(afterPublish.getBody()).path("data");
        assertEquals(2, afterPublishData.path("rowCount").asInt());
        assertEquals(2, afterPublishData.path("rows").get(0).path("id").asInt());

        versionService.takeOffline(projectCode, api.getId());
        ResponseEntity<String> offline = restTemplate.getForEntity(url + "?minAmount=20", String.class);
        assertEquals(HttpStatus.NOT_FOUND, offline.getStatusCode());
        JsonNode offlineBody = objectMapper.readTree(offline.getBody());
        assertEquals(404, offlineBody.path("code").asInt());
        assertTrue(offlineBody.path("msg").asText().contains("已下线"));

        versionService.bringOnline(projectCode, api.getId());
        ResponseEntity<String> online = restTemplate.getForEntity(url + "?minAmount=20", String.class);
        assertEquals(HttpStatus.OK, online.getStatusCode());
    }

    @Test
    void marksTotalNumWhenCappedByMaxRows() throws Exception {
        long projectCode = 94108L;
        ExternalDatabase database = createOrdersDatabase("capped");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/capped-orders",
                "select id, name from orders order by id", true, 3);

        ResponseEntity<String> response = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?pageNum=1&pageSize=2&returnTotalNum=true", String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = objectMapper.readTree(response.getBody()).path("data");
        assertEquals(2, data.path("rowCount").asInt());
        assertEquals(3, data.path("totalNum").asInt());
        assertTrue(data.path("truncated").asBoolean());
        assertTrue(data.path("totalNumCapped").asBoolean());

        ResponseEntity<String> capped = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?pageSize=3&returnTotalNum=true", String.class);
        JsonNode cappedData = objectMapper.readTree(capped.getBody()).path("data");
        assertEquals(3, cappedData.path("rowCount").asInt());
        assertEquals(3, cappedData.path("totalNum").asInt());
        assertTrue(cappedData.path("totalNumCapped").asBoolean());
    }

    @Test
    @SuppressWarnings("unchecked")
    void enforcesParameterContractDefaultsOperatorsAndBody() throws Exception {
        long projectCode = 94105L;
        ExternalDatabase database = createOrdersDatabase("contract");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/contract-orders",
                "select id, name from orders where name like :keyword and id in (:ids) order by id", false, 100);
        ParameterDoc keyword = new ParameterDoc();
        keyword.setName("keyword");
        keyword.setType("STRING");
        keyword.setRequired(true);
        keyword.setOperator("LIKE");
        keyword.setLocation("QUERY");
        keyword.setExample("amm");
        ParameterDoc ids = new ParameterDoc();
        ids.setName("ids");
        ids.setType("INTEGER");
        ids.setRequired(false);
        ids.setDefaultValue("1,2,3");
        ids.setOperator("IN");
        ids.setLocation("QUERY");
        DataServiceDocumentationRequest doc = new DataServiceDocumentationRequest();
        doc.setParameters(Arrays.asList(keyword, ids));
        doc.setResponseFields(Collections.<ResponseFieldDoc>emptyList());
        documentationService.save(projectCode, api.getId(), doc);

        ResponseEntity<String> defaulted = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?ids=1,2,3", String.class);
        assertEquals(HttpStatus.BAD_REQUEST, defaulted.getStatusCode());
        assertEquals(10001, objectMapper.readTree(defaulted.getBody()).path("code").asInt());
        assertTrue(objectMapper.readTree(defaulted.getBody()).path("msg").asText().contains("keyword"));

        ResponseEntity<String> matched = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?keyword=amm", String.class);
        assertEquals(HttpStatus.OK, matched.getStatusCode());
        JsonNode matchedData = objectMapper.readTree(matched.getBody()).path("data");
        assertEquals(1, matchedData.path("rowCount").asInt());
        assertEquals("gamma", matchedData.path("rows").get(0).path("name").asText());

        ResponseEntity<String> defaultIds = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?keyword=a", String.class);
        assertEquals(HttpStatus.OK, defaultIds.getStatusCode());
        assertEquals(3, objectMapper.readTree(defaultIds.getBody()).path("data").path("rowCount").asInt());

        ResponseEntity<String> invalidType = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?keyword=a&ids=x", String.class);
        assertEquals(HttpStatus.BAD_REQUEST, invalidType.getStatusCode());
        JsonNode invalidBody = objectMapper.readTree(invalidType.getBody());
        assertEquals(10001, invalidBody.path("code").asInt());
        assertTrue(invalidBody.path("msg").asText().contains("数字"));

        ExternalDatabase bodyDatabase = createOrdersDatabase("contract-body");
        DataServiceApiVO bodyApi = createApi(projectCode, bodyDatabase, "/e2e/contract-body",
                "select id, name from orders where id = :id", false, 100);
        ParameterDoc bodyId = new ParameterDoc();
        bodyId.setName("id");
        bodyId.setType("INTEGER");
        bodyId.setRequired(true);
        bodyId.setOperator("EQ");
        bodyId.setLocation("BODY");
        DataServiceDocumentationRequest bodyDoc = new DataServiceDocumentationRequest();
        bodyDoc.setParameters(Collections.singletonList(bodyId));
        bodyDoc.setResponseFields(Collections.<ResponseFieldDoc>emptyList());
        documentationService.save(projectCode, bodyApi.getId(), bodyDoc);

        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("id", 2);
        ResponseEntity<String> posted = restTemplate.exchange(
                runtimeUrl(bodyApi.getPath()), HttpMethod.POST,
                new HttpEntity<>(requestBody, jsonHeaders), String.class);
        assertEquals(HttpStatus.OK, posted.getStatusCode());
        JsonNode postedData = objectMapper.readTree(posted.getBody()).path("data");
        assertEquals("beta", postedData.path("rows").get(0).path("name").asText());
    }

    @Test
    void testInvocationAppliesContractAndAutoSyncsResponseFields() throws Exception {
        long projectCode = 94106L;
        ExternalDatabase database = createOrdersDatabase("autosync");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/autosync-orders",
                "select id, name, amount from orders where amount >= :minAmount order by id", false, 100);
        ParameterDoc minAmount = new ParameterDoc();
        minAmount.setName("minAmount");
        minAmount.setType("INTEGER");
        minAmount.setRequired(false);
        minAmount.setDefaultValue("30");
        minAmount.setOperator("GE");
        minAmount.setLocation("QUERY");
        DataServiceDocumentationRequest doc = new DataServiceDocumentationRequest();
        doc.setParameters(Collections.singletonList(minAmount));
        doc.setResponseFields(Collections.singletonList(
                new ResponseFieldDoc("name", "STRING", false, "订单名称", "alpha")));
        documentationService.save(projectCode, api.getId(), doc);

        DataServiceQueryResponse response =
                invoker.test(projectCode, api.getId(), Collections.<String, String>emptyMap());
        assertEquals(3, response.getRowCount());
        assertTrue(response.getRequestId() != null && !response.getRequestId().isEmpty());
        assertEquals("INTEGER", response.getColumnTypes().get("id"));
        assertEquals("STRING", response.getColumnTypes().get("name"));
        assertEquals("INTEGER", response.getColumnTypes().get("amount"));

        DataServiceDocumentationVO updated = documentationService.get(projectCode, api.getId());
        assertEquals(3, updated.getResponseFields().size());
        assertEquals("INTEGER", updated.getResponseFields().get(0).getType());
        assertEquals("订单名称", updated.getResponseFields().get(1).getDescription());
        assertTrue(Boolean.FALSE.equals(updated.isSchemaStale()));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> invoker.test(projectCode, api.getId(),
                        Collections.singletonMap("minAmount", "abc")));
    }

    @Test
    void evaluatesAlertRuleWithCooldownWebhookAndAcknowledgesEvent() throws Exception {
        AtomicReference<String> received = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", exchange -> {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int length;
            while ((length = exchange.getRequestBody().read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }
            received.set(new String(out.toByteArray(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            long projectCode = 94107L;
            ExternalDatabase database = createOrdersDatabase("alert");
            DataServiceApiVO api = createApi(projectCode, database, "/e2e/alert-orders",
                    "select id, name from orders where amount >= :minAmount order by id", false, 100);

            DataServiceAlertRuleRequest ruleRequest = new DataServiceAlertRuleRequest();
            ruleRequest.setName("失败率告警");
            ruleRequest.setMetric("FAILURE_RATE");
            ruleRequest.setThresholdValue(new BigDecimal("50"));
            ruleRequest.setWindowMinutes(5);
            ruleRequest.setMinSamples(2);
            ruleRequest.setCooldownSeconds(600);
            ruleRequest.setNotifyInSite(true);
            ruleRequest.setWebhookUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/hook");
            ruleRequest.setEnabled(true);
            alertService.createRule(projectCode, api.getId(), ruleRequest);

            assertEquals(HttpStatus.BAD_REQUEST,
                    restTemplate.getForEntity(runtimeUrl(api.getPath()), String.class).getStatusCode());
            assertEquals(HttpStatus.BAD_REQUEST,
                    restTemplate.getForEntity(runtimeUrl(api.getPath()), String.class).getStatusCode());

            DataServiceAlertEventQuery eventQuery = new DataServiceAlertEventQuery();
            eventQuery.setApiId(api.getId());
            assertEquals(1L, alertService.pageEvents(projectCode, eventQuery).getTotal());
            assertEquals(1L, alertService.unreadCount(projectCode, api.getId()));

            restTemplate.getForEntity(runtimeUrl(api.getPath()), String.class);
            assertEquals(1L, alertService.pageEvents(projectCode, eventQuery).getTotal());

            DataServiceAlertEventVO event = null;
            long deadline = System.currentTimeMillis() + 5000L;
            while (System.currentTimeMillis() < deadline) {
                List<DataServiceAlertEventVO> events =
                        alertService.pageEvents(projectCode, eventQuery).getRecords();
                if (!events.isEmpty()) {
                    event = events.get(0);
                    if ("SENT".equals(event.getWebhookStatus())
                            || "FAILED".equals(event.getWebhookStatus())) {
                        break;
                    }
                }
                Thread.sleep(100L);
            }
            assertTrue(event != null, "alert event should exist");
            assertEquals("SENT", event.getWebhookStatus(), event.getWebhookError());
            assertTrue(received.get() != null && received.get().contains("\"event\":\"data_service.alert\""));
            assertTrue(received.get().contains(api.getPath()));
            assertTrue(event.getMessage().contains("失败率"));

            assertTrue(alertService.acknowledgeEvent(projectCode, event.getId()));
            assertEquals(0L, alertService.unreadCount(projectCode, api.getId()));
            DataServiceAlertEventQuery readQuery = new DataServiceAlertEventQuery();
            readQuery.setApiId(api.getId());
            readQuery.setAcknowledged(true);
            assertEquals(1L, alertService.pageEvents(projectCode, readQuery).getTotal());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void attributesConsumerInvocationAndAggregatesUsage() throws Exception {
        long projectCode = 94108L;
        ExternalDatabase database = createOrdersDatabase("consumer");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/consumer-orders",
                "select id, name from orders where amount >= :minAmount order by id", false, 100);

        DataServiceConsumerRequest consumerRequest = new DataServiceConsumerRequest();
        consumerRequest.setName("e2e-consumer");
        consumerRequest.setDefaultRateLimitPerMinute(100);
        consumerRequest.setEnabled(true);
        DataServiceConsumerVO consumer = consumerService.createConsumer(projectCode, consumerRequest);
        DataServiceConsumerAccessRequest access = new DataServiceConsumerAccessRequest();
        access.setAccessScope("SELECTED");
        access.setApiIds(Collections.singletonList(api.getId()));
        consumerService.updateAccess(projectCode, consumer.getId(), access);
        DataServiceKeyRequest keyRequest = new DataServiceKeyRequest();
        keyRequest.setName("e2e-consumer-key");
        keyRequest.setRateLimitPerMinute(100);
        CreatedDataServiceKeyVO key = consumerService.createKey(projectCode, consumer.getId(), keyRequest);

        ResponseEntity<String> response = restTemplate.exchange(
                runtimeUrl(api.getPath()) + "?minAmount=20", HttpMethod.GET,
                new HttpEntity<>(headers(key.getSecret())), String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(4, objectMapper.readTree(response.getBody()).path("data").path("rowCount").asInt());

        List<DataServiceCallLogPO> logs = callLogDao.queryRecent(projectCode, api.getId(), 10);
        assertEquals(1, logs.size());
        assertEquals(consumer.getId(), logs.get(0).getConsumerId());
        assertEquals(key.getKey().getId(), logs.get(0).getApiKeyId());

        DataServiceConsumerUsageVO usage = consumerService.getUsage(
                projectCode, consumer.getId(), "24h");
        assertEquals(1L, usage.getTotalCalls());
        assertEquals(1L, usage.getSuccessCalls());
        assertEquals(100.0D, usage.getSuccessRate(), 0.001D);
        assertEquals(1, usage.getTopApis().size());
        assertEquals(api.getId(), usage.getTopApis().get(0).getApiId());
        assertEquals(1L, usage.getKeys().get(0).getCalls());
    }

    @Test
    void supportsDynamicSqlWithOptionalConditionsForeachAndPrecheck() throws Exception {
        long projectCode = 94109L;
        ExternalDatabase database = createOrdersDatabase("dynamic");
        String dynamicSql = "select id, name from orders "
                + "<where>"
                + "<if test=\"name != null and name != ''\">and name like CONCAT('%', :name, '%')</if>"
                + "<if test=\"minAmount != null\"> and amount >= :minAmount</if>"
                + "</where> order by id";
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/dynamic-orders",
                dynamicSql, false, 100);

        ResponseEntity<String> all = restTemplate.getForEntity(runtimeUrl(api.getPath()), String.class);
        assertEquals(HttpStatus.OK, all.getStatusCode());
        assertEquals(5, objectMapper.readTree(all.getBody()).path("data").path("rowCount").asInt());

        ParameterDoc minAmount = new ParameterDoc();
        minAmount.setName("minAmount");
        minAmount.setType("INTEGER");
        minAmount.setRequired(false);
        minAmount.setDefaultValue("30");
        minAmount.setOperator("GE");
        DataServiceDocumentationRequest doc = new DataServiceDocumentationRequest();
        doc.setParameters(Collections.singletonList(minAmount));
        doc.setResponseFields(Collections.<ResponseFieldDoc>emptyList());
        documentationService.save(projectCode, api.getId(), doc);

        ResponseEntity<String> defaulted = restTemplate.getForEntity(runtimeUrl(api.getPath()), String.class);
        assertEquals(HttpStatus.OK, defaulted.getStatusCode());
        assertEquals(3, objectMapper.readTree(defaulted.getBody()).path("data").path("rowCount").asInt());

        ResponseEntity<String> filtered = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?name=amm&minAmount=10", String.class);
        assertEquals(HttpStatus.OK, filtered.getStatusCode());
        JsonNode filteredData = objectMapper.readTree(filtered.getBody()).path("data");
        assertEquals(1, filteredData.path("rowCount").asInt());
        assertEquals("gamma", filteredData.path("rows").get(0).path("name").asText());

        String foreachSql = "select id, name from orders "
                + "<where><if test=\"ids != null and ids.size() > 0\">"
                + "id in "
                + "<foreach collection=\"ids\" item=\"item\" open=\"(\" separator=\",\" close=\")\">#{item}</foreach>"
                + "</if></where> order by id";
        ExternalDatabase foreachDatabase = createOrdersDatabase("dynamic-in");
        DataServiceApiVO foreachApi = createApi(projectCode, foreachDatabase, "/e2e/dynamic-in",
                foreachSql, false, 100);
        ParameterDoc ids = new ParameterDoc();
        ids.setName("ids");
        ids.setType("INTEGER");
        ids.setRequired(false);
        ids.setDefaultValue("1,3,5");
        ids.setOperator("IN");
        DataServiceDocumentationRequest foreachDoc = new DataServiceDocumentationRequest();
        foreachDoc.setParameters(Collections.singletonList(ids));
        foreachDoc.setResponseFields(Collections.<ResponseFieldDoc>emptyList());
        documentationService.save(projectCode, foreachApi.getId(), foreachDoc);

        ResponseEntity<String> foreachDefault = restTemplate.getForEntity(
                runtimeUrl(foreachApi.getPath()), String.class);
        assertEquals(HttpStatus.OK, foreachDefault.getStatusCode());
        assertEquals(3, objectMapper.readTree(foreachDefault.getBody()).path("data").path("rowCount").asInt());

        ResponseEntity<String> foreachFiltered = restTemplate.getForEntity(
                runtimeUrl(foreachApi.getPath()) + "?ids=2,4", String.class);
        assertEquals(HttpStatus.OK, foreachFiltered.getStatusCode());
        JsonNode foreachRows = objectMapper.readTree(foreachFiltered.getBody()).path("data").path("rows");
        assertEquals(2, foreachRows.size());
        assertEquals("beta", foreachRows.get(0).path("name").asText());
        assertEquals("delta", foreachRows.get(1).path("name").asText());

        DataServiceSqlPrecheckRequest precheck = new DataServiceSqlPrecheckRequest();
        precheck.setDataSourceId(api.getDataSourceId());
        precheck.setSql(dynamicSql);
        Map<String, Object> valid = precheckService.precheck(projectCode, precheck);
        assertEquals(Boolean.TRUE, valid.get("valid"));
        assertEquals(Boolean.TRUE, valid.get("dynamic"));
        assertTrue(((List<?>) valid.get("parameterNames")).contains("minAmount"));
        assertTrue(String.valueOf(valid.get("previewSql")).contains("select id, name from orders"));
        DataServiceSqlPrecheckRequest invalid = new DataServiceSqlPrecheckRequest();
        invalid.setDataSourceId(api.getDataSourceId());
        invalid.setSql("update orders set amount = 1");
        Map<String, Object> result = precheckService.precheck(projectCode, invalid);
        assertEquals(Boolean.FALSE, result.get("valid"));
        assertTrue(String.valueOf(result.get("message")).contains("SELECT"));
    }

    @Test
    void precheckDetectsMissingTablesColumnsAndFriendlySyntaxErrors() throws Exception {
        long projectCode = 94113L;
        ExternalDatabase database = createOrdersDatabase("precheck-existence");
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/precheck-existence",
                "select id, name from orders where id = :id", false, 100);

        DataServiceSqlPrecheckRequest valid = new DataServiceSqlPrecheckRequest();
        valid.setDataSourceId(api.getDataSourceId());
        valid.setSql("select id, name from orders where id = :id");
        Map<String, Object> validResult = precheckService.precheck(projectCode, valid);
        assertEquals(Boolean.TRUE, validResult.get("valid"));
        assertEquals(Boolean.TRUE, validResult.get("existenceChecked"));
        assertTrue(String.valueOf(validResult.get("existenceMessage")).contains("通过"));

        DataServiceSqlPrecheckRequest missingTable = new DataServiceSqlPrecheckRequest();
        missingTable.setDataSourceId(api.getDataSourceId());
        missingTable.setSql("select id from not_exist_table where id = :id");
        Map<String, Object> tableResult = precheckService.precheck(projectCode, missingTable);
        assertEquals(Boolean.FALSE, tableResult.get("valid"));
        assertEquals(Boolean.TRUE, tableResult.get("existenceChecked"));
        assertTrue(String.valueOf(tableResult.get("message")).contains("表不存在"));
        assertNotNull(tableResult.get("technicalDetail"));

        DataServiceSqlPrecheckRequest missingColumn = new DataServiceSqlPrecheckRequest();
        missingColumn.setDataSourceId(api.getDataSourceId());
        missingColumn.setSql("select not_a_column from orders where id = :id");
        Map<String, Object> columnResult = precheckService.precheck(projectCode, missingColumn);
        assertEquals(Boolean.FALSE, columnResult.get("valid"));
        assertEquals(Boolean.TRUE, columnResult.get("existenceChecked"));
        assertTrue(String.valueOf(columnResult.get("message")).contains("列不存在"));

        DataServiceSqlPrecheckRequest syntaxError = new DataServiceSqlPrecheckRequest();
        syntaxError.setDataSourceId(api.getDataSourceId());
        syntaxError.setSql("SELEC order_id FORM orders");
        Map<String, Object> syntaxResult = precheckService.precheck(projectCode, syntaxError);
        assertEquals(Boolean.FALSE, syntaxResult.get("valid"));
        assertTrue(String.valueOf(syntaxResult.get("message")).contains("无法识别的关键字「SELEC」"));
        assertTrue(String.valueOf(syntaxResult.get("message")).contains("SELECT"));
        assertNotNull(syntaxResult.get("technicalDetail"));
    }

    @Test
    void appliesReusableMaskPolicyAndPropagatesPolicyUpdates() throws Exception {
        long projectCode = 94111L;
        ExternalDatabase database = createOrdersDatabase("mask-policy");
        DataServiceMaskPolicyRequest policyRequest = new DataServiceMaskPolicyRequest();
        policyRequest.setName("字母替换策略");
        policyRequest.setMaskType("CUSTOM");
        policyRequest.setPattern("a");
        policyRequest.setReplacement("*");
        DataServiceMaskPolicyVO policy = maskPolicyService.createPolicy(projectCode, policyRequest);

        DataServiceFilterConfig filterConfig = new DataServiceFilterConfig();
        DataServiceFilterConfig.ResponseFilter responseFilter = new DataServiceFilterConfig.ResponseFilter();
        DataServiceFilterConfig.MaskRule maskRule = new DataServiceFilterConfig.MaskRule();
        maskRule.setField("name");
        maskRule.setPolicyId(policy.getId());
        responseFilter.setMasks(new ArrayList<>(Collections.singletonList(maskRule)));
        filterConfig.setResponse(responseFilter);
        DataServiceApiVO api = createApi(projectCode, database, "/e2e/mask-policy-orders",
                "select id, name, amount from orders where id = :id", false, 100, filterConfig);

        ResponseEntity<String> first = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?id=3", String.class);
        assertEquals(HttpStatus.OK, first.getStatusCode());
        JsonNode firstData = objectMapper.readTree(first.getBody()).path("data");
        assertEquals("g*mm*", firstData.path("rows").get(0).path("name").asText());

        policyRequest.setPattern("[aeiou]");
        policyRequest.setReplacement("#");
        maskPolicyService.updatePolicy(projectCode, policy.getId(), policyRequest);
        ResponseEntity<String> second = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?id=3", String.class);
        assertEquals(HttpStatus.OK, second.getStatusCode());
        JsonNode secondData = objectMapper.readTree(second.getBody()).path("data");
        assertEquals("g#mm#", secondData.path("rows").get(0).path("name").asText());
    }

    @Test
    void appliesRequestFiltersAndResponseMasksAcrossPublishedVersions() throws Exception {
        long projectCode = 94110L;
        ExternalDatabase database = createOrdersDatabase("filter");
        String sql = "select id, name, amount from orders "
                + "where name like CONCAT('%', :name, '%') and amount >= :minAmount order by id";
        DataServiceFilterConfig filterConfig = new DataServiceFilterConfig();
        DataServiceFilterConfig.RequestFilterRule nameRule = new DataServiceFilterConfig.RequestFilterRule();
        nameRule.setTarget("name");
        nameRule.setEngine("FUNCTION");
        nameRule.setExpression("lower(name)");
        DataServiceFilterConfig.RequestFilterRule amountRule = new DataServiceFilterConfig.RequestFilterRule();
        amountRule.setTarget("minAmount");
        amountRule.setEngine("SPEL");
        amountRule.setExpression("minAmount == '10' ? '30' : minAmount");
        filterConfig.setRequest(new ArrayList<>(Arrays.asList(nameRule, amountRule)));
        DataServiceFilterConfig.ResponseFilter responseFilter = new DataServiceFilterConfig.ResponseFilter();
        responseFilter.setIncludeFields(new ArrayList<>(Arrays.asList("id", "name")));
        DataServiceFilterConfig.MaskRule nameMask = new DataServiceFilterConfig.MaskRule();
        nameMask.setField("name");
        nameMask.setType("NAME");
        responseFilter.setMasks(new ArrayList<>(Collections.singletonList(nameMask)));
        filterConfig.setResponse(responseFilter);

        DataServiceApiVO api = createApi(projectCode, database, "/e2e/filtered-orders", sql,
                false, 100, filterConfig);

        ResponseEntity<String> response = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?name=GAMMA&minAmount=10", String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = objectMapper.readTree(response.getBody()).path("data");
        assertEquals(2, data.path("columns").size());
        assertEquals("id", data.path("columns").get(0).asText());
        assertEquals("name", data.path("columns").get(1).asText());
        assertEquals(1, data.path("rowCount").asInt());
        JsonNode row = data.path("rows").get(0);
        assertEquals(3, row.path("id").asInt());
        assertEquals("g****", row.path("name").asText());
        assertFalse(row.has("amount"));

        Map<String, String> testParameters = new LinkedHashMap<>();
        testParameters.put("name", "GAMMA");
        testParameters.put("minAmount", "10");
        DataServiceQueryResponse testResponse = invoker.test(projectCode, api.getId(), testParameters);
        assertEquals(Arrays.asList("id", "name"), testResponse.getColumns());
        assertEquals("g****", testResponse.getRows().get(0).get("name"));
        DataServiceDocumentationVO documentation = documentationService.get(projectCode, api.getId());
        assertEquals(2, documentation.getResponseFields().size());
        assertEquals("id", documentation.getResponseFields().get(0).getName());
        assertEquals("name", documentation.getResponseFields().get(1).getName());
        assertNotNull(documentation.getFilterConfig());
        JsonNode openApi = objectMapper.valueToTree(
                documentationService.openApi(projectCode, api.getId()));
        JsonNode operation = openApi.path("paths").path(api.getRuntimePath()).path("get");
        assertTrue(operation.has("x-yak-request-transforms"));
        assertTrue(operation.has("x-yak-response-masks"));
        JsonNode nameParameter = null;
        for (JsonNode parameter : operation.path("parameters")) {
            if ("name".equals(parameter.path("name").asText())) {
                nameParameter = parameter;
                break;
            }
        }
        assertNotNull(nameParameter);
        assertEquals("lower(name)",
                nameParameter.path("schema").path("x-yak-transform").asText());
        JsonNode rowProperties = operation.path("responses").path("200").path("content")
                .path("application/json").path("schema").path("properties").path("data")
                .path("properties").path("rows").path("items").path("properties");
        assertTrue(rowProperties.path("name").path("x-yak-masked").asBoolean());

        DataServiceApiRequest draft = new DataServiceApiRequest();
        draft.setName(api.getName());
        draft.setPath(api.getPath());
        draft.setDataSourceId(api.getDataSourceId());
        draft.setSql(sql);
        draft.setMaxRows(100);
        draft.setTimeoutSeconds(5);
        draft.setPaginationEnabled(false);
        draft.setFilterConfig(new DataServiceFilterConfig());
        versionService.takeOffline(projectCode, api.getId());
        apiService.updateApi(projectCode, api.getId(), draft);
        versionService.bringOnline(projectCode, api.getId());

        ResponseEntity<String> stillFiltered = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?name=GAMMA&minAmount=10", String.class);
        assertEquals(HttpStatus.OK, stillFiltered.getStatusCode());
        JsonNode stillFilteredData = objectMapper.readTree(stillFiltered.getBody()).path("data");
        assertEquals(2, stillFilteredData.path("columns").size());
        assertEquals("g****", stillFilteredData.path("rows").get(0).path("name").asText());
        assertFalse(stillFilteredData.path("rows").get(0).has("amount"));

        versionService.publish(projectCode, api.getId());
        ResponseEntity<String> unfiltered = restTemplate.getForEntity(
                runtimeUrl(api.getPath()) + "?name=gamma&minAmount=10", String.class);
        assertEquals(HttpStatus.OK, unfiltered.getStatusCode());
        JsonNode unfilteredData = objectMapper.readTree(unfiltered.getBody()).path("data");
        assertEquals(3, unfilteredData.path("columns").size());
        assertEquals(1, unfilteredData.path("rowCount").asInt());
        JsonNode unfilteredRow = unfilteredData.path("rows").get(0);
        assertEquals("gamma", unfilteredRow.path("name").asText());
        assertEquals(30, unfilteredRow.path("amount").asInt());
    }

    private DataServiceApiVO createApi(long projectCode, ExternalDatabase database, String path, String sql,
                                       boolean paginationEnabled, int maxRows) {
        return createApi(projectCode, database, path, sql, paginationEnabled, maxRows, null);
    }

    private DataServiceApiVO createApi(long projectCode, ExternalDatabase database, String path, String sql,
                                       boolean paginationEnabled, int maxRows,
                                       DataServiceFilterConfig filterConfig) {
        DataSource dataSource = new DataSource();
        dataSource.setName("ds-" + database.name);
        dataSource.setType(DbType.H2);
        dataSource.setUserId(1);
        dataSource.setProjectCode(projectCode);
        dataSource.setConnectionParams("{\"jdbcUrl\":\"" + database.jdbcUrl
                + "\",\"user\":\"sa\",\"password\":\"\",\"database\":\"" + database.name
                + "\",\"driverClassName\":\"org.h2.Driver\",\"validationQuery\":\"select 1\"}");
        dataSource.setCreateTime(new Date());
        dataSourceDao.insert(dataSource);

        DataServiceApiRequest request = new DataServiceApiRequest();
        request.setName("E2E " + path);
        request.setPath(path);
        request.setDataSourceId(dataSource.getId().longValue());
        request.setSql(sql);
        request.setMaxRows(maxRows);
        request.setTimeoutSeconds(5);
        request.setPaginationEnabled(paginationEnabled);
        request.setEnabled(true);
        request.setFilterConfig(filterConfig);
        return apiService.createApi(projectCode, request);
    }

    private ExternalDatabase createOrdersDatabase(String prefix) throws Exception {
        String name = "ds-e2e-" + prefix + "-" + UUID.randomUUID().toString().replace("-", "");
        String jdbcUrl = "jdbc:h2:mem:" + name + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true;";
        execute(jdbcUrl, "CREATE TABLE orders (id INT PRIMARY KEY, name VARCHAR(64), amount INT)");
        execute(jdbcUrl, "INSERT INTO orders (id, name, amount) VALUES "
                + "(1, 'alpha', 10), (2, 'beta', 20), (3, 'gamma', 30), (4, 'delta', 40), (5, 'epsilon', 50)");
        return new ExternalDatabase(name, jdbcUrl);
    }

    private void execute(String jdbcUrl, String sql) throws Exception {
        try (
                Connection connection = DriverManager.getConnection(jdbcUrl, "sa", "");
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private String runtimeUrl(String servicePath) {
        return "/api/v1/data-service/runtime" + servicePath;
    }

    private HttpHeaders headers(String apiKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-Key", apiKey);
        return headers;
    }

    private void awaitFreshMinute() throws InterruptedException {
        int second = LocalTime.now(ZoneOffset.UTC).getSecond();
        if (second >= 55) {
            Thread.sleep((61 - second) * 1000L);
        }
    }

    private static final class ExternalDatabase {

        private final String name;
        private final String jdbcUrl;

        private ExternalDatabase(String name, String jdbcUrl) {
            this.name = name;
            this.jdbcUrl = jdbcUrl;
        }
    }
}
