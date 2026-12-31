package io.yak.ops.datasource2.iceberg;

import io.yak.ops.datasource2.connector.BaseDataSource;
import io.yak.ops.datasource2.connector.BasePropertiesMetadata;
import io.yak.ops.datasource2.connector.PropertyEntry;
import io.yak.ops.datasource2.connector.capability.Capability;

public final class IcebergDataSource extends BaseDataSource {

    public IcebergDataSource() {
        super("iceberg", new BasePropertiesMetadata(
                new PropertyEntry("catalog-backend", true, false),
                new PropertyEntry("uri", false, false),
                new PropertyEntry("warehouse", false, false)), Capability.ICEBERG);
    }
}
