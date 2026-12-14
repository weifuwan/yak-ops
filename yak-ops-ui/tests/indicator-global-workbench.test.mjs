import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

const read = (path) => readFileSync(new URL("../apps/web/" + path, import.meta.url), "utf8");
const root = "app/data-modeling/indicators/";
const workbench = read(root + "workbench/index.tsx");
const workspace = read(root + "workbench/components/workspace/indicator-workspace.tsx");
const tabs = read(root + "workbench/hooks/use-indicator-tabs.ts");

test("all indicator kinds share the tab bar, editor host and close menu", () => {
  assert.doesNotMatch(workbench, /visibleTabs|visibleActiveTab|tab\.kind === activeKind/);
  assert.equal((workbench.match(/tabs=\{tabs\.tabs\}/g) || []).length, 3);
  assert.equal((workbench.match(/activeTabKey=\{tabs\.activeTabKey\}/g) || []).length, 2);
  assert.equal((workbench.match(/getTabKeysToClose=\{tabs\.getTabKeysToClose\}/g) || []).length, 2);
  assert.match(workbench, /active=\{activeKind === kind\}/);
  assert.match(workspace, /tabs\.map\(\(tab\)/);
  assert.match(workspace, /INDICATOR_PAGE_REGISTRY\[tab\.kind\]\.TabContent/);
  assert.match(workspace, /isActive \? "flex" : "hidden"/);
});

test("dirty tabs are protected on close and external navigation, not sidebar navigation", () => {
  assert.match(tabs, /closingKeys\.includes\(tab\.key\) && tab\.dirty/);
  assert.match(tabs, /setPendingClose\(\{ keys: closingKeys, dirtyTitles \}\)/);
  assert.match(workbench, /hasDirtyTabs\.current = tabs\.tabs\.some\(\(tab\) => tab\.dirty\)/);
  assert.match(workbench, /nextPath\?\.startsWith\("\/kimball\/indicators\/"\)\) return undefined/);
  assert.match(read("context/leave-guard-context.tsx"), /warning\(nextLocation\.pathname\)/);
  assert.match(read(root + "index.tsx"), /key=\{String\(currentWorkspace\.id\)\}/);
  assert.match(read("app/layout/workspace-switcher.tsx"), /await confirmLeave\(\)/);
  assert.match(read("app/layout/workspace-create-dialog.tsx"), /await confirmLeave\(\)/);
});
