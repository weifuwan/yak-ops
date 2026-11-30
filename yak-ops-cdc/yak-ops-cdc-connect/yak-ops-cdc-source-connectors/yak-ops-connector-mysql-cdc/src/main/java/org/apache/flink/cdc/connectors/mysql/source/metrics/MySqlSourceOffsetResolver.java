package org.apache.flink.cdc.connectors.mysql.source.metrics;

import org.apache.flink.cdc.connectors.base.source.metrics.SourceOffset;
import org.apache.flink.cdc.connectors.base.source.metrics.SourceOffsetResolver;

import java.math.BigInteger;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolves MySQL binlog file and position into an ordered logical coordinate. */
public class MySqlSourceOffsetResolver implements SourceOffsetResolver {

    private static final Pattern FILE_SEQUENCE = Pattern.compile("(\\d+)$");
    private static final BigInteger FILE_STRIDE = BigInteger.ONE.shiftLeft(32);

    @Override
    public SourceOffset resolve(Map<String, ?> sourcePartition, Map<String, ?> sourceOffset) {
        if (sourceOffset == null) {
            return null;
        }
        Object fileValue = sourceOffset.get("file");
        Object positionValue = sourceOffset.get("pos");
        if (fileValue == null || positionValue == null) {
            return null;
        }

        String file = fileValue.toString();
        Matcher matcher = FILE_SEQUENCE.matcher(file);
        if (!matcher.find()) {
            return null;
        }

        try {
            BigInteger fileSequence = new BigInteger(matcher.group(1));
            BigInteger position = new BigInteger(positionValue.toString());
            if (fileSequence.signum() < 0 || position.signum() < 0
                    || position.compareTo(FILE_STRIDE) >= 0) {
                return null;
            }
            BigInteger logicalPosition = fileSequence.multiply(FILE_STRIDE).add(position);
            return new SourceOffset(
                    "BINLOG",
                    SourceOffset.partitionKey(sourcePartition),
                    file + ":" + position,
                    logicalPosition.toString(),
                    "BINLOG_COORDINATE");
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
