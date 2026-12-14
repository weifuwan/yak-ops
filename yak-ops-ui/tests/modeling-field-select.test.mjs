import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

const root = "../apps/web/app/data-modeling/";
const read = (path) => readFileSync(new URL(root + path, import.meta.url), "utf8");
const base = "models/dimension-modeling/workbench/components/";
const grid = read(base + "field-spreadsheet/field-spreadsheet.tsx");
const select = read(base + "field-spreadsheet/field-grid-select.tsx");
const editor = read(base + "dimension-editor.tsx");
const modifier = read("indicators/modifier/form/modifier-editor-fields.tsx");

test("populated dropdowns do not show empty content", () => {
  assert.match(select, /visibleOptions.length > 0 \? undefined/);
  assert.match(select, /emptyContent=\{emptyContent\}/);
  assert.match(modifier, /emptyContent=\{options.length === 0 \?/);
});

test("references support searching, clearing and independent option status", () => {
  assert.match(select, /<SelectSearch/);
  assert.match(select, /onChange\(""\)/);
  assert.match(select, /selected\?\.label \|\| value \|\| placeholder/);
  for (const key of ["fieldStdId", "codeStdId", "unitId"]) {
    assert.ok(grid.includes("status={optionStatus?." + key + "}"));
    assert.ok(grid.includes(key + ": value || undefined"));
  }
  assert.equal((editor.match(/optionStatus=\{fieldOptionStatus\}/g) || []).length, 2);
  assert.match(select, /选项加载失败/);
  assert.match(select, /正在加载选项/);
});

test("dropdown keyboard and paste events do not navigate or modify the grid", () => {
  assert.equal((grid.match(/!event.currentTarget.contains\(target\)/g) || []).length, 3);
  assert.match(grid, /target.closest\('\[role="combobox"\], button\[aria-haspopup="listbox"\]'\)/);
});
