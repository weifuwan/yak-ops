package io.yak.ops.dao.repository.impl.dataservice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.dao.BaseDaoTest;
import io.yak.ops.dao.entity.DataServiceApiKeyPO;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceCallLogHourlyPO;
import io.yak.ops.dao.entity.DataServiceCallLogPO;
import io.yak.ops.dao.entity.DataServiceConsumerPO;
import io.yak.ops.dao.entity.DataServiceIpAccessRulePO;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiKeyDao;
import io.yak.ops.dao.repository.dataservice.DataServiceCallLogDao;
import io.yak.ops.dao.repository.dataservice.DataServiceConsumerDao;
import io.yak.ops.dao.repository.dataservice.DataServiceIpAccessDao;
import io.yak.ops.dao.repository.dataservice.DataServiceRateWindowDao;

import java.util.Collections;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DataServiceDaoTest extends BaseDaoTest {

    @Autowired
    private DataServiceApiDao apiDao;
    @Autowired
    private DataServiceApiKeyDao keyDao;
    @Autowired
    private DataServiceCallLogDao callLogDao;
    @Autowired
    private DataServiceRateWindowDao rateWindowDao;
    @Autowired
    private DataServiceConsumerDao consumerDao;
    @Autowired
    private DataServiceIpAccessDao ipAccessDao;

    @Test
    void persistsDataServiceDefinitionAndAccessData() {
        long projectCode = 91001L;
        DataServiceApiPO api = new DataServiceApiPO();
        api.setProjectCode(projectCode);
        api.setName("订单查询");
        api.setPath("/test/order-query");
        api.setDataSourceId(1L);
        api.setSqlText("select 1 as id where 1 = :flag");
        api.setMaxRows(100);
        api.setTimeoutSeconds(30);
        api.setPaginationEnabled(false);
        api.setEnabled(true);
        api.setAuthMode("NONE");
        api.setCacheEnabled(false);
        api.setCacheTtlSeconds(60);
        api.setCacheMaxEntries(200);
        api.setCircuitBreakerEnabled(true);
        api.setCircuitFailureThreshold(5);
        api.setCircuitRecoverySeconds(30);
        api.setRuntimeGeneration(1L);
        api.setCreateTime(new Date());
        api.setUpdateTime(new Date());
        apiDao.insert(api);
        assertNotNull(api.getId());
        assertNotNull(apiDao.queryByIdAndProject(api.getId(), projectCode));
        assertTrue(apiDao.existsByPath("/test/order-query", null));
        assertEquals(1L, apiDao.countByProject(projectCode));

        DataServiceApiKeyPO key = new DataServiceApiKeyPO();
        key.setApiId(api.getId());
        key.setName("caller");
        key.setKeyPrefix("yak_ds_test");
        key.setKeyHash("hash-test-1");
        key.setEnabled(true);
        key.setRateLimitPerMinute(10);
        key.setCreateTime(new Date());
        key.setUpdateTime(new Date());
        keyDao.insert(key);
        assertEquals(key.getId(), keyDao.queryByHash("hash-test-1").getId());
        assertEquals(1, keyDao.queryByApiId(api.getId()).size());

        DataServiceConsumerPO consumer = new DataServiceConsumerPO();
        consumer.setProjectCode(projectCode);
        consumer.setName("consumer-a");
        consumer.setAccessScope("SELECTED");
        consumer.setEnabled(true);
        consumer.setDefaultRateLimitPerMinute(10);
        consumer.setCreateTime(new Date());
        consumer.setUpdateTime(new Date());
        consumerDao.insert(consumer);
        consumerDao.replaceGrants(consumer.getId(), Collections.singletonList(api.getId()));
        assertTrue(consumerDao.hasGrant(consumer.getId(), api.getId()));
        assertTrue(consumerDao.hasAnyGrantForApiInProject(api.getId(), projectCode));
        assertEquals(1, consumerDao.queryGrantedApiIds(consumer.getId()).size());

        DataServiceIpAccessRulePO rule = new DataServiceIpAccessRulePO();
        rule.setApiId(api.getId());
        rule.setRuleType("ALLOWLIST");
        rule.setNetworkCidr("10.0.0.0/8");
        rule.setEnabled(true);
        rule.setCreateTime(new Date());
        rule.setUpdateTime(new Date());
        ipAccessDao.insertApiRule(rule);
        assertNotNull(ipAccessDao.queryApiRule(api.getId(), rule.getId()));
        assertTrue(ipAccessDao.existsApiRule(api.getId(), "ALLOWLIST", "10.0.0.0/8", null));
    }

    @Test
    void persistsCallLogAndUsesSharedRateWindow() {
        long projectCode = 91002L;
        Date now = new Date();
        DataServiceCallLogPO log = new DataServiceCallLogPO();
        log.setProjectCode(projectCode);
        log.setApiId(11L);
        log.setServiceName("svc");
        log.setServicePath("/test/svc");
        log.setCallerType("PUBLIC");
        log.setSuccess(true);
        log.setDurationMs(15L);
        log.setRowCount(2);
        log.setParamsJson("{}");
        log.setCreateTime(now);
        callLogDao.insert(log);
        assertEquals(1, callLogDao.queryRecent(projectCode, 11L, 10).size());
        assertEquals(1, callLogDao.queryRawBetween(projectCode, 11L,
                new Date(now.getTime() - 1000L), new Date(now.getTime() + 1000L)).size());

        long keyId = 99001L;
        long minute = 100L;
        assertTrue(rateWindowDao.tryAcquire(keyId, minute, 2));
        assertTrue(rateWindowDao.tryAcquire(keyId, minute, 2));
        assertFalse(rateWindowDao.tryAcquire(keyId, minute, 2));
        rateWindowDao.deleteForKey(keyId);

        Date hour = new Date(now.getTime() - 7200_000L);
        DataServiceCallLogHourlyPO hourly = new DataServiceCallLogHourlyPO();
        hourly.setProjectCode(projectCode);
        hourly.setApiId(11L);
        hourly.setBucketHour(hour);
        hourly.setServiceName("svc");
        hourly.setServicePath("/test/svc");
        hourly.setTotalCalls(2L);
        hourly.setSuccessCalls(1L);
        hourly.setFailureCalls(1L);
        hourly.setTotalDurationMs(30L);
        hourly.setTotalRows(4L);
        hourly.setUpdateTime(now);
        callLogDao.saveHourly(hourly);
        assertEquals(2L, callLogDao.queryHourly(projectCode, 11L, hour).getTotalCalls());
    }
}
