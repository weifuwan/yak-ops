# JDBC Pipeline Sink

The JDBC pipeline sink follows Flink CDC's `DataSink` / `MetadataApplier` contract
and reuses Flink JDBC Connector 3.3.0-1.20 for statement execution, batching,
flush and retry. The first database-specific implementation is MySQL.

## Modules

- `yak-ops-cdc-pipeline-connector-jdbc-core`: CDC Sink V2 adapter, table writer,
  JDBC dialect SPI, catalog API, output-format builder and row converter.
- `yak-ops-cdc-pipeline-connector-jdbc-mysql`: MySQL dialect, catalog, type mapping,
  SQL generation and dialect provider.
- `yak-ops-cdc-pipeline-connector-jdbc-source`: bounded JDBC Pipeline Source factory,
  source wrapper and its Factory service declaration.
- `yak-ops-cdc-pipeline-connector-jdbc`: shaded JDBC Sink/runtime assembly.

The standalone distribution places the JDBC source module JAR beside the shaded JDBC
JAR under `plugins/cdc/jdbc`. Both JARs are loaded by one isolated
`ConnectorPluginClassLoader`, so the source and sink share the plugin's private
runtime without moving JDBC dependencies onto the application classpath.

## Execution model

```text
DataChangeEvent -> JdbcWriter -> JdbcTableWriter
                                  -> JdbcOutputFormatBuilder
                                  -> JdbcRowConverter / JdbcBatchStatementExecutor
                                  -> Flink JdbcOutputFormat
SchemaChangeEvent -> JdbcMetadataApplier -> JdbcCatalog -> JdbcDialect (DDL SQL)
```

- `JdbcWriter` coordinates table-scoped writers and flushes.
- Each table-scoped writer owns its Flink JDBC output format and a dedicated
  `SimpleJdbcConnectionProvider` when constructed from normal JDBC connection
  options. Schema changes close and rebuild only that table's format.
- `JdbcTableWriterRegistry` limits DML connections / scheduled flush workers:
  `write.max-open-tables` defaults to 32 **per Sink subtask**. On exceeding
  the limit, the least recently used table is flushed and closed before a new
  table writer is opened. A failed flush or close fails the task rather than
  silently discarding buffered data. Catalog's `connection.pool.size` applies
  to metadata/DDL connections and does not control DML writer count.
- `JdbcDialect` generates SQL but does not open connections. `JdbcCatalog`
  owns metadata lookup and the DDL execution connection; `getTableSchema()`
  reads the target schema using JDBC metadata. MySQL Connector/J's `databaseTerm`
  determines whether the target database is passed as the catalog or the schema.
- `JdbcRowConverter` is provided by each dialect and binds typed CDC row
  values and typed SQL NULLs to JDBC statement parameters. MySQL has a converter
  for local-zoned TIMESTAMP JDBC binding. `jdbc.properties.*` is forwarded to
  the DML JDBC connection options.
- This sink currently provides **at-least-once** semantics, not XA exactly-once.
  The existing CDC event reduction and unkeyed-table behavior are unchanged.

## Running

Example: [mysql-to-mysql.yaml](examples/mysql-to-mysql.yaml).
The target database must exist before first execution. Target table creation is
handled by `JdbcMetadataApplier` when a `CreateTableEvent` is applied and the
database user has DDL permissions. Existing target tables are not automatically
rewritten by `CREATE TABLE IF NOT EXISTS`.

Build from repository root (without running tests):

```bash
bash mvnw -B -ntp -f yak-ops-cdc/pom.xml -pl :yak-ops-cdc-pipeline-connector-jdbc-core,:yak-ops-cdc-pipeline-connector-jdbc-mysql -am -DskipTests compile
```

Run the targeted JDBC tests manually (they are intentionally excluded from the
normal backend CI):

```bash
bash mvnw -B -ntp -f yak-ops-cdc/pom.xml -pl :yak-ops-cdc-pipeline-connector-jdbc-core,:yak-ops-cdc-pipeline-connector-jdbc-mysql -am -Dtest=RichJdbcOutputFormatLifecycleTest,JdbcTableWriterRegistryTest,JdbcSinkConfigTest,JdbcConnectionFactoryTest,JdbcOutputFormatBuilderTest,DefaultJdbcRowConverterTest,MySqlCatalogTest,MySqlJdbcDialectFactoryTest,JdbcWriterTypeBindingTest,BatchedStatementExecutorTest,EventRecordSerializationSchemaTest,MySqlDialectTest -Dsurefire.failIfNoSpecifiedTests=false test
```

To include the live MySQL catalog test, first load
[mysql-catalog-fixture.sql](yak-ops-cdc-pipeline-connector-jdbc-mysql/src/test/resources/mysql-catalog-fixture.sql)
into an empty MySQL test instance. Set `JDBC_CATALOG_TEST_URL` to a JDBC URL
with `yak_catalog_source` as its default database and set `JDBC_CATALOG_TEST_USER`
and `JDBC_CATALOG_TEST_PASSWORD` before running the command above.

The CDC connector is based on the JDBC Pipeline Sink from Apache Flink CDC
[PR #3916](https://github.com/apache/flink-cdc/pull/3916), with Yak Ops
changes for Flink 1.20.3 and the refactored writer architecture.
