# Yak Ops JDBC Source

The JDBC source is a bounded Flink Source for offline full-table reads. It is intentionally separate from the MySQL and PostgreSQL CDC sources: it reads existing rows and does not tail binlog/WAL or produce ongoing updates.

## Pipeline configuration

```yaml
source:
  type: jdbc
  url: jdbc:postgresql://localhost:5432/app
  driver-name: org.postgresql.Driver
  username: app
  password: ${secret}
  tables: public.orders,public.customers
  scan.fetch-size: 1000
  scan.batch-size: 1024
  scan.split-size: 100000
  scan.query-timeout: 0

pipeline:
  execution.runtime-mode: BATCH
  parallelism: 4
```

Yak Ops task definitions do not persist inline connection credentials. The data-sync task resolves the datasource ID and injects the JDBC URL, driver class, username and password only when building the executable Pipeline.

## V1 behavior

- Reads explicit one-table or multi-table selections.
- Uses JDBC DatabaseMetaData for columns, primary keys and table discovery.
- A single numeric primary key is range-split using MIN/MAX/COUNT. The maximum number of splits is bounded by four times the configured Pipeline parallelism.
- Range planning uses an exact `COUNT(*)` to honor the target split size; `scan.query-timeout` also bounds this query. Very large tables can still incur count-query cost.
- Tables without a single numeric primary key use one split.
- `scan.fetch-size` defaults to 1000 and controls the JDBC driver's fetch hint; `scan.batch-size` defaults to 1024 and controls records returned to Flink; `scan.split-size` defaults to 100000.
- `scan.query-timeout` is measured in seconds and applies to split-discovery and split-read SQL; 0 (default) disables the per-query timeout.
- Rows are emitted as INSERT DataChangeEvents. Existing Pipeline Route, Transform and JDBC Sink behavior is reused.
- Field projection, filtering and primary-key declarations remain in the existing `transform` configuration. The source does not introduce another field-mapping model.

## Recovery and consistency

The reader uses Flink's `SingleThreadMultiplexSourceReaderBase` and connector-base split fetcher. Readers request one split at a time and request another after the current split finishes, allowing faster readers to take more work. JDBC I/O runs on the fetcher thread, while the mailbox thread emits bounded batches and advances the active split's last emitted numeric key only after the event is accepted by the output. Each reader reuses its JDBC connection across successful splits and closes it when the reader shuts down or a split fails. Reader checkpoints include active and queued splits; enumerator checkpoints include unassigned and returned splits plus split-discovery completion state.

A failed split is not retried indefinitely inside the reader: its JDBC resources are closed and the failure is surfaced to Flink's restart strategy. Reused connections are checked before the next split and re-established when invalid. JDBC has no portable connection-establishment timeout, so driver-specific connect-timeout properties remain part of the JDBC URL or driver configuration.

New checkpoints use explicit version-2 serializers for splits and enumerator state. Version-1 Java-serialized split and enumerator payloads are still readable, so existing savepoints can be restored after the package refactor.

Recovery is split-level and At-Least-Once. A split without a numeric primary key is replayed from its beginning after failure, so a target should use idempotent writes where duplicate rows are not acceptable.

Independent JDBC connections do not share a global snapshot by default. Concurrent source-table updates can therefore be observed at different times by different splits. V1 does not claim cross-split snapshot consistency.

## Package responsibilities

- `config`: immutable source configuration.
- `source.connection`: JDBC driver loading and source connection creation.
- `source.catalog`: source-side metadata discovery and schema mapping.
- `source.dialect`: database dialect SPI, ServiceLoader discovery and vendor implementations.
- `split`, `enumerator`, `reader`: split planning, checkpoint state, JDBC reads and record emission.

The source-side Catalog and connection factory deliberately live below `source.*`. This keeps
their class names separate from the JDBC Pipeline Sink's target Catalog and pooled connection
factory when both connectors are assembled into the same shaded connector JAR.

MySQL, PostgreSQL and Oracle have explicit dialect/catalog providers. Unknown JDBC drivers
use the generic JDBC metadata implementation. Vendor-specific type mapping, identifier quoting,
catalog/schema lookup and cursor transaction behavior are selected through the dialect SPI.

## Deliberate V1 exclusions

- CDC, binlog/WAL, incremental polling and streaming runtime mode.
- Database-wide wildcard discovery and automatic future-table inclusion.
- Custom SQL, joins, subqueries and SQL-based split rewriting.
- String/composite-key range splitting and database-specific snapshot export.
- A separate transform or field-mapping configuration.
