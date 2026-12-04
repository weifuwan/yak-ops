package io.yak.ops.plugin.task.datasync.connector.source;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PostgresCdcSourceProviderTest {

    @Test
    void derivesAStablePostgresSlotFromTheLogicalWorkflowIdentity() {
        assertEquals("yak_ops_9001", PostgresCdcSourceProvider.slotName(9001L));
        assertEquals("yak_ops_9001", PostgresCdcSourceProvider.slotName(9001L));
    }

    @Test
    void usesAnIsolatedNonPersistentNameForPipelinePreview() {
        assertEquals("yak_ops_preview", PostgresCdcSourceProvider.slotName(0L));
    }
}
