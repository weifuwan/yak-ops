package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import io.yak.ops.api.service.ModelAsset;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.enums.UserType;
import io.yak.ops.dao.entity.DimensionTablePO;
import io.yak.ops.dao.entity.Project;
import io.yak.ops.dao.entity.ProjectUser;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.VersionManagementPO;
import io.yak.ops.dao.repository.ProjectDao;
import io.yak.ops.dao.repository.ProjectUserDao;
import io.yak.ops.dao.repository.modeling.DimensionDorisPublishDao;
import io.yak.ops.dao.repository.modeling.DimensionTableDao;
import io.yak.ops.dao.repository.modeling.VersionManagementDao;

import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ModelAssetServiceImplTest {

    @Mock private ProjectDao projects;
    @Mock private ProjectUserDao memberships;
    @Mock private DimensionTableDao tables;
    @Mock private DimensionDorisPublishDao publishes;
    @Mock private VersionManagementDao versions;
    @InjectMocks private ModelAssetServiceImpl service;

    @Test
    void usesWorkspaceWriteAccess() {
        User member = new User();
        member.setId(2);
        member.setUserType(UserType.GENERAL_USER);
        when(projects.queryByCode(42L)).thenReturn(Project.builder().id(8).code(42L).userId(1).build());
        ProjectUser relation = new ProjectUser();
        when(memberships.queryProjectRelation(8, 2)).thenReturn(relation);
        relation.setPerm(Constants.READ_PERMISSION);
        assertFalse(service.access(member, 42L).get("write"));
        relation.setPerm(Constants.AUTHORIZE_WRITABLE_PERM);
        assertTrue(service.access(member, 42L).get("write"));
        assertFalse(service.access(member, 42L).get("admin"));
    }

    @Test
    void blocksChangesDuringPublication() {
        DimensionTablePO table = new DimensionTablePO();
        table.setId("orders");
        when(tables.queryOne(any())).thenReturn(table);
        when(publishes.queryCount(any())).thenReturn(1L);
        assertThrows(IllegalArgumentException.class,
                () -> service.write(ModelAsset.TABLE, "orders", () -> fail("write")));
    }

    @Test
    void requiresAllTablesInCurrentWorkspace() {
        DimensionTablePO table = new DimensionTablePO();
        table.setId("orders");
        when(tables.queryOne(any())).thenReturn(table).thenReturn(null);
        assertThrows(IllegalArgumentException.class,
                () -> service.writeTables(Arrays.asList("orders", "other"), () -> fail("delete")));
    }

    @Test
    void rejectsStaleOrMissingVersion() {
        VersionManagementPO latest = new VersionManagementPO();
        latest.setVersionNumber(3);
        when(versions.queryOne(any())).thenReturn(latest);
        assertThrows(IllegalArgumentException.class, () -> service.requireCurrentVersion("orders", 2));
        assertThrows(IllegalArgumentException.class, () -> service.requireCurrentVersion("orders", null));
        service.requireCurrentVersion("orders", 3);
    }
}
