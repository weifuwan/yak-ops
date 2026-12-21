package io.yak.ops.dao.repository.impl.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityRuleFailureAction;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.common.enums.DataQualityRunMode;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.common.enums.WarningType;
import io.yak.ops.dao.BaseDaoTest;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityMonitorRulePO;
import io.yak.ops.dao.entity.QualityMonitorSettingPO;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.model.QualityExecutionDailyRow;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityMonitorRuleDao;
import io.yak.ops.dao.repository.quality.QualityMonitorSettingDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

class QualityDaoImplTest extends BaseDaoTest {

    @Autowired
    private QualityMonitorDao qualityMonitorDao;
    @Autowired
    private QualityMonitorRuleDao qualityMonitorRuleDao;
    @Autowired
    private QualityMonitorSettingDao qualityMonitorSettingDao;
    @Autowired
    private QualityExecutionDao qualityExecutionDao;
    @Autowired
    private QualityRuleExecutionDao qualityRuleExecutionDao;

    @Test
    void persistsMonitorRulesSettingsAndExecutionEvidence() {
        Date now = new Date();
        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setProjectCode(1001L);
        monitor.setMonitorName("订单维度质量");
        monitor.setDimensionTableId("table-1");
        monitor.setPublishId("publish-1");
        monitor.setDatasourceId(100);
        monitor.setDatasourceName("Doris");
        monitor.setDatabaseName("warehouse");
        monitor.setTableName("dim_order");
        monitor.setOwner("tester");
        monitor.setEnabled(false);
        monitor.setTaskCode(20001L);
        monitor.setWorkflowDefinitionCode(30001L);
        monitor.setRevision(1);
        monitor.setLastResult(DataQualityCheckResult.NOT_RUN);
        monitor.setCreatedBy("tester");
        monitor.setUpdatedBy("tester");
        monitor.setCreateTime(now);
        monitor.setUpdateTime(now);
        assertEquals(1, qualityMonitorDao.insert(monitor));
        assertNotNull(monitor.getId());

        QualityMonitorRulePO rule = new QualityMonitorRulePO();
        rule.setMonitorId(monitor.getId());
        rule.setTemplateCode("TABLE_ROW_COUNT");
        rule.setRuleName("行数");
        rule.setRuleType(DataQualityRuleType.TABLE_ROW_COUNT);
        rule.setRuleScope(DataQualityRuleScope.TABLE);
        rule.setQualityDimension("完整性");
        rule.setComparisonOperator(DataQualityComparisonOperator.GT);
        rule.setThresholdValue(BigDecimal.ZERO);
        rule.setEnabled(true);
        rule.setSortOrder(0);
        rule.setCreateTime(now);
        rule.setUpdateTime(now);
        qualityMonitorRuleDao.insert(rule);
        assertEquals(1, qualityMonitorRuleDao.queryByMonitorId(monitor.getId()).size());
        assertEquals(1L, qualityMonitorRuleDao.countEnabledByMonitorId(monitor.getId()));

        QualityMonitorSettingPO setting = new QualityMonitorSettingPO();
        setting.setMonitorId(monitor.getId());
        setting.setRunMode(DataQualityRunMode.SCHEDULE);
        setting.setCronExpression("0 0 2 * * ?");
        setting.setRuleFailureAction(DataQualityRuleFailureAction.STOP);
        setting.setWarningType(WarningType.FAILURE);
        setting.setWarningGroupId(1);
        setting.setWorkerGroup("default");
        setting.setTenantCode("default");
        setting.setCreateTime(now);
        setting.setUpdateTime(now);
        qualityMonitorSettingDao.insert(setting);
        assertEquals(DataQualityRunMode.SCHEDULE,
                qualityMonitorSettingDao.queryByMonitorId(monitor.getId()).getRunMode());
        assertEquals(WarningType.FAILURE,
                qualityMonitorSettingDao.queryByMonitorId(monitor.getId()).getWarningType());

        Page<QualityMonitorPO> page = new Page<>(1, 20);
        com.baomidou.mybatisplus.core.metadata.IPage<QualityMonitorPO> monitorPage =
                qualityMonitorDao.queryPage(page, 1001L, null, false,
                        DataQualityCheckResult.NOT_RUN, null);
        assertEquals(1, monitorPage.getTotal());
        assertEquals("table-1", monitorPage.getRecords().get(0).getDimensionTableId());
        assertEquals(1L, qualityMonitorDao.queryByTaskCode(1001L, 20001L).getId().longValue());
        assertTrue(qualityMonitorDao.updateLastResult(monitor.getId(), 1001L, "DQA1",
                DataQualityCheckResult.PASSED, now, now));

        QualityExecutionPO execution = new QualityExecutionPO();
        execution.setProjectCode(1001L);
        execution.setExecutionNo("DQA1");
        execution.setMonitorId(monitor.getId());
        execution.setMonitorName(monitor.getMonitorName());
        execution.setDatasourceId(100);
        execution.setDatasourceName("Doris");
        execution.setDatabaseName("warehouse");
        execution.setTableName("dim_order");
        execution.setTriggerType(DataQualityTriggerType.MANUAL);
        execution.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        execution.setCheckResult(DataQualityCheckResult.RUNNING);
        execution.setTotalRules(1);
        execution.setPassedRules(0);
        execution.setFailedRules(0);
        execution.setErrorRules(0);
        execution.setNotRunRules(0);
        execution.setOperatorName("tester");
        execution.setQueuedAt(now);
        execution.setCreateTime(now);
        execution.setUpdateTime(now);
        qualityExecutionDao.insert(execution);
        assertNotNull(execution.getId());

        QualityExecutionPO stored = qualityExecutionDao.queryByExecutionNoAndProjectCode("DQA1", 1001L);
        assertEquals(DataQualityExecutionStatus.RUNNING, stored.getExecutionStatus());
        assertEquals(DataQualityTriggerType.MANUAL, stored.getTriggerType());
        assertTrue(qualityExecutionDao.existsActiveByMonitorId(1001L, monitor.getId()));
        assertEquals(1, qualityExecutionDao.queryActiveMonitorIds(1001L).size());
        List<QualityExecutionDailyRow> daily = qualityExecutionDao.queryDailySummary(
                1001L, new Date(now.getTime() - 24L * 60 * 60 * 1000));
        assertEquals(1, daily.size());
        assertEquals("RUNNING", daily.get(0).getCheckResult());
        assertEquals(1L, daily.get(0).getExecutionCount().longValue());
        assertNotNull(daily.get(0).getBucketDate());

        QualityRuleExecutionPO ruleExecution = new QualityRuleExecutionPO();
        ruleExecution.setExecutionId(execution.getId());
        ruleExecution.setRuleId(rule.getId());
        ruleExecution.setRuleName(rule.getRuleName());
        ruleExecution.setRuleType(DataQualityRuleType.TABLE_ROW_COUNT);
        ruleExecution.setCheckResult(DataQualityCheckResult.PASSED);
        ruleExecution.setMetricValue("10行");
        ruleExecution.setExpectedValue("> 0行");
        ruleExecution.setExecutedSql("SELECT COUNT(*) AS metric_value FROM dim_order");
        ruleExecution.setDurationMs(5L);
        ruleExecution.setCreateTime(now);
        qualityRuleExecutionDao.insert(ruleExecution);
        assertEquals(1, qualityRuleExecutionDao.queryByExecutionId(execution.getId()).size());
    }

    @Test
    void qualityPageQueryDoesNotRequireModelingTenantContext() {
        Page<QualityMonitorPO> page = new Page<>(1, 20);
        assertEquals(0, qualityMonitorDao.queryPage(page, 9999L, null, null, null, null).getTotal());
    }
}
