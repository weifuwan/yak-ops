import test from "node:test";
import assert from "node:assert/strict";
import { fromBackendDataSource, toBackendDataSource, toBackendConnectionTest } from "../apps/web/service/datasource/adapter.ts";

const params = {
  host: "localhost",
  port: 5432,
  database: "warehouse",
  schema: " ods ",
  username: "postgres",
  password: "test",
  properties: { sslmode: "require" },
};

test("PostgreSQL saves and tests the optional default schema", () => {
  const payload = { name: "warehouse", environment: "DEVELOP", dbType: "POSTGRE_SQL", connectionParams: params };
  assert.equal(toBackendDataSource(payload).schema, "ods");
  assert.equal(toBackendConnectionTest(payload.dbType, params).schema, "ods");
  assert.equal(toBackendConnectionTest(payload.dbType, { ...params, schema: "" }).schema, "");
  assert.equal("schema" in toBackendDataSource({ ...payload, dbType: "MYSQL" }), false);
});

test("PostgreSQL restores schema from detail and stored connection JSON", () => {
  const detail = fromBackendDataSource({ type: "POSTGRESQL", schema: "ods", database: "warehouse" });
  const list = fromBackendDataSource({
    type: "POSTGRESQL",
    connectionParams: JSON.stringify({ database: "warehouse", schema: "ods" }),
  });
  for (const record of [detail, list]) {
    assert.equal(record.schema, "ods");
    assert.equal(JSON.parse(record.originalJson).schema, "ods");
  }
});

test("legacy PostgreSQL properties survive without a configured schema", () => {
  const record = fromBackendDataSource({ type: "POSTGRESQL", other: { currentSchema: "legacy,public" } });
  assert.equal(record.schema, "");
  assert.equal(JSON.parse(record.originalJson).properties.currentSchema, "legacy,public");
});
