import assert from "node:assert/strict";
import { test } from "node:test";

import {
  applyFormProposalPatch,
  captureFormProposalSnapshot,
  mergeFormProposalDefinition,
  sanitizeFormProposalDefinition,
} from "../apps/web/app/data-sync/editor/form-proposal-patch.ts";

test("applies allowlisted scalar and route patches immutably", () => {
  const source = {
    source: { type: "mysql", "datasource-id": "src", tables: "orders", "scan.startup.mode": "initial" },
    sink: { type: "doris", "datasource-id": "dst" },
    route: [{ "source-table": "orders", "sink-table": "ods.orders" }],
    pipeline: { "execution.runtime-mode": "streaming", parallelism: 2 },
    transform: [{ projection: "*", filter: "" }],
  };

  const result = applyFormProposalPatch(source, [
    { path: "/sink/datasource-id", value: "dst_prod" },
    { path: "/route/0/sink-table", value: "dwd.orders" },
    { path: "/pipeline/parallelism", value: 4 },
  ]);

  assert.equal(result.sink["datasource-id"], "dst_prod");
  assert.equal(result.route[0]["sink-table"], "dwd.orders");
  assert.equal(result.pipeline.parallelism, 4);
  assert.equal(source.sink["datasource-id"], "dst");
  assert.equal(source.route[0]["sink-table"], "ods.orders");
});

test("rejects sensitive and non-allowlisted paths", () => {
  const source = { source: { password: "secret", type: "mysql" } };
  assert.throws(
    () => applyFormProposalPatch(source, [{ path: "/source/password", value: "changed" }]),
    /未授权字段/,
  );
  assert.throws(
    () => applyFormProposalPatch(source, [{ path: "/source/type/constructor", value: "x" }]),
    /未授权字段/,
  );
});

test("rejects invalid array indices and missing configuration fields", () => {
  const source = { route: [{ "sink-table": "ods.orders" }] };
  assert.throws(
    () => applyFormProposalPatch(source, [{ path: "/route/2/sink-table", value: "dwd.orders" }]),
    /不存在/,
  );
});

test("captures only allowlisted values for before-and-after proposal diffs", () => {
  const values = captureFormProposalSnapshot({
    source: { type: "mysql", "datasource-id": "src", password: "do-not-capture" },
    sink: { type: "doris", "datasource-id": "dst" },
    route: [{ "source-table": "orders", "sink-table": "ods.orders" }],
    pipeline: { "execution.runtime-mode": "streaming", parallelism: 2 },
    transform: [{ projection: "*", filter: "" }],
  });

  assert.equal(values["/sink/datasource-id"], "dst");
  assert.equal(values["/route/0/sink-table"], "ods.orders");
  assert.equal(values["/pipeline/parallelism"], 2);
  assert.equal(Object.keys(values).some((path) => path.includes("password")), false);
});

test("restores safe editor snapshots while retaining sensitive current values", () => {
  const current = {
    source: { type: "mysql", password: "keep-current-secret", tables: "persisted" },
    sink: { type: "doris", password: "keep-current-sink-secret" },
  };
  const snapshot = sanitizeFormProposalDefinition({
    source: { type: "postgres", password: "must-not-store", tables: "unsaved" },
    sink: { type: "starrocks", password: "must-not-store-either" },
  });
  const restored = mergeFormProposalDefinition(current, snapshot);

  assert.equal(restored.source.type, "postgres");
  assert.equal(restored.source.tables, "unsaved");
  assert.equal(restored.source.password, "keep-current-secret");
  assert.equal(restored.sink.type, "starrocks");
  assert.equal(restored.sink.password, "keep-current-sink-secret");
  assert.equal("password" in snapshot.source, false);
});
