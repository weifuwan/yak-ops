package org.apache.flink.cdc.connectors.postgres.source.offset;

import org.apache.flink.cdc.connectors.base.source.metrics.SourceOffset;
import org.apache.flink.cdc.connectors.base.source.metrics.SourceOffsetResolver;
import org.apache.flink.cdc.connectors.postgres.source.offset.PostgresOffset;

import java.math.BigInteger;
import java.util.Map;

/** Resolves PostgreSQL WAL LSN values into an unsigned byte position. */
public class PostgresSourceOffsetResolver implements SourceOffsetResolver {

    @Override
    public SourceOffset resolve(Map<String, ?> sourcePartition, Map<String, ?> sourceOffset) {
        if (sourceOffset == null || sourceOffset.get("lsn") == null) {
            return null;
        }
        try {
            String lsn = PostgresOffset.of(sourceOffset).getLsn().toString();
            String[] parts = lsn.split("/", -1);
            if (parts.length != 2) {
                return null;
            }
            BigInteger high = new BigInteger(parts[0], 16);
            BigInteger low = new BigInteger(parts[1], 16);
            BigInteger bytePosition = high.shiftLeft(32).add(low);
            return new SourceOffset(
                    "WAL_LSN",
                    SourceOffset.partitionKey(sourcePartition),
                    lsn,
                    bytePosition.toString(),
                    "WAL_BYTES");
        } catch (RuntimeException exception) {
            return null;
        }
    }
}
