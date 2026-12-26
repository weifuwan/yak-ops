import type { Comparison } from "@/service/data-modeling/review";

type Values = Record<string, unknown>;
type Change = { key: string; before: string; after: string; action: string };
const ignored = new Set([
  "createBy",
  "createTime",
  "updateBy",
  "updateTime",
  "projectCode",
  "id",
  "tableId",
  "submit",
  "director",
  "schemaVersion",
]);
const labels: Record<string, string> = {
  cnName: "中文名称",
  enShortName: "英文缩写",
  tableName: "表名",
  tableType: "类型",
  remark: "描述",
  fieldName: "字段名",
  dataType: "类型",
  length: "长度",
  fieldPrecision: "精度",
  fieldScale: "小数位",
  ordinal: "顺序",
  primaryFlag: "主键",
  canNull: "可为空",
  defaultValue: "默认值",
  fieldType: "字段类型",
  domainId: "数据域",
  busProcessId: "业务过程",
  businessCaliber: "业务口径",
  computeExpr: "计算表达式",
  dwhId: "分层",
  storagePolicy: "存储策略",
  lifeCycle: "生命周期",
};
const display = (value: unknown) =>
  value == null || value === ""
    ? "—"
    : typeof value === "boolean"
      ? value
        ? "是"
        : "否"
      : typeof value === "object"
        ? JSON.stringify(value)
        : String(value);
function summarize(row: Values) {
  return Object.keys(row)
    .filter((k) => !ignored.has(k) && row[k] != null)
    .map((k) => (labels[k] || k) + " " + display(row[k]))
    .join(" · ");
}
export function changes(data: Comparison): Change[] {
  const original = data.snapshot ? JSON.parse(data.snapshot) : {};
  const rows: Change[] = [];
  const diff = (prefix: string, before: Values, after: Values) => {
    for (const key of new Set([...Object.keys(before), ...Object.keys(after)])) {
      if (ignored.has(key) || (before[key] ?? null) === (after[key] ?? null)) continue;
      rows.push({
        key: prefix + (labels[key] || key),
        before: display(before[key]),
        after: display(after[key]),
        action: before[key] == null ? "新增" : after[key] == null ? "删除" : "修改",
      });
    }
  };
  diff("", original.table ?? original, data.current);
  const prior = new Map<string, Values>(
    (original.fields || []).map((f: Values) => [String(f.id || f.fieldName), f]),
  );
  for (const field of data.fields || []) {
    const id = String(field.id || field.fieldName);
    const old = prior.get(id);
    if (old) diff(field.fieldName + " / ", old, field);
    else
      rows.push({
        key: String(field.fieldName),
        before: "—",
        after: summarize(field),
        action: "新增",
      });
    prior.delete(id);
  }
  for (const field of prior.values())
    rows.push({
      key: String(field.fieldName),
      before: summarize(field),
      after: "—",
      action: "删除",
    });
  return rows;
}
