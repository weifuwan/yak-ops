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
    if (syncType !== "OFFLINE" && syncType !== "REALTIME") return undefined;
    if ((value?.version !== 2 && value?.version !== 3) || !draft ||
        typeof draft.sourceType !== "string" || !draft.sourceType || draft.sourceType === "SSH" ||
        draft.targetType !== "MYSQL" ||
        !["SINGLE_TABLE", "MULTI_TABLE", "DATABASE"].includes(draft.scope) ||
        !Array.isArray(draft.steps) ||
        !draft.steps.includes("SCHEMA") ||
        (!draft.steps.includes("FULL") && !draft.steps.includes("INCREMENTAL")) ||
        !draft.definition ||
        (syncType === "OFFLINE" && (draft.definition.source?.type !== "jdbc" ||
          draft.steps.includes("INCREMENTAL"))) ||
        (syncType === "REALTIME" && (draft.definition.source?.type !== "mysql" ||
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
