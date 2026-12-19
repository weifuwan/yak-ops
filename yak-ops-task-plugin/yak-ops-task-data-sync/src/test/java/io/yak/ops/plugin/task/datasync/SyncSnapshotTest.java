package io.yak.ops.plugin.task.datasync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Scope;
import io.yak.ops.plugin.task.datasync.definition.SyncSnapshot;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

class SyncSnapshotTest {

    @Test
    void changingTablesInOneDatabaseDoesNotChangeReplicationIdentity() {
        SyncSnapshot original = new SyncSnapshot(parameters("sales.orders"));
        assertTrue(original.sameSource(new SyncSnapshot(parameters("sales.users,sales.products"))));
        assertFalse(original.sameSource(new SyncSnapshot(parameters("archive.orders"))));
        ObjectNode changed = parameters("sales.orders");
        ((ObjectNode) changed.path("definition").path("source")).put("datasource-id", "2");
        assertFalse(original.sameSource(new SyncSnapshot(changed)));
    }

    @Test
    void explicitDatabaseScopeTakesPrecedenceOverLegacyTableInference() {
        ObjectNode parameters = parameters("sales.orders,sales.products");
        assertEquals(Scope.MULTI_TABLE, new SyncSnapshot(parameters).scope());
        parameters.put("scope", "DATABASE");
        assertEquals(Scope.DATABASE, new SyncSnapshot(parameters).scope());
    }

    private static ObjectNode parameters(String tables) {
        ObjectNode parameters = JsonNodeFactory.instance.objectNode();
        parameters.putObject("definition").putObject("source")
                .put("type", "jdbc").put("datasource-id", "1").put("tables", tables);
        return parameters;
    }
}
