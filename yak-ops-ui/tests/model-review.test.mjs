import assert from "node:assert/strict";
import test from "node:test";
import { changes } from "../apps/web/app/data-modeling/components/review/changes.ts";

test("compares physical columns by stable identity across rename, removal and addition", () => {
  const snapshot = JSON.stringify({
    table: { tableName: "orders", director: "old", submit: true },
    fields: [{id:"1", fieldName:"amount", dataType:"INT"}, {id:"2", fieldName:"voided"}],
  });
  const diff = changes({
    snapshot, current:{tableName:"orders",director:"alice",submit:false},
    fields:[{id:"1", fieldName:"total", dataType:"BIGINT"}, {id:"3", fieldName:"created_at"}],
  });
  assert.deepEqual(diff.map(row=>[row.key,row.action]), [
    ["total / 字段名","修改"],["total / 类型","修改"],["created_at","新增"],["voided","删除"],
  ]);
});

test("reports indicator formula changes without audit metadata", () => {
  const snapshot = JSON.stringify({computeExpr:"a+b", updateBy:"alice", id:"1"});
  assert.deepEqual(changes({snapshot,current:{computeExpr:"a-b",updateBy:"bob",id:"1"}}),
    [{key:"计算表达式", before:"a+b", after:"a-b", action:"修改"}]);
});

test("first submission can be reviewed without previous snapshots", () => {
  const diff = changes({current:{cnName:"新表"},fields:[{fieldName:"id",dataType:"INT"}]});
  assert.deepEqual(diff.map(item=>item.action),["新增","新增"]);
});
