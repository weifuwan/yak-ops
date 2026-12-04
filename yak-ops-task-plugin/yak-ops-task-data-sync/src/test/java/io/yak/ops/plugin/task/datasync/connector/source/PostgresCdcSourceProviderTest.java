package io.yak.ops.plugin.task.datasync.connector.source;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PostgresCdcSourceProviderTest {

    @Test
    void derivesAStableDatabaseScopedSlotFromTheLogicalWorkflowIdentity() {
        String slot = PostgresCdcSourceProvider.slotName(9001L, "src_db");

        assertEquals(slot, PostgresCdcSourceProvider.slotName(9001L, "src_db"));
        assertNotEquals(slot, PostgresCdcSourceProvider.slotName(9001L, "analytics"));
        assertTrue(slot.matches("[a-z0-9_]{1,63}"));
    }

    @Test
    void usesAnIsolatedNonPersistentNameForPipelinePreview() {
        String previewSlot = PostgresCdcSourceProvider.slotName(0L, "src_db");

        assertTrue(previewSlot.startsWith("yak_ops_preview_"));
        assertTrue(previewSlot.matches("[a-z0-9_]{1,63}"));
    }
}
