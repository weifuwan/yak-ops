package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityRunRecordVO;
import io.yak.ops.dao.entity.QualityMonitorTagPO;
import io.yak.ops.dao.entity.QualityRuleTagPO;
import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.model.QualityRuleExecutionRow;
import io.yak.ops.dao.repository.quality.QualityAnalyticsDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityIssueHandlingDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityMonitorTagDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;
import io.yak.ops.dao.repository.quality.QualityRuleTagDao;
import io.yak.ops.dao.repository.quality.QualityTagDao;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
class DataQualityExecutionServiceImplTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private QualityExecutionDao qualityExecutionDao;
    @Mock
    private QualityRuleExecutionDao qualityRuleExecutionDao;
    @Mock
    private QualityIssueHandlingDao qualityIssueHandlingDao;
    @Mock
    private QualityMonitorDao qualityMonitorDao;
    @Mock
    private QualityMonitorTagDao qualityMonitorTagDao;
    @Mock
    private QualityRuleDao qualityRuleDao;
    @Mock
    private QualityRuleTagDao qualityRuleTagDao;
    @Mock
    private QualityTagDao qualityTagDao;
    @Mock
    private QualityAnalyticsDao qualityAnalyticsDao;

    private DataQualityExecutionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DataQualityExecutionServiceImpl(projectService, qualityExecutionDao,
                qualityRuleExecutionDao, qualityIssueHandlingDao, qualityMonitorDao,
                qualityMonitorTagDao, qualityRuleDao, qualityRuleTagDao, qualityTagDao,
                qualityAnalyticsDao, new DataQualityRuleSupport());
    }

    @Test
    void listRuleExecutionsReturnsUnionOfCurrentRuleAndMonitorTags() {
        QualityRuleExecutionRow row = new QualityRuleExecutionRow();
        row.setId(1L);
        row.setRuleId(101L);
        row.setRuleName("行数规则");
        row.setMonitorId(201L);
        row.setMonitorName("执行监控");
        Page<QualityRuleExecutionRow> page = new Page<>(1, 20);
        page.setRecords(Collections.singletonList(row));
        page.setTotal(1);
        when(qualityRuleExecutionDao.queryRuleExecutionPage(any(), anyLong(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), eq(7L),
                any(), any())).thenReturn(page);

        QualityRuleTagPO ruleTag = new QualityRuleTagPO();
        ruleTag.setRuleId(101L);
        ruleTag.setTagId(1L);
        when(qualityRuleTagDao.queryByRuleIds(1001L, Collections.singletonList(101L)))
                .thenReturn(Collections.singletonList(ruleTag));
        QualityMonitorTagPO monitorTag = new QualityMonitorTagPO();
        monitorTag.setMonitorId(201L);
        monitorTag.setTagId(2L);
        when(qualityMonitorTagDao.queryByMonitorIds(1001L, Collections.singletonList(201L)))
                .thenReturn(Collections.singletonList(monitorTag));
        when(qualityTagDao.queryByProjectCode(1001L))
                .thenReturn(Arrays.asList(tag(1L, "规则标签"), tag(2L, "监控标签")));

        PageInfo<DataQualityRunRecordVO> result = service.listRuleExecutions(user(), 1001L, 1, 20,
                null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, 7L, null, null);

        assertEquals(1, result.getTotalList().size());
        assertEquals(2, result.getTotalList().get(0).getTags().size());
        assertEquals("规则标签", result.getTotalList().get(0).getTags().get(0).getTagName());
        assertEquals("监控标签", result.getTotalList().get(0).getTags().get(1).getTagName());
    }

    private static QualityTagPO tag(long id, String name) {
        QualityTagPO tag = new QualityTagPO();
        tag.setId(id);
        tag.setProjectCode(1001L);
        tag.setTagName(name);
        return tag;
    }

    private static User user() {
        User user = new User();
        user.setId(7);
        user.setUserName("tester");
        return user;
    }
}
