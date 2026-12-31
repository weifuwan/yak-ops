package io.yak.ops.datasource2.ssh;

import io.yak.ops.datasource2.connector.BaseDataSource;
import io.yak.ops.datasource2.connector.BasePropertiesMetadata;
import io.yak.ops.datasource2.connector.PropertyEntry;
import io.yak.ops.datasource2.connector.capability.Capability;

public final class SshDataSource extends BaseDataSource {

    public SshDataSource() {
        super("ssh", new BasePropertiesMetadata(
                new PropertyEntry("host", true, false),
                new PropertyEntry("port", true, false),
                new PropertyEntry("username", true, false),
                new PropertyEntry("password", false, true),
                new PropertyEntry("privateKey", false, true)), Capability.REMOTE_SHELL);
    }
}
