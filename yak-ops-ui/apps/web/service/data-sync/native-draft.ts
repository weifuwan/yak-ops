import { registeredConnectors, sourceProfile } from "./connectors/registry.ts";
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

export const nativeDraftKey = (userId: string, projectId: string) =>
  PREFIX + encodeURIComponent(userId) + ":" + encodeURIComponent(projectId);

export function readNativeDraft(key: string): NativeSyncDraft | undefined {
  try {
    const stored = window.sessionStorage.getItem(key);
    if (!stored) return undefined;
    const value = JSON.parse(stored);
    const draft = value?.draft;
    if ((value?.version !== 2 && value?.version !== 3) || !draft ||
        typeof draft.sourceType !== "string" || typeof draft.targetType !== "string" ||
        !["SINGLE_TABLE", "MULTI_TABLE", "DATABASE"].includes(draft.scope) ||
        !Array.isArray(draft.steps) ||
        !draft.steps.includes("SCHEMA") ||
        (!draft.steps.includes("FULL") && !draft.steps.includes("INCREMENTAL")) ||
        !draft.definition?.source || !draft.definition.sink) return undefined;
    const source = sourceProfile(draft.definition.source.type);
    const syncType = draft.syncType ?? source.mode;
    if (syncType !== source.mode ||
        registeredConnectors.source(draft.sourceType, syncType)?.type !== source.type ||
        registeredConnectors.sink(draft.targetType)?.type !== draft.definition.sink.type ||
        !draft.definition.sink.type ||
        (syncType === "REALTIME") !== draft.steps.includes("INCREMENTAL")) return undefined;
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
