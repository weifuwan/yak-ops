import type { DimensionFieldRecord } from "@/service/data-modeling/models/dimension-modeling";
import type { ModelingRecord } from "@/service/data-modeling/shared/types";

export type IndicatorKind = "DERIVATIVE" | "COMPOSITE";
export type IndicatorChoice = { kind: IndicatorKind; record: ModelingRecord };

export function indicatorKey(kind: IndicatorKind, id: string) {
  return kind + ":" + id;
}

export function submitted(record: ModelingRecord) {
  return record.submit === true || record.submit === "true" || record.submit === 1;
}

export function splitIds(value: unknown) {
  return String(value || "").split(/[,，]/).map((id) => id.trim()).filter(Boolean);
}

export function indicatorToField(choice: IndicatorChoice, atom?: ModelingRecord): DimensionFieldRecord {
  const { kind, record } = choice;
  const id = String(record.id || "");
  const fieldName = String(record.enShortName || "").trim();
  const version = Number(record.currentVersion);
  if (!id || !fieldName || fieldName.length > 50 || !submitted(record) || !Number.isInteger(version) || version < 1) {
    throw new Error("指标名称或提交版本无效：" + (fieldName || id));
  }
  const calculateFunction = String(atom?.calculateFunction || "").toUpperCase();
  const integral = kind === "DERIVATIVE" && ["COUNT", "RANK"].includes(calculateFunction);
  const decimal = atom?.decimalNumber == null || atom.decimalNumber === "" ? 6 : Number(atom.decimalNumber);
  const scale = Number.isInteger(decimal) && decimal >= 0 && decimal <= 30 ? decimal : 6;
  return {
    tempId: "indicator-" + indicatorKey(kind, id),
    fieldName,
    cnName: String(record.cnName || fieldName),
    dataType: integral ? "BIGINT" : "DECIMAL",
    ...(integral ? {} : { fieldPrecision: 38, fieldScale: kind === "COMPOSITE" ? 6 : scale }),
    fieldType: "MEASUREMENT",
    primaryFlag: false,
    notNull: false,
    unitId: kind === "DERIVATIVE" && atom?.unitId ? String(atom.unitId) : undefined,
    remark: String(record.remark || ""),
    indicatorId: id,
    indicatorType: kind,
    indicatorVersion: version,
  };
}

export function mergeIndicatorFields(fields: DimensionFieldRecord[], additions: DimensionFieldRecord[]) {
  const names = new Set(fields.map((field) => field.fieldName.trim().toLowerCase()).filter(Boolean));
  const keys = new Set(fields.filter((field) => field.indicatorId && field.indicatorType)
    .map((field) => indicatorKey(field.indicatorType!, field.indicatorId!)));
  for (const field of additions) {
    const name = field.fieldName.trim().toLowerCase();
    const key = indicatorKey(field.indicatorType!, field.indicatorId!);
    if (keys.has(key)) throw new Error("指标已导入：" + field.fieldName);
    if (names.has(name)) throw new Error("字段名称冲突：" + field.fieldName);
    keys.add(key);
    names.add(name);
  }
  return [...fields, ...additions];
}
