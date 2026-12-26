package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.api.dto.dataquality.DataQualityTagAssignmentRequest;
import io.yak.ops.api.dto.dataquality.DataQualityTagRequest;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.vo.DataQualityTagVO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityMonitorTagPO;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.entity.QualityRuleTagPO;
import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityMonitorTagDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleTagDao;
import io.yak.ops.dao.repository.quality.QualityTagDao;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DataQualityTagServiceImplTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private QualityTagDao qualityTagDao;
    @Mock
    private QualityRuleTagDao qualityRuleTagDao;
    @Mock
    private QualityMonitorTagDao qualityMonitorTagDao;
    @Mock
    private QualityRuleDao qualityRuleDao;
    @Mock
    private QualityMonitorDao qualityMonitorDao;

    private DataQualityTagServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DataQualityTagServiceImpl(projectService, qualityTagDao, qualityRuleTagDao,
                qualityMonitorTagDao, qualityRuleDao, qualityMonitorDao, new DataQualityRuleSupport());
    }

    @Test
    void createsTagAndRejectsDuplicateName() {
        when(qualityTagDao.queryByName(1001L, "核心监控")).thenReturn(null);
        DataQualityTagRequest request = new DataQualityTagRequest();
        request.setTagName(" 核心监控 ");
        request.setColor("#ff0000");

        DataQualityTagVO created = service.createTag(user(), 1001L, request);

        assertEquals("核心监控", created.getTagName());
        assertEquals("#ff0000", created.getColor());
        verify(qualityTagDao).insert(any(QualityTagPO.class));

        QualityTagPO existing = new QualityTagPO();
        existing.setId(9L);
        existing.setProjectCode(1001L);
        existing.setTagName("核心监控");
        when(qualityTagDao.queryByName(1001L, "核心监控")).thenReturn(existing);
        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createTag(user(), 1001L, request));
        assertTrue(exception.getMessage().contains("同名标签"));
    }

    @Test
    void deletesTagAndItsRelations() {
        QualityTagPO tag = tag(10L, "核心");
        when(qualityTagDao.queryByIdAndProjectCode(10L, 1001L)).thenReturn(tag);
        when(qualityTagDao.deleteByIdAndProjectCode(10L, 1001L)).thenReturn(true);

        service.deleteTag(user(), 1001L, 10L);

        verify(qualityRuleTagDao).deleteByTagId(1001L, 10L);
        verify(qualityMonitorTagDao).deleteByTagId(1001L, 10L);
        verify(qualityTagDao).deleteByIdAndProjectCode(10L, 1001L);
    }

    @Test
    void updatesRuleTagsWithAddRemoveAndSkipsExistingRelations() {
        DataQualityTagAssignmentRequest request = assignment(
                Arrays.asList(1L, 2L), Arrays.asList(10L, 11L), Collections.singletonList(12L));
        when(qualityTagDao.queryByIdsAndProjectCode(anyCollection(), anyLong()))
                .thenReturn(Arrays.asList(tag(10L, "tag10"), tag(11L, "tag11"), tag(12L, "tag12")));
        QualityRulePO rule1 = new QualityRulePO();
        rule1.setId(1L);
        QualityRulePO rule2 = new QualityRulePO();
        rule2.setId(2L);
        when(qualityRuleDao.queryByIdsAndProjectCode(Arrays.asList(1L, 2L), 1001L))
                .thenReturn(Arrays.asList(rule1, rule2));
        QualityRuleTagPO existing = new QualityRuleTagPO();
        existing.setRuleId(1L);
        existing.setTagId(10L);
        when(qualityRuleTagDao.queryByRuleIds(1001L, Arrays.asList(1L, 2L)))
                .thenReturn(Collections.singletonList(existing));

        service.updateRuleTags(user(), 1001L, request);

        verify(qualityRuleTagDao).deleteByRuleIdsAndTagIds(1001L, Arrays.asList(1L, 2L),
                Collections.singletonList(12L));
        ArgumentCaptor<Collection<QualityRuleTagPO>> captor = collectionCaptor();
        verify(qualityRuleTagDao).insertBatch(captor.capture());
        Collection<QualityRuleTagPO> inserted = captor.getValue();
        assertEquals(3, inserted.size());
        assertEquals(2, inserted.stream().filter(item -> item.getRuleId() == 2L).count());
    }

    @Test
    void updatesMonitorTagsAndValidatesProjectOwnership() {
        DataQualityTagAssignmentRequest request = assignment(
                Collections.singletonList(5L), Collections.singletonList(10L), null);
        when(qualityTagDao.queryByIdsAndProjectCode(anyCollection(), anyLong()))
                .thenReturn(Collections.singletonList(tag(10L, "tag10")));
        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setId(5L);
        when(qualityMonitorDao.queryByIdsAndProjectCode(Collections.singletonList(5L), 1001L))
                .thenReturn(Collections.singletonList(monitor));
        when(qualityMonitorTagDao.queryByMonitorIds(1001L, Collections.singletonList(5L)))
                .thenReturn(Collections.emptyList());

        service.updateMonitorTags(user(), 1001L, request);

        ArgumentCaptor<Collection<QualityMonitorTagPO>> captor = collectionCaptor();
        verify(qualityMonitorTagDao).insertBatch(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertEquals(10L, captor.getValue().iterator().next().getTagId().longValue());

        when(qualityMonitorDao.queryByIdsAndProjectCode(Collections.singletonList(5L), 1001L))
                .thenReturn(Collections.emptyList());
        assertThrows(ServiceException.class, () -> service.updateMonitorTags(user(), 1001L, request));
    }

    private static DataQualityTagAssignmentRequest assignment(List<Long> ids, List<Long> addTagIds,
                                                              List<Long> removeTagIds) {
        DataQualityTagAssignmentRequest request = new DataQualityTagAssignmentRequest();
        request.setIds(ids);
        request.setAddTagIds(addTagIds);
        request.setRemoveTagIds(removeTagIds);
        return request;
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

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T> ArgumentCaptor<Collection<T>> collectionCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(Collection.class);
    }
}
