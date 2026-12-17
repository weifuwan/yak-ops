# OceanBase CDC Source

Upstream: [Apache Flink CDC release-3.7.0, flink-connector-oceanbase-cdc](https://github.com/apache/flink-cdc/tree/release-3.7.0/flink-cdc-connect/flink-cdc-source-connectors/flink-connector-oceanbase-cdc). All upstream source and test files are retained.

The upstream reader `io.debezium.connector.mysql.MySqlStreamingChangeEventSource` is preserved verbatim in `src/upstream/java` (not compiled). Yak Ops already provides this exact FQN in its MySQL CDC module. The executable reader is shared with MySQL and includes the upstream OceanBase heartbeat-offset fix gated by the OceanBase factory; this preserves the existing GTID, DDL and listener fixes and avoids conflicting bytecode. The SQL factory and upstream tests are in the normal Maven source roots.

The OceanBase pipeline JAR is deployed beside the MySQL CDC pipeline JAR under `plugins/cdc/mysql` because the factories share the MySQL reader. Both JARs are loaded by the same isolated connector classloader. The SQL identifier is `oceanbase-cdc`; the pipeline source identifier is `oceanbase`.

Only MySQL compatibility mode with OceanBase Binlog Service is supported for CDC sources.
