import assert from "node:assert/strict";
import { test } from "node:test";
import { indicatorToField, mergeIndicatorFields, splitIds } from "../apps/web/app/data-modeling/models/dimension-modeling/workbench/components/indicator-import/indicator-import-utils.ts";

const record = { id: "metric-1", enShortName: "visit_cnt", cnName: "就诊人数", submit: true, currentVersion: 2 };

test("derived counts retain reference and use BIGINT", () => {
  const field = indicatorToField({ kind: "DERIVATIVE", record }, { calculateFunction: "COUNT", unitId: "person" });
  assert.equal(field.dataType, "BIGINT");
  assert.equal(field.fieldType, "MEASUREMENT");
  assert.equal(field.indicatorVersion, 2);
  assert.equal(field.indicatorId, "metric-1");
  assert.equal(field.unitId, "person");
});

test("decimal defaults and composite types", () => {
  const field = indicatorToField({ kind: "DERIVATIVE", record }, { calculateFunction: "SUM", decimalNumber: 2 });
  assert.equal(field.fieldPrecision, 38);
  assert.equal(field.fieldScale, 2);
  assert.equal(indicatorToField({ kind: "COMPOSITE", record }).fieldScale, 6);
});

test("drafts, missing versions, and oversized field names are rejected", () => {
  for (const invalid of [{ ...record, submit: false }, { ...record, currentVersion: null }, { ...record, enShortName: "a".repeat(51) }]) {
    assert.throws(() => indicatorToField({ kind: "DERIVATIVE", record: invalid }));
  }
});

test("existing field names and references cannot be overwritten", () => {
  const field = indicatorToField({ kind: "DERIVATIVE", record });
  assert.throws(() => mergeIndicatorFields([field], [field]));
  assert.throws(() => mergeIndicatorFields([{ fieldName: "VISIT_CNT", dataType: "STRING" }], [field]));
  assert.throws(() => mergeIndicatorFields([], [field, { ...field, fieldName: "other" }]));
  assert.deepEqual(mergeIndicatorFields([], [field]), [field]);
  assert.deepEqual(splitIds("a, b，c"), ["a", "b", "c"]);
});
