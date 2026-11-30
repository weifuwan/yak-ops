package org.apache.flink.cdc.connectors.postgres.source.offset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigInteger;
import java.util.Map;

import org.junit.jupiter.api.Test;

class PostgresSourceOffsetResolverTest {

    private final PostgresSourceOffsetResolver resolver = new PostgresSourceOffsetResolver();

    @Test
    void resolvesWalLsnIntoUnsignedBytePosition() {
        BigInteger expected = new BigInteger("16B374D848", 16);
        var offset = resolver.resolve(
                Map.of("server", "postgres-source"),
                Map.of("lsn", expected.toString()));

        assertEquals("WAL_LSN", offset.getType());
        assertEquals("16/B374D848", offset.getDisplayValue());
        assertEquals(expected.toString(), offset.getPositionValue());
        assertEquals("WAL_BYTES", offset.getUnit());
    }

    @Test
    void ignoresOffsetsWithoutLsn() {
        assertNull(resolver.resolve(Map.of(), Map.of("txId", "10")));
    }
}
