# OceanBase CDC (MySQL-compatible mode)

Source baseline: Apache Flink CDC [release-3.7.0](https://github.com/apache/flink-cdc/tree/release-3.7.0/flink-cdc-connect/flink-cdc-source-connectors/flink-connector-oceanbase-cdc) (Apache License 2.0).

The upstream connector reuses MySQL CDC. Yak Ops vendors its OceanBase SQL factory in the existing MySQL source module and ports the OceanBase heartbeat offset fix into the single shared Debezium streaming reader. This avoids shipping two classes with the same fully qualified name and preserves the existing MySQL GTID, DDL and listener fixes. The pipeline factory uses the source identifier `oceanbase`; the Flink SQL identifier is `oceanbase-cdc`.

Configure an OceanBase datasource in MySQL compatibility mode with an endpoint that supports the required JDBC queries and OceanBase Binlog Service replication protocol. OceanBase Oracle compatibility mode and the retired Log Proxy protocol are not supported. For deployment prerequisites see the [upstream connector documentation](https://github.com/apache/flink-cdc/blob/release-3.7.0/docs/content/docs/connectors/flink-sources/oceanbase-cdc.md).

The connector uses the existing MySQL CDC pipeline options, snapshot flow, and checkpointing. The OceanBase-specific heartbeat handling is enabled by the OceanBase factory only.
