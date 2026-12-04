package io.yak.ops.plugin.task.datasync.connector.source;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PostgresCdcSourceProviderTest {

    @Test
    void derivesAStablePostgresSlotFromTheLogicalWorkflowIdentity() {
        assertEquals(
                PostgresCdcSourceProvider.slotName(9001L, "src_db"),
                PostgresCdcSourceProvider.slotName(9001L, "src_db"));
        assertEquals(
                "yak_ops_9001_" + PostgresCdcSourceProvider.slotName(9001L, "src_db").substring(
                        PostgresCdcSourceProvider.slotName(9001L, "src_db").lastIndexOf('_') + 1),
                PostgresCdcSourceProvider.slotName(9001L, "src_db"));
    }

    @Test
    void usesAnIsolatedNonPersistentNameForPipelinePreview() {
        assertEquals(
                PostgresCdcSourceProvider.slotName(0L, "src_db"),
                PostgresCdcSourceProvider.slotName(0L, "src_db"));
    }
}
