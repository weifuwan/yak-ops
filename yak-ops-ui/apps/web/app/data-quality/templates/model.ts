import type {
  DataQualityComparisonOperator,
  DataQualityRuleTemplate,
  DataQualityRuleTemplatePayload,
  DataQualityRuleType,
  DataQualityTemplateFolder,
  DataQualityTemplateFolderPayload,
} from "@/service/data-quality";

export interface TemplateDraft {
  templateName: string;
  templateCode: string;
  description: string;
  ruleType: DataQualityRuleType;
  qualityDimension: string;
  folderId: string;
  enabled: boolean;
  sortOrder: string;
  comparisonOperator: DataQualityComparisonOperator;
  threshold: string;
  thresholdEnd: string;
  enumValuesText: string;
  customSql: string;
}

export interface FolderDraft {
  folderName: string;
  parentId: string;
  sortOrder: string;
}

const DECIMAL_PATTERN = /^-?(\d+(\.\d+)?|\.\d+)$/;
const TEMPLATE_CODE_PATTERN = /^[A-Za-z0-9_]{2,64}$/;

export function createTemplateDraft(folderId?: number): TemplateDraft {
  return {
    templateName: "",
    templateCode: "",
    description: "",
    ruleType: "TABLE_ROW_COUNT",
    qualityDimension: "",
    folderId: folderId ? String(folderId) : "",
    enabled: true,
    sortOrder: "0",
    comparisonOperator: "GT",
    threshold: "0",
    thresholdEnd: "",
    enumValuesText: "",
    customSql: "",
  };
}

export function templateToDraft(template: DataQualityRuleTemplate): TemplateDraft {
  return {
    templateName: template.templateName,
    templateCode: template.templateCode,
    description: template.description ?? "",
    ruleType: template.ruleType,
    qualityDimension: template.qualityDimension ?? "",
    folderId: template.folderId ? String(template.folderId) : "",
    enabled: template.enabled !== false,
    sortOrder: String(template.sortOrder ?? 0),
    comparisonOperator: template.comparisonOperator ?? defaultOperator(template.ruleType),
    threshold:
      template.threshold === null || template.threshold === undefined
        ? ""
        : String(template.threshold),
    thresholdEnd:
      template.thresholdEnd === null || template.thresholdEnd === undefined
        ? ""
        : String(template.thresholdEnd),
    enumValuesText: (template.enumValues ?? []).join(", "),
    customSql: template.customSql ?? "",
  };
}

export function createFolderDraft(parentId?: number): FolderDraft {
  return {
    folderName: "",
    parentId: parentId ? String(parentId) : "0",
    sortOrder: "0",
  };
}

export function folderToDraft(folder: DataQualityTemplateFolder): FolderDraft {
  return {
    folderName: folder.folderName,
    parentId: String(folder.parentId ?? 0),
    sortOrder: String(folder.sortOrder ?? 0),
  };
}

export function defaultOperator(ruleType: DataQualityRuleType): DataQualityComparisonOperator {
  return ruleType === "COLUMN_RANGE" || ruleType === "COLUMN_ENUM" ? "EQ" : "GT";
}

export function parseTemplateEnumValues(text: string) {
  return text
    .split(/[,\n，]/)
    .map((value) => value.trim())
    .filter(Boolean);
}

function parseDecimal(value: string) {
  const trimmed = value.trim();
  if (!DECIMAL_PATTERN.test(trimmed)) return undefined;
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : undefined;
}

function decimalText(value: string) {
  const trimmed = value.trim();
  return DECIMAL_PATTERN.test(trimmed) ? trimmed : null;
}

export function validateTemplateDraft(draft: TemplateDraft): string | null {
  if (!draft.templateName.trim()) return "请填写模板名称";
  if (draft.templateName.trim().length > 100) return "模板名称不能超过 100 个字符";
  if (!TEMPLATE_CODE_PATTERN.test(draft.templateCode.trim())) {
    return "模板编码需为 2-64 位字母、数字或下划线";
  }
  if (draft.description.length > 500) return "模板说明不能超过 500 个字符";
  if (draft.qualityDimension.trim().length > 40) return "质量维度不能超过 40 个字符";
  if (draft.ruleType === "COLUMN_RANGE") {
    const minimum = parseDecimal(draft.threshold);
    const maximum = parseDecimal(draft.thresholdEnd);
    if (minimum === undefined || maximum === undefined) return "请填写有效的默认数值范围";
    if (minimum > maximum) return "默认数值范围的最小值不能大于最大值";
  } else if (draft.ruleType === "COLUMN_ENUM") {
    if (parseTemplateEnumValues(draft.enumValuesText).length === 0) {
      return "请至少填写一个默认允许值";
    }
  } else {
    if (parseDecimal(draft.threshold) === undefined) return "请填写有效的默认阈值";
    if (draft.comparisonOperator === "BETWEEN") {
      const minimum = parseDecimal(draft.threshold);
      const maximum = parseDecimal(draft.thresholdEnd);
      if (maximum === undefined) return "请填写有效的阈值上限";
      if (minimum !== undefined && minimum > maximum) return "阈值下限不能大于上限";
    }
    if (draft.ruleType === "CUSTOM_SQL" && !draft.customSql.trim()) {
      return "自定义 SQL 模板需要填写默认 SQL";
    }
  }
  return null;
}

export function buildTemplatePayload(draft: TemplateDraft): DataQualityRuleTemplatePayload {
  const isRange = draft.ruleType === "COLUMN_RANGE";
  const isEnum = draft.ruleType === "COLUMN_ENUM";
  const isCustom = draft.ruleType === "CUSTOM_SQL";
  return {
    templateCode: draft.templateCode.trim(),
    templateName: draft.templateName.trim(),
    description: draft.description.trim() || null,
    ruleType: draft.ruleType,
    qualityDimension: draft.qualityDimension.trim() || null,
    folderId: draft.folderId ? Number(draft.folderId) : null,
    enabled: draft.enabled,
    sortOrder: Number.isSafeInteger(Number(draft.sortOrder)) ? Number(draft.sortOrder) : 0,
    comparisonOperator: isRange || isEnum ? "EQ" : draft.comparisonOperator,
    threshold: isEnum ? null : decimalText(draft.threshold),
    thresholdEnd:
      isRange || draft.comparisonOperator === "BETWEEN" ? decimalText(draft.thresholdEnd) : null,
    enumValues: isEnum ? parseTemplateEnumValues(draft.enumValuesText) : [],
    customSql: isCustom ? draft.customSql.trim() : null,
  };
}

export function validateFolderDraft(draft: FolderDraft): string | null {
  if (!draft.folderName.trim()) return "请填写目录名称";
  if (draft.folderName.trim().length > 100) return "目录名称不能超过 100 个字符";
  return null;
}

export function buildFolderPayload(draft: FolderDraft): DataQualityTemplateFolderPayload {
  return {
    folderName: draft.folderName.trim(),
    parentId: draft.parentId ? Number(draft.parentId) : 0,
    sortOrder: Number.isSafeInteger(Number(draft.sortOrder)) ? Number(draft.sortOrder) : 0,
  };
}

export function collectDescendantIds(
  folders: DataQualityTemplateFolder[],
  folderId: number,
): Set<number> {
  const descendants = new Set<number>();
  let changed = true;
  while (changed) {
    changed = false;
    for (const folder of folders) {
      if (folder.id === folderId || descendants.has(folder.id)) continue;
      if (folder.parentId === folderId || descendants.has(folder.parentId)) {
        descendants.add(folder.id);
        changed = true;
      }
    }
  }
  return descendants;
}
