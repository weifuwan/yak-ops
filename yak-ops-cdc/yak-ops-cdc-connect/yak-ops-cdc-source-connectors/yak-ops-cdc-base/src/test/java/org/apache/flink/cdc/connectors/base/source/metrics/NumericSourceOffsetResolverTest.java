package org.apache.flink.cdc.connectors.base.source.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;

import org.junit.jupiter.api.Test;

class NumericSourceOffsetResolverTest {

    @Test
    void resolvesOracleStyleScnFromConfiguredOffsetKey() {
        SourceOffsetResolver resolver = new NumericSourceOffsetResolver("SCN", "scn", "SCN");

        SourceOffset offset = resolver.resolve(
                Map.of("server", "oracle-source"),
                Map.of("scn", "123456789"));

        assertEquals("SCN", offset.getType());
        assertEquals("SCN: 123456789", offset.getDisplayValue());
        assertEquals("123456789", offset.getPositionValue());
        assertEquals("SCN", offset.getUnit());
    }

    @Test
    void ignoresMissingOrInvalidNumericPositions() {
        SourceOffsetResolver resolver = new NumericSourceOffsetResolver("SCN", "scn", "SCN");

        assertNull(resolver.resolve(Map.of(), Map.of("commit_scn", "123")));
        assertNull(resolver.resolve(Map.of(), Map.of("scn", "invalid")));
    }
}
