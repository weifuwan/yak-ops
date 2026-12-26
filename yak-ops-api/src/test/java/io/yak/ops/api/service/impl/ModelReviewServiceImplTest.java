package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ModelAsset;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.context.ProjectCodeContext;
import io.yak.ops.common.enums.UserType;
import io.yak.ops.dao.entity.*;
import io.yak.ops.dao.entity.enums.DorisDataModelEnum;
import io.yak.ops.dao.repository.ProjectDao;
import io.yak.ops.dao.repository.ProjectUserDao;
import io.yak.ops.dao.repository.modeling.*;
import io.yak.ops.modeling.api.dto.dimension.DimensionDorisPublishDTO;
import io.yak.ops.modeling.api.dto.dimension.DimensionTableDTO;
import io.yak.ops.modeling.api.vo.dimension.DimensionTableVO;
import io.yak.ops.modeling.application.service.AtomIndicatorService;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ModelReviewServiceImplTest {

    @Mock private ProjectDao projects;
    @Mock private ProjectUserDao memberships;
    @Mock private ModelReviewDao reviews;
    @Mock private ModelEditorDao editors;
    @Mock private DimensionTableDao tables;
    @Mock private DimensionDorisPublishDao publishes;
    @Mock private VersionManagementDao versions;
    @Mock private ModelingAssetDao assets;
    @Mock private AtomIndicatorService atoms;
    @InjectMocks private ModelReviewServiceImpl service;

    private final User member = new User();
    private final User owner = new User();
    private final ModelReviewPO review = new ModelReviewPO();
    private final DimensionTablePO table = new DimensionTablePO();

    @BeforeEach
    void setUp() {
        ProjectCodeContext.setProjectCode(42L);
        owner.setId(1);
        owner.setUserName("owner");
        owner.setUserType(UserType.GENERAL_USER);
        member.setId(2);
        member.setUserName("alice");
        member.setUserType(UserType.GENERAL_USER);
        when(projects.queryByCode(42L)).thenReturn(Project.builder().id(8).code(42L).userId(1).build());
        table.setId("orders");
        table.setDirector("alice");
        review.setId("review");
        review.setOwnerId(2);
        review.setReviewState("DRAFT");
        review.setRevision("revision-1");
    }

    @AfterEach
    void clear() {
        ProjectCodeContext.clear();
    }

    private void membership(int perm) {
        ProjectUser relation = new ProjectUser();
        relation.setId(15);
        relation.setPerm(perm);
        when(memberships.queryProjectRelation(8, 2)).thenReturn(relation);
    }

    private void existingTable() {
        when(tables.queryOne(any())).thenReturn(table);
        when(reviews.queryOne(any())).thenReturn(review);
    }

    @Test
    void writableProjectMemberIsNotAnAdministrator() {
        membership(Constants.AUTHORIZE_WRITABLE_PERM);
        Map<String, Boolean> role = service.access(member, 42L);
        assertTrue(role.get("write"));
        assertFalse(role.get("admin"));
        assertTrue(service.access(owner, 42L).get("admin"));
        assertThrows(ServiceException.class,
                () -> service.verifyPublish(member, "orders", new DimensionDorisPublishDTO()));
    }

    @Test
    void readOnlyOwnerCannotEdit() {
        existingTable();
        membership(Constants.READ_PERMISSION);
        assertThrows(ServiceException.class,
                () -> service.edit(member, ModelAsset.TABLE, "orders", null, () -> fail("write")));
    }

    @Test
    void ownerComesFromTheSession() {
        membership(Constants.AUTHORIZE_WRITABLE_PERM);
        when(tables.queryOne(any())).thenReturn(table);
        when(reviews.insert(any())).thenReturn(1);
        DimensionTableDTO dto = new DimensionTableDTO();
        dto.setDirector("owner");
        service.create(member, ModelAsset.TABLE, dto, () -> "orders", id -> id);
        ArgumentCaptor<ModelReviewPO> saved = ArgumentCaptor.forClass(ModelReviewPO.class);
        verify(reviews).insert(saved.capture());
        assertEquals(member.getId(), saved.getValue().getOwnerId());
        assertEquals("alice", dto.getDirector());
    }

    @Test
    void displayNameDoesNotGrantLegacyOwnership() {
        membership(Constants.AUTHORIZE_WRITABLE_PERM);
        when(tables.queryOne(any())).thenReturn(table);
        when(reviews.insert(any())).thenReturn(1);
        assertThrows(ServiceException.class,
                () -> service.edit(member, ModelAsset.TABLE, "orders", null, () -> fail("legacy write")));
    }

    @Test
    void memberSubmissionFreezesDraftWithoutCreatingAnApprovedVersion() {
        existingTable();
        membership(Constants.AUTHORIZE_WRITABLE_PERM);
        when(reviews.update(any(), any())).thenReturn(1);
        DimensionTableVO pending = new DimensionTableVO();
        pending.setCnName("订单");
        assertSame(pending, service.submit(member, ModelAsset.TABLE, "orders",
                () -> fail("premature approval"), () -> pending));
        verifyNoInteractions(versions);
        review.setReviewState("PENDING");
        assertThrows(ServiceException.class,
                () -> service.edit(member, ModelAsset.TABLE, "orders", null, () -> fail("frozen")));
        assertThrows(IllegalArgumentException.class,
                () -> service.decide(owner, ModelAsset.TABLE, "orders", "stale", true, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> service.decide(owner, ModelAsset.TABLE, "orders", "revision-1", false, " ", null));
    }

    @Test
    void checksEveryIdBeforeBatchDeletion() {
        existingTable();
        membership(Constants.AUTHORIZE_WRITABLE_PERM);
        DimensionTablePO other = new DimensionTablePO();
        other.setId("other");
        ModelReviewPO otherReview = new ModelReviewPO();
        otherReview.setOwnerId(3);
        otherReview.setReviewState("DRAFT");
        when(tables.queryOne(any())).thenReturn(table, other);
        when(reviews.queryOne(any())).thenReturn(review, otherReview);
        AtomicBoolean deleted = new AtomicBoolean();
        assertThrows(ServiceException.class, () -> service.delete(member, ModelAsset.TABLE,
                Arrays.asList("orders", "other"), () -> deleted.getAndSet(true)));
        assertFalse(deleted.get());
    }

    @Test
    void approvalRequiresMatchingVersionAndTarget() {
        review.setReviewState("APPROVED");
        review.setTargetSource(4);
        review.setTargetModel("UNIQUE");
        review.setTargetDatabase("warehouse");
        review.setApprovedVersion(3);
        VersionManagementPO latest = new VersionManagementPO();
        latest.setVersionNumber(3);
        when(versions.queryOne(any())).thenReturn(latest);
        when(reviews.queryOne(any())).thenReturn(review);
        DimensionDorisPublishDTO dto = new DimensionDorisPublishDTO();
        dto.setVersionNumber(2);
        dto.setTableModel(DorisDataModelEnum.UNIQUE);
        dto.setDatasourceId(7);
        assertThrows(IllegalArgumentException.class, () -> service.verifyPublish(owner, "orders", dto));
        dto.setVersionNumber(3);
        assertThrows(ServiceException.class, () -> service.verifyPublish(owner, "orders", dto));
        dto.setDatasourceId(4);
        service.verifyPublish(owner, "orders", dto);
        assertEquals("warehouse", dto.getApprovedDatabase());
    }

    @Test
    void indicatorApprovalUsesTheSameFrozenRevision() {
        AtomIndicatorPO indicator = new AtomIndicatorPO();
        indicator.setId("amount");
        review.setReviewState("PENDING");
        when(assets.<ModelingBasePO>queryOne(eq("atom-indicator"), any())).thenReturn(indicator);
        when(reviews.queryOne(any())).thenReturn(review);
        when(reviews.update(any(), any())).thenReturn(1);
        VersionManagementPO version = new VersionManagementPO();
        version.setVersionNumber(1);
        when(versions.queryOne(any())).thenReturn(version);
        service.decide(owner, ModelAsset.ATOM, "amount", "revision-1", true, null, null);
        verify(atoms).submit("amount", "owner");
    }
}
