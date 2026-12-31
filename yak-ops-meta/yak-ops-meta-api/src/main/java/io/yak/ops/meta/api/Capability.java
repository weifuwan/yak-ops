package io.yak.ops.meta.api;

/** 插件方言支持的动作，实际执行仍受项目权限及源端账号权限约束。 */
public enum Capability {
    SCHEMAS, TABLES, PRIMARY_KEYS, INDEXES, PARTITIONS, BUCKETS,
    CREATE_SCHEMA, DROP_SCHEMA, CREATE_TABLE, ADD_COLUMN, DROP_COLUMN, RENAME_TABLE, DROP_TABLE
}
