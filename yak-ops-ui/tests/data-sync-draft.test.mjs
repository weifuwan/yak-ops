import assert from "node:assert/strict";
import { afterEach, test } from "node:test";

import {
  readNativeDraft,
  writeNativeDraft,
} from "../apps/web/service/data-sync/native-draft.ts";
import {
  createPipelineDefinition,
  pipelineDatabaseRoute,
  pipelineScope,
  setPipelineDatabaseScope,
  setPipelineSinkDatabase,
  setPipelineSourceTable,
  sourceConnectorForDataSourceType,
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


test("builds a PostgreSQL database-wide route with schema-specific target databases", () => {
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

  assert.equal(databaseDefinition.source.tables, "src_db.\\\\.*.\\\\.*");
  assert.equal(databaseDefinition.route[0]["source-table"], "src_db.(.*).(.*)");
  assert.equal(databaseDefinition.route[0]["sink-table"], "dst_db_$1.$2");
  assert.equal(pipelineScope(databaseDefinition), "DATABASE");
  assert.deepEqual(pipelineDatabaseRoute(databaseDefinition), {
    sourceDatabase: "src_db",
    targetDatabase: "dst_db",
    schemaAware: true,
  });
  assert.equal(sourceConnectorForDataSourceType("POSTGRE_SQL"), "postgres");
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
  assert.equal(mappedDefinition.route[0]["sink-table"], "dst_db_public.orders");
});
