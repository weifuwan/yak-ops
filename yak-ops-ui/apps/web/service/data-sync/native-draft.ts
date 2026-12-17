import type { PipelineDefinition } from "./native-pipeline";
import type { DataSyncScope, DataSyncStep, DataSyncType } from "./types";

export interface NativeSyncDraft {
  name: string;
  remark: string;
  syncType: DataSyncType;
  sourceType: string;
  targetType: string;
  scope: DataSyncScope;
  steps: DataSyncStep[];
  definition: PipelineDefinition;
}

const PREFIX = "yak.data-sync.native-draft:";

export const nativeDraftKey = (userId: string) => PREFIX + encodeURIComponent(userId);

export function readNativeDraft(key: string): NativeSyncDraft | undefined {
  try {
    const stored = window.sessionStorage.getItem(key);
    if (!stored) return undefined;
    const value = JSON.parse(stored);
    const draft = value?.draft;
    const syncType: DataSyncType =
      draft?.syncType || (draft?.definition?.source?.type === "jdbc" ? "OFFLINE" : "REALTIME");
    const targetType =
      typeof draft?.targetType === "string" ? draft.targetType.trim().toUpperCase() : "";
    const expectedSinkConnector = targetType === "DORIS" ? "doris" : "jdbc";
    if (syncType !== "OFFLINE" && syncType !== "REALTIME") return undefined;
    if ((value?.version !== 2 && value?.version !== 3) || !draft ||
        typeof draft.sourceType !== "string" || !draft.sourceType.trim() ||
        draft.sourceType.trim().toUpperCase() === "SSH" ||
        !targetType || targetType === "SSH" ||
        draft.definition?.sink?.type !== expectedSinkConnector ||
        !["SINGLE_TABLE", "MULTI_TABLE", "DATABASE"].includes(draft.scope) ||
        !Array.isArray(draft.steps) ||
        !draft.steps.includes("SCHEMA") ||
        (!draft.steps.includes("FULL") && !draft.steps.includes("INCREMENTAL")) ||
        !draft.definition ||
        (syncType === "OFFLINE" && (draft.definition.source?.type !== "jdbc" ||
          draft.steps.includes("INCREMENTAL"))) ||
        (syncType === "REALTIME" && (!["mysql", "postgres", "oceanbase"].includes(draft.definition.source?.type) ||
          !draft.steps.includes("INCREMENTAL")))) return undefined;
    return { ...draft, syncType } as NativeSyncDraft;
  } catch {
    return undefined;
  }
}

export function writeNativeDraft(key: string, draft: NativeSyncDraft) {
  try {
    window.sessionStorage.setItem(key, JSON.stringify({ version: 3, draft }));
  } catch {
    // Editing remains possible without session storage.
  }
}

export function clearNativeDraft(key: string) {
  try {
    window.sessionStorage.removeItem(key);
  } catch {
    // Storage may be disabled.
  }
}

export function clearNativeDrafts() {
  try {
    for (let i = window.sessionStorage.length - 1; i >= 0; i--) {
      const key = window.sessionStorage.key(i);
      if (key?.startsWith(PREFIX)) window.sessionStorage.removeItem(key);
    }
  } catch {
    // Storage may be disabled.
  }
}
