# JDBC Pipeline Sink

The JDBC pipeline sink follows Flink CDC's `DataSink` / `MetadataApplier` contract
and reuses Flink JDBC Connector 3.3.0-1.20 for statement execution, batching,
flush and retry. MySQL and PostgreSQL are supported as JDBC Sink targets.

## Modules

- `yak-ops-cdc-pipeline-connector-jdbc-core`: CDC Sink V2 adapter, table writer,
  JDBC dialect SPI, catalog API, output-format builder and row converter.
- `yak-ops-cdc-pipeline-connector-jdbc-mysql`: MySQL dialect, catalog, type mapping,
  SQL generation and dialect provider.
- `yak-ops-cdc-pipeline-connector-jdbc-postgres`: PostgreSQL dialect, catalog,
  type mapping, SQL generation, timezone-aware row converter and JDBC driver.
- `yak-ops-cdc-pipeline-connector-jdbc-source`: bounded JDBC Pipeline Source factory,
  source wrapper and its Factory service declaration.
- `yak-ops-cdc-pipeline-connector-jdbc`: shaded JDBC Sink/runtime assembly.

The standalone distribution places the JDBC source module JAR beside the shaded JDBC
JAR under `plugins/cdc/jdbc`. Both JARs are loaded by one isolated
`ConnectorPluginClassLoader`, so the source and sink share the plugin's private
runtime without moving JDBC dependencies onto the application classpath.

## Execution model

```text
DataChangeEvent -> JdbcWriter -> JdbcTableWriterRegistry -> JdbcTableWriter
                                                           -> JdbcOutputFormatBuilder
                                                           -> BatchedStatementExecutor
                                                           -> Flink JdbcOutputFormat
SchemaChangeEvent -> JdbcMetadataApplier -> JdbcCatalog -> JdbcDialect (DDL SQL)
```

- `JdbcWriter` owns the Sink Subtask lifecycle, serializes writes and coordinates
  one scheduled flush worker for all open table writers. Per-table Flink output
  formats have their own interval scheduler disabled, avoiding one timer thread
  per table.
- Each table writer owns its prepared statements and borrows one connection from
  the Subtask's shared Hikari pool. Closing or evicting a table writer returns the
  connection to that pool.
- `write.max-open-tables` defaults to 32 per Sink subtask. Its effective limit is
  capped by `connection.pool.size`, so the writer registry cannot hold more
  table connections than the pool can provide. LRU eviction flushes and closes
  the least recently used writer before opening another table. A failed flush or
  close fails the task rather than silently discarding buffered data.
- `connection.pool.size` controls the DML pool created per Sink subtask. The
  Catalog owns a separate pool with the same configured upper bound for metadata
  and DDL operations; it is not one global process-wide connection limit.
- `JdbcDialect` generates SQL but does not open connections. `JdbcCatalog`
  owns metadata lookup and DDL execution; `getTableSchema()` reads the target
  schema using JDBC metadata. MySQL Connector/J's `databaseTerm` determines
  whether the target database is passed as the catalog or the schema. PostgreSQL
  uses the database selected by the JDBC URL and the `public` schema for the
  editor's current `database.table` route format; an explicit three-part route
  can preserve a target schema.
- `JdbcRowConverter` is provided by each dialect and binds typed CDC row
  values and typed SQL NULLs to JDBC statement parameters. MySQL has a converter
  for local-zoned TIMESTAMP JDBC binding; PostgreSQL binds timezone-aware values
  as JDBC `OffsetDateTime`. `jdbc.properties.*` is forwarded to the DML
  connection pool.
- `BatchedStatementExecutor` reduces changes by primary key. If the Upsert
  batch succeeds and the Delete batch fails, the retry resumes at the failed
  stage instead of submitting the successful Upsert batch again.
- `numCommittedRecords` counts CDC records whose table flush completed
  successfully. It is not the number of distinct keys or the net number of
  physical rows changed in the target table.

## Default value conversion

The MySQL dialect converts PostgreSQL source default expressions through an
AST-based whitelist. It supports string, numeric and boolean literals, nullable
`NULL`, `CURRENT_TIMESTAMP`, `CURRENT_DATE`, `CURRENT_TIME`, `now()`, and
compatible PostgreSQL literal casts such as `::character varying`, `::date`
and `::uuid`. Timestamp functions retain the CDC column's fractional precision
when the source expression does not specify one.

Unknown functions such as `nextval()`, `gen_random_uuid()` and custom functions
are not translated or copied into MySQL DDL. The default
`default-value.failure-policy=FAIL` stops schema application with the original
expression and reason. Set `default-value.failure-policy=OMIT_WITH_WARNING`
only when deliberately accepting a target column without that default; the
omission is logged. Invalid syntax and type mismatches still fail.

## Delivery and transaction semantics

This sink currently provides **at-least-once** delivery. It uses Flink JDBC's
`buildAtLeastOnce` path and does not implement `StatefulSink`,
`TwoPhaseCommittingSink`, XA transactions or checkpoint-level exactly-once.

The JDBC connection uses the driver's default auto-commit behavior. Upsert and
Delete batches are separate JDBC executions, not one atomic transaction. The
writer preserves successful batch-stage progress during an in-process retry,
but a task restart or an ambiguous network failure can replay records. Primary-key
Upsert and Delete operations therefore need to remain idempotent. Do not advertise
exactly-once delivery until a separate XA/checkpoint design has been implemented
and tested for the target database and driver.

## Running

Example: [mysql-to-mysql.yaml](examples/mysql-to-mysql.yaml).
The target database must exist before first execution. Target table creation is
handled by `JdbcMetadataApplier` when a `CreateTableEvent` is applied and the
database user has DDL permissions. Existing target tables are not automatically
rewritten by `CREATE TABLE IF NOT EXISTS`. PostgreSQL targets use the selected
database and default to the `public` schema. A three-part
`database.schema.table` route preserves an explicit target schema; that schema
must already exist. PostgreSQL upsert and delete operations require a primary key.

Build from repository root (without running tests):

```bash
bash mvnw -B -ntp -f yak-ops-cdc/pom.xml -pl :yak-ops-cdc-pipeline-connector-jdbc-core,:yak-ops-cdc-pipeline-connector-jdbc-mysql,:yak-ops-cdc-pipeline-connector-jdbc-postgres -am -DskipTests compile
```

Run the targeted JDBC tests manually (they are intentionally excluded from the
normal backend CI):

```bash
bash mvnw -B -ntp -f yak-ops-cdc/pom.xml -pl :yak-ops-cdc-pipeline-connector-jdbc-core,:yak-ops-cdc-pipeline-connector-jdbc-mysql,:yak-ops-cdc-pipeline-connector-jdbc-postgres -am -Dtest=RichJdbcOutputFormatLifecycleTest,JdbcTableWriterRegistryTest,JdbcSinkConfigTest,JdbcConnectionFactoryTest,JdbcOutputFormatBuilderTest,DefaultJdbcRowConverterTest,MySqlCatalogTest,MySqlJdbcDialectFactoryTest,PostgreSqlCatalogTest,PostgreSqlJdbcDialectFactoryTest,PostgreSqlDialectTest,JdbcWriterTypeBindingTest,BatchedStatementExecutorTest,JdbcWriterLifecycleTest,EventRecordSerializationSchemaTest,MySqlDialectTest,DefaultValueConverterTest,MySqlDefaultValueIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test
```

To include the live MySQL catalog test, first load
[mysql-catalog-fixture.sql](yak-ops-cdc-pipeline-connector-jdbc-mysql/src/test/resources/mysql-catalog-fixture.sql)
into an empty MySQL test instance. Set `JDBC_CATALOG_TEST_URL` to a JDBC URL
with `yak_catalog_source` as its default database and set `JDBC_CATALOG_TEST_USER`
and `JDBC_CATALOG_TEST_PASSWORD` before running the command above.

The CDC connector is based on the JDBC Pipeline Sink from Apache Flink CDC
[PR #3916](https://github.com/apache/flink-cdc/pull/3916), with Yak Ops
changes for Flink 1.20.3 and the refactored writer architecture.
