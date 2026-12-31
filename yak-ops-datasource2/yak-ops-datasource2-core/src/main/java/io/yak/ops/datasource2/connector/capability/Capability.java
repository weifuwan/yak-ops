package io.yak.ops.datasource2.connector.capability;

/** Protocols declared by a provider, independent of permissions and driver availability. */
public enum Capability {
    SQL,
    ICEBERG,
    MESSAGING,
    REMOTE_SHELL
}
