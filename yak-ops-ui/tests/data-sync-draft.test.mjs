import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import { fromBackendDataSource, normalizeBackendType, toBackendType } from "../apps/web/service/datasource/adapter.ts";

import { connectorRegistry } from "../apps/web/service/data-sync/connectors/registry.ts";
import {
  readNativeDraft,
  writeNativeDraft,
} from "../apps/web/service/data-sync/native-draft.ts";
import {
  readPipelineDefinition,
  createPipelineDefinition,
  normalizePipelineDefinition,
  databaseExcludedTablePaths,
  pipelineDatabaseRoute,
  pipelineScope,
  setPipelineDatabaseExcludedTables,
  setPipelineDatabaseScope,
  setPipelineDatasource,
  setPipelineDatabaseTables,
  addPipelineSourceTables,
  setPipelineSinkDatabase,
  setPipelineSteps,
  validatePipelineDefinition,
  setPipelineSourceTable,
  setPipelineTargetTableName,
  sourceConnectorForDataSourceType,
  sinkConnectorForDataSourceType,
} from "../apps/web/service/data-sync/native-pipeline.ts";

const originalWindow = Object.getOwnPropertyDescriptor(globalThis, "window");

function installSessionStorage() {
  const values = new Map();
  const sessionStorage = {
    getItem(key) {
      return values.get(key) ?? null;
    },
    setItem(key, value) {
      values.set(key, String(value));
    },
    removeItem(key) {
      values.delete(key);
    },
    get length() {
      return values.size;
    },
    key(index) {
      return Array.from(values.keys())[index] ?? null;
    },
  };

  Object.defineProperty(globalThis, "window", {
    configurable: true,
    value: { sessionStorage },
  });
}

function restoreWindow() {
  if (originalWindow) Object.defineProperty(globalThis, "window", originalWindow);
  else delete globalThis.window;
}

afterEach(restoreWindow);

function createRealtimeDraft(targetType, sinkConnector) {
  return {
    name: "realtime-sync",
    remark: "",
    syncType: "REALTIME",
    sourceType: "MYSQL",
    targetType,
    scope: "SINGLE_TABLE",
    steps: ["SCHEMA", "FULL", "INCREMENTAL"],
    definition: {
      source: { type: "mysql" },
      sink: { type: sinkConnector },
    },
  };
}

test("normalizes datasource types at the API boundary", () => {
  for (const alias of ["POSTGRE_SQL", "POSTGRESQL", " postgres "]) {
    assert.equal(normalizeBackendType(alias), "POSTGRE_SQL");
    assert.equal(toBackendType(alias), "POSTGRESQL");
  }
  for (const type of ["MYSQL", "OCEANBASE", "ORACLE", "DB2", "DORIS", "DAMENG"]) {
    assert.equal(toBackendType(type.toLowerCase()), type);
  }
});

test("selects source and sink connectors using canonical datasource types", () => {
  for (const alias of ["POSTGRE_SQL", "POSTGRESQL", " postgres "]) {
    assert.equal(sourceConnectorForDataSourceType(alias), "postgres");
    assert.equal(sinkConnectorForDataSourceType(alias), "jdbc");
  }
  assert.equal(sourceConnectorForDataSourceType(" mysql "), "mysql");
  assert.equal(sourceConnectorForDataSourceType(" oceanbase "), "oceanbase");
  assert.equal(sourceConnectorForDataSourceType("ORACLE"), "jdbc");
  assert.equal(sinkConnectorForDataSourceType("MYSQL"), "jdbc");
  assert.equal(sinkConnectorForDataSourceType("DORIS"), "doris");
});

test("resolves connectors by direction and mode without falling back to JDBC", () => {
  const registry = connectorRegistry({
    realtimeSourceTypes: ["POSTGRESQL", "OCEANBASE", "UNKNOWN"],
    offlineSourceTypes: ["POSTGRESQL"],
    sinkTypes: ["DORIS", "UNKNOWN"],
  });
  assert.equal(registry.source("POSTGRE_SQL", "OFFLINE").type, "jdbc");
  assert.equal(registry.source("POSTGRE_SQL", "REALTIME").chunkKeyColumn, false);
  assert.equal(registry.source("OCEANBASE", "REALTIME").chunkKeyColumn, true);
  assert.equal(registry.source("MYSQL", "REALTIME"), undefined);
  assert.equal(registry.sink("POSTGRESQL"), undefined);
  assert.equal(registry.sink("DORIS").type, "doris");
  assert.equal(registry.source("UNKNOWN", "REALTIME"), undefined);
  assert.throws(() => sinkConnectorForDataSourceType("UNKNOWN"));
});

test("keeps offline JDBC definitions free of CDC schema-evolution settings", () => {
  const definition = createPipelineDefinition(["SCHEMA", "FULL"], "jdbc");
  assert.equal(definition.pipeline["schema.change.behavior"], undefined);
  assert.equal(definition.sink["exclude.schema.changes"], undefined);

  const legacy = structuredClone(definition);
  legacy.pipeline["schema.change.behavior"] = "evolve";
  legacy.sink["exclude.schema.changes"] = ["drop.table"];
  const normalized = normalizePipelineDefinition(legacy);
  assert.equal(normalized.pipeline["schema.change.behavior"], undefined);
  assert.equal(normalized.sink["exclude.schema.changes"], undefined);
});

test("uses a bounded fixed-delay restart policy for realtime pipelines", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "mysql",
  );
  const flinkConf = definition.pipeline["flink-conf"];

  assert.equal(flinkConf["restart-strategy.type"], "fixed-delay");
  assert.equal(flinkConf["restart-strategy.fixed-delay.attempts"], 3);
  assert.equal(flinkConf["restart-strategy.fixed-delay.delay"], "10s");
});

test("does not keep streaming restart settings when switching to batch mode", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "mysql",
  );
  const batchDefinition = setPipelineSteps(
    definition,
    ["SCHEMA", "FULL"],
    "mysql",
  );

  assert.equal(definition.pipeline["flink-conf"]["restart-strategy.type"], "fixed-delay");
  assert.equal(batchDefinition.pipeline["flink-conf"], undefined);
});

test("round-trips a Doris sink draft without falling back to MySQL", () => {
  installSessionStorage();
  const draft = createRealtimeDraft("DORIS", "doris");

  writeNativeDraft("draft", draft);

  const restored = readNativeDraft("draft");
  assert.equal(restored?.targetType, "DORIS");
  assert.equal(restored?.definition.sink.type, "doris");
});

test("continues to accept a MySQL data source backed by the JDBC sink connector", () => {
  installSessionStorage();
  const draft = createRealtimeDraft("MYSQL", "jdbc");

  writeNativeDraft("draft", draft);

  const restored = readNativeDraft("draft");
  assert.equal(restored?.targetType, "MYSQL");
  assert.equal(restored?.definition.sink.type, "jdbc");
});

test("rejects a draft when the selected target type and Pipeline sink disagree", () => {
  installSessionStorage();
  writeNativeDraft("draft", createRealtimeDraft("DORIS", "jdbc"));

  assert.equal(readNativeDraft("draft"), undefined);
});


const mysql = (database) => ({ dbType: "MYSQL", database });
const pg = (database, schema) => ({ dbType: "POSTGRE_SQL", database, schema });

test("uses the saved connection schema regardless of which endpoint is selected first", () => {
  const source = fromBackendDataSource({
    id: 1, type: "POSTGRESQL",
    connectionParams: JSON.stringify({ database: "postgres", schema: "chd" }),
  });
  const sink = fromBackendDataSource({ id: 2, type: "MYSQL", database: "yak_e2e_target" });
  const initial = createPipelineDefinition(["SCHEMA", "FULL", "INCREMENTAL"], "postgres");
  const withSource = setPipelineDatasource(initial, "source", source.id, source.dbType);
  const pending = setPipelineDatabaseScope(withSource, source);
  const complete = setPipelineSinkDatabase(setPipelineDatasource(pending, "sink", sink.id, sink.dbType), sink);
  const withSink = setPipelineDatasource(initial, "sink", sink.id, sink.dbType);
  const reversed = setPipelineDatabaseScope(
    setPipelineDatasource(withSink, "source", source.id, source.dbType), source, sink,
  );
  assert.deepEqual(complete, reversed);
  assert.equal(complete.source.tables, "postgres.chd.\\.*");
  assert.equal(complete.route[0]["sink-table"], "yak_e2e_target.<>");
  validatePipelineDefinition(complete, "DATABASE");
  assert.throws(() => setPipelineDatabaseExcludedTables(complete, ["postgres.public.orders"]));
  const changed = setPipelineSinkDatabase(complete, pg("warehouse", "dw"));
  assert.equal(changed.route[0]["sink-table"], "warehouse.dw.<>");
  assert.deepEqual(changed.source, complete.source);
  validatePipelineDefinition(changed, "DATABASE");
});

test("never guesses an unconfigured PostgreSQL source schema", () => {
  const def = createPipelineDefinition(["SCHEMA", "FULL", "INCREMENTAL"], "postgres");
  for (const schema of [undefined, "", "   "]) {
    assert.throws(() => setPipelineDatabaseScope(def, pg("src", schema), mysql("dst")), /Schema/);
  }
});

test("builds a PostgreSQL database-wide route without changing a MySQL target database", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "postgres",
  );
  const databaseDefinition = setPipelineDatabaseScope(
    definition,
    pg("src_db", "public"), mysql("dst_db"),
  );

  assert.equal(databaseDefinition.source.tables, "src_db.public.\\.*");
  assert.equal(databaseDefinition.route[0]["source-table"], databaseDefinition.source.tables);
  assert.equal(databaseDefinition.route[0]["sink-table"], "dst_db.<>");
  assert.equal(databaseDefinition.route[0]["replace-symbol"], "<>");
  assert.equal(pipelineScope(databaseDefinition), "DATABASE");
  assert.deepEqual(pipelineDatabaseRoute(databaseDefinition), {
    sourceDatabase: "src_db",
    targetDatabase: "dst_db",
  });
  assert.equal(sourceConnectorForDataSourceType("POSTGRE_SQL"), "postgres");

  const changedTarget = setPipelineSinkDatabase(
    databaseDefinition,
    mysql("next_db"),
  );
  assert.equal(changedTarget.route[0]["sink-table"], "next_db.<>");
  assert.deepEqual(pipelineDatabaseRoute(changedTarget), {
    sourceDatabase: "src_db",
    targetDatabase: "next_db",
  });
});

test("keeps a fixed PostgreSQL schema isolated across target changes", () => {
  const source = createPipelineDefinition(["SCHEMA", "FULL", "INCREMENTAL"], "postgres");
  source.source["datasource-id"] = "1";
  source.sink["datasource-id"] = "2";
  const sales = setPipelineDatabaseScope(source, pg("src", "sales"), mysql("dst"));
  assert.equal(sales.source.tables, "src.sales.\\.*");
  assert.throws(() => setPipelineDatabaseExcludedTables(sales, ["src.public.orders"]));
  const scoped = setPipelineDatabaseExcludedTables(sales, ["src.sales.orders"]);
  const changed = setPipelineSinkDatabase(scoped, mysql("other"));
  assert.equal(changed.source.tables, sales.source.tables);
  assert.equal(changed.source["tables.exclude"], "src.sales.orders");
  validatePipelineDefinition(changed, "DATABASE");
  const warehouse = setPipelineSinkDatabase(changed, pg("next", "reporting"));
  assert.equal(warehouse.route[0]["sink-table"], "next.reporting.<>");
  assert.deepEqual(warehouse.source, scoped.source);
  validatePipelineDefinition(warehouse, "DATABASE");
  const back = setPipelineSinkDatabase(warehouse, mysql("dst"));
  assert.deepEqual(back, scoped);
  back.route[0]["source-table"] = "src.audit.\\.*";
  assert.throws(() => validatePipelineDefinition(back, "DATABASE"));
});

test("restores historical cross-schema routes without rewriting the source", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "postgres",
  );
  definition.source.tables = "src_db.\\.*.\\.*";
  definition.source["datasource-id"] = "1";
  definition.sink["datasource-id"] = "2";
  definition.route = [{ "source-table": "src_db.(.*).(.*)", "sink-table": "dst_db.$1.$2" }];
  const databaseDefinition = readPipelineDefinition({ definition, scope: "DATABASE" });
  assert.deepEqual(databaseDefinition.route, definition.route);
  const encoded = structuredClone(definition);
  encoded.route[0]["sink-table"] = "dst_db_$1.$2";
  assert.deepEqual(readPipelineDefinition({ definition: encoded, scope: "DATABASE" }).route, encoded.route);
  encoded.route[0]["sink-table"] = "dst_db.$2";
  assert.throws(() => validatePipelineDefinition(encoded, "DATABASE"));
  assert.equal(databaseDefinition.route[0]["sink-table"], "dst_db.$1.$2");
  assert.deepEqual(pipelineDatabaseRoute(databaseDefinition), {
    sourceDatabase: "src_db",
    targetDatabase: "dst_db",
    schemaAware: true,
  });
  databaseDefinition.source["datasource-id"] = "1";
  databaseDefinition.sink["datasource-id"] = "2";
  validatePipelineDefinition(databaseDefinition, "DATABASE");

  const changedTarget = setPipelineSinkDatabase(
    databaseDefinition,
    pg("next_db", "archive"),
  );
  assert.equal(changedTarget.route[0]["sink-table"], "next_db.$1.$2");

  const selectedTable = setPipelineSourceTable(definition, {
    database: "src_db",
    schema: "sales",
    table: "orders",
  });
  const postgresTarget = setPipelineSinkDatabase(selectedTable, pg("dst_db", "sales"));
  assert.equal(postgresTarget.route[0]["sink-table"], "dst_db.sales.orders");

  const renamedTarget = setPipelineTargetTableName(
    postgresTarget,
    { database: "src_db", schema: "sales", table: "orders" },
    pg("dst_db", "sales"),
    "orders_archive",
  );
  assert.equal(renamedTarget.route[0]["sink-table"], "dst_db.sales.orders_archive");
});

test("persists and validates excluded MySQL tables for database sync", () => {
  const definition = createPipelineDefinition(["SCHEMA", "FULL", "INCREMENTAL"], "mysql");
  const databaseDefinition = setPipelineDatabaseScope(
    definition,
    mysql("src_db"), mysql("dst_db"),
  );
  const excluded = setPipelineDatabaseExcludedTables(databaseDefinition, [
    "src_db.sys_log",
    "src_db.temp_data",
  ]);

  assert.equal(excluded.source["tables.exclude"], "src_db.sys_log,src_db.temp_data");
  assert.deepEqual(databaseExcludedTablePaths(excluded), [
    "src_db.sys_log",
    "src_db.temp_data",
  ]);
  excluded.source["datasource-id"] = "1";
  excluded.sink["datasource-id"] = "2";
  validatePipelineDefinition(excluded, "DATABASE");

  const cleared = setPipelineDatabaseExcludedTables(excluded, []);
  assert.equal(cleared.source["tables.exclude"], undefined);
});

test("persists PostgreSQL exclusions with database, schema and table paths", () => {
  const definition = createPipelineDefinition(["SCHEMA", "FULL", "INCREMENTAL"], "postgres");
  const databaseDefinition = setPipelineDatabaseScope(
    definition,
    pg("src_db", "public"), mysql("dst_db"),
  );
  const excluded = setPipelineDatabaseExcludedTables(databaseDefinition, [
    "src_db.public.sys_log",
  ]);

  assert.equal(excluded.source["tables.exclude"], "src_db.public.sys_log");
  excluded.source["datasource-id"] = "1";
  excluded.sink["datasource-id"] = "2";
  validatePipelineDefinition(excluded, "DATABASE");
});

test("rejects excluded tables outside the selected source database", () => {
  const definition = createPipelineDefinition(["SCHEMA", "FULL", "INCREMENTAL"], "mysql");
  const databaseDefinition = setPipelineDatabaseScope(
    definition,
    mysql("src_db"), mysql("dst_db"),
  );

  assert.throws(() =>
    setPipelineDatabaseExcludedTables(databaseDefinition, ["other_db.sys_log"]),
  );
});

test("routes an explicitly selected PostgreSQL table to its schema-specific target database", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "postgres",
  );
  const sourceDefinition = setPipelineSourceTable(definition, {
    database: "src_db",
    schema: "public",
    table: "orders",
  });
  const mappedDefinition = setPipelineSinkDatabase(sourceDefinition, mysql("dst_db"));

  assert.equal(mappedDefinition.source.tables, "src_db.public.orders");
  assert.equal(mappedDefinition.route[0]["source-table"], "src_db.public.orders");
  assert.equal(mappedDefinition.route[0]["sink-table"], "dst_db.orders");
});

test("maps multi-table PostgreSQL sources to the configured target database", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "postgres",
  );
  const tables = [{
    database: "src_db",
    schema: "public",
    table: "employee",
  }];

  const mysqlDatabaseMapping = setPipelineDatabaseTables(
    definition,
    tables,
    mysql("target_db"),
  );
  assert.equal(mysqlDatabaseMapping.route[0]["sink-table"], "target_db.employee");

  const postgresDatabaseMapping = setPipelineDatabaseTables(
    definition,
    tables,
    pg("target_db", "public"),
  );
  assert.equal(postgresDatabaseMapping.route[0]["sink-table"], "target_db.public.employee");

  const mysqlMultiTableMapping = addPipelineSourceTables(
    definition,
    tables,
    mysql("target_db"),
  );
  assert.equal(mysqlMultiTableMapping.route[0]["sink-table"], "target_db.employee");
});

test("routes PostgreSQL source schemas without changing a MySQL sink database", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "postgres",
  );
  const source = {
    database: "src_db",
    schema: "public",
    table: "employee",
  };
  const selected = setPipelineSourceTable(definition, source);
  const configured = setPipelineSinkDatabase(selected, mysql("yak_e2e_target"));

  assert.equal(configured.route[0]["sink-table"], "yak_e2e_target.employee");
  const renamed = setPipelineTargetTableName(
    configured,
    source,
    mysql("yak_e2e_target"),
    "employee_copy",
  );
  assert.equal(renamed.route[0]["sink-table"], "yak_e2e_target.employee_copy");
});

test("maps PostgreSQL source schemas to a PostgreSQL target schema without database suffixes", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "postgres",
  );
  const selected = setPipelineSourceTable(definition, {
    database: "src_db",
    schema: "public",
    table: "employee",
  });
  const configured = setPipelineSinkDatabase(selected, pg("target_db", "warehouse"));

  assert.equal(configured.route[0]["sink-table"], "target_db.warehouse.employee");
});

test("creates, validates and restores an OceanBase realtime sync draft", () => {
  installSessionStorage();
  assert.equal(sourceConnectorForDataSourceType("OCEANBASE"), "oceanbase");
  const steps = ["SCHEMA", "FULL", "INCREMENTAL"];
  const definition = setPipelineDatabaseScope(
    createPipelineDefinition(steps, "oceanbase"), { dbType: "OCEANBASE", database: "src_db" }, mysql("dst_db"),
  );
  const excluded = setPipelineDatabaseExcludedTables(definition, ["src_db.sys_log"]);
  excluded.source["datasource-id"] = "1";
  excluded.sink["datasource-id"] = "2";
  validatePipelineDefinition(excluded, "DATABASE");
  assert.equal(excluded.source.type, "oceanbase");
  assert.equal(excluded.source["scan.startup.mode"], "initial");
  assert.equal(excluded.source["tables.exclude"], "src_db.sys_log");
  const draft = { ...createRealtimeDraft("MYSQL", "jdbc"), sourceType: "OCEANBASE",
    scope: "DATABASE", definition: excluded };
  writeNativeDraft("draft", draft);
  assert.equal(readNativeDraft("draft")?.definition.source.type, "oceanbase");
  assert.equal(setPipelineSteps(excluded, ["SCHEMA", "INCREMENTAL"], "oceanbase")
    .source["scan.startup.mode"], "latest-offset");
});
