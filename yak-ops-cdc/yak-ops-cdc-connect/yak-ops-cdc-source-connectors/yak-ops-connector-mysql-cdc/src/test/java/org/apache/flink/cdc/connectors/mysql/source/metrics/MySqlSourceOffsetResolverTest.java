package org.apache.flink.cdc.connectors.mysql.source.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigInteger;
import java.util.Map;

import org.junit.jupiter.api.Test;

class MySqlSourceOffsetResolverTest {

    private final MySqlSourceOffsetResolver resolver = new MySqlSourceOffsetResolver();

    @Test
    void resolvesBinlogFileAndPositionIntoMonotonicLogicalCoordinate() {
        var offset = resolver.resolve(
                Map.of("server", "mysql-source"),
                Map.of("file", "mysql-bin.000123", "pos", 456789L));

        assertEquals("BINLOG", offset.getType());
        assertEquals("mysql-bin.000123:456789", offset.getDisplayValue());
        assertEquals(
                new BigInteger("123").shiftLeft(32).add(BigInteger.valueOf(456789L)).toString(),
                offset.getPositionValue());
        assertEquals("server=mysql-source", offset.getSourceKey());
        assertEquals("BINLOG_COORDINATE", offset.getUnit());
    }

    @Test
    void ignoresOffsetsWithoutAValidBinlogFileOrPosition() {
        assertNull(resolver.resolve(Map.of(), Map.of("file", "mysql-bin", "pos", 100L)));
        assertNull(resolver.resolve(Map.of(), Map.of("file", "mysql-bin.000001", "pos", "invalid")));
        assertNull(resolver.resolve(Map.of(), Map.of("file", "mysql-bin.000001", "pos", 4_294_967_296L)));
    }
}
