import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import { normalizeBackendType, toBackendType } from "../apps/web/service/datasource/adapter.ts";

import {
  readNativeDraft,
  writeNativeDraft,
} from "../apps/web/service/data-sync/native-draft.ts";
import {
  createPipelineDefinition,
  normalizePipelineDefinition,
  databaseExcludedTablePaths,
  pipelineDatabaseRoute,
  pipelineScope,
  setPipelineDatabaseExcludedTables,
  setPipelineDatabaseScope,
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


test("builds a PostgreSQL database-wide route without changing a MySQL target database", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "postgres",
  );
  const databaseDefinition = setPipelineDatabaseScope(
    definition,
    "src_db",
    "dst_db",
    "postgres",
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
    "next_db",
    "MYSQL",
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
  const sales = setPipelineDatabaseScope(source, "src", "dst", "postgres", "MYSQL", "sales");
  assert.equal(sales.source.tables, "src.sales.\\.*");
  assert.throws(() => setPipelineDatabaseExcludedTables(sales, ["src.public.orders"]));
  const scoped = setPipelineDatabaseExcludedTables(sales, ["src.sales.orders"]);
  const changed = setPipelineSinkDatabase(scoped, "other", "MYSQL");
  assert.equal(changed.source.tables, sales.source.tables);
  assert.equal(changed.source["tables.exclude"], "src.sales.orders");
  validatePipelineDefinition(changed, "DATABASE");
  const pg = setPipelineSinkDatabase(changed, "next", "POSTGRESQL");
  assert.equal(pg.route[0]["sink-table"], "next.$1.$2");
  validatePipelineDefinition(pg, "DATABASE");
  pg.route[0]["sink-table"] = "next.$2";
  assert.throws(() => validatePipelineDefinition(pg, "DATABASE"));
  const legacy = structuredClone(pg);
  legacy.route[0]["sink-table"] = "next_$1.$2";
  const restored = setPipelineSinkDatabase(legacy, "dst", "MYSQL");
  assert.equal(restored.route[0]["sink-table"], "dst_$1.$2");
  assert.equal(restored.source.tables, pg.source.tables);
  validatePipelineDefinition(restored, "DATABASE");
  const mysql = setPipelineSinkDatabase(pg, "dst", "MYSQL");
  assert.equal(mysql.source.tables, "src.public.\\.*");
  assert.equal(mysql.source["tables.exclude"], undefined);
  validatePipelineDefinition(mysql, "DATABASE");
  mysql.route[0]["source-table"] = sales.source.tables;
  assert.throws(() => validatePipelineDefinition(mysql, "DATABASE"));
});

test("preserves PostgreSQL source schemas when PostgreSQL is the JDBC sink", () => {
  const definition = createPipelineDefinition(
    ["SCHEMA", "FULL", "INCREMENTAL"],
    "postgres",
  );
  const databaseDefinition = setPipelineDatabaseScope(
    definition,
    "src_db",
    "dst_db",
    "postgres",
    "POSTGRE_SQL",
  );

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
    "next_db",
    "POSTGRESQL",
  );
  assert.equal(changedTarget.route[0]["sink-table"], "next_db.$1.$2");

  const selectedTable = setPipelineSourceTable(definition, {
    database: "src_db",
    schema: "sales",
    table: "orders",
  });
  const postgresTarget = setPipelineSinkDatabase(selectedTable, "dst_db", "POSTGRE_SQL");
  assert.equal(postgresTarget.route[0]["sink-table"], "dst_db.sales.orders");

  const renamedTarget = setPipelineTargetTableName(
    postgresTarget,
    { database: "src_db", schema: "sales", table: "orders" },
    "dst_db",
    "orders_archive",
    "POSTGRE_SQL",
  );
  assert.equal(renamedTarget.route[0]["sink-table"], "dst_db.sales.orders_archive");
});

test("persists and validates excluded MySQL tables for database sync", () => {
  const definition = createPipelineDefinition(["SCHEMA", "FULL", "INCREMENTAL"], "mysql");
  const databaseDefinition = setPipelineDatabaseScope(
    definition,
    "src_db",
    "dst_db",
    "mysql",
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
    "src_db",
    "dst_db",
    "postgres",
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
    "src_db",
    "dst_db",
    "mysql",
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
  const mappedDefinition = setPipelineSinkDatabase(sourceDefinition, "dst_db");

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
    "target_db",
    "MYSQL",
  );
  assert.equal(mysqlDatabaseMapping.route[0]["sink-table"], "target_db.employee");

  const postgresDatabaseMapping = setPipelineDatabaseTables(
    definition,
    tables,
    "target_db",
    "POSTGRE_SQL",
  );
  assert.equal(postgresDatabaseMapping.route[0]["sink-table"], "target_db.public.employee");

  const mysqlMultiTableMapping = addPipelineSourceTables(
    definition,
    tables,
    "target_db",
    "MYSQL",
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
  const configured = setPipelineSinkDatabase(selected, "yak_e2e_target", "MYSQL");

  assert.equal(configured.route[0]["sink-table"], "yak_e2e_target.employee");
  const renamed = setPipelineTargetTableName(
    configured,
    source,
    "yak_e2e_target",
    "employee_copy",
    "MYSQL",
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
  const configured = setPipelineSinkDatabase(selected, "target_db", "POSTGRE_SQL");

  assert.equal(configured.route[0]["sink-table"], "target_db.public.employee");
});

test("creates, validates and restores an OceanBase realtime sync draft", () => {
  installSessionStorage();
  assert.equal(sourceConnectorForDataSourceType("OCEANBASE"), "oceanbase");
  const steps = ["SCHEMA", "FULL", "INCREMENTAL"];
  const definition = setPipelineDatabaseScope(
    createPipelineDefinition(steps, "oceanbase"), "src_db", "dst_db", "oceanbase",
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
