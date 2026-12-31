package io.yak.ops.datasource2.kafka;

import io.yak.ops.datasource2.connector.BaseDataSource;
import io.yak.ops.datasource2.connector.BasePropertiesMetadata;
import io.yak.ops.datasource2.connector.PropertyEntry;
import io.yak.ops.datasource2.connector.capability.Capability;

public final class KafkaDataSource extends BaseDataSource {

    public KafkaDataSource() {
        super("kafka", new BasePropertiesMetadata(
                new PropertyEntry("bootstrap.servers", true, false),
                new PropertyEntry("security.protocol", false, false)), Capability.MESSAGING);
    }
}
