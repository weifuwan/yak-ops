import type { TaskDefinitionRecord } from "@/service/data-sync";
import type { DataSourceRecord } from "@/service/datasource";
import type { SyncForm } from "@/service/data-sync/sync-form";

export interface TaskEditorProps {
  initialDraft?: import("@/service/data-sync/native-draft").NativeSyncDraft;
  initialTask?: TaskDefinitionRecord;
  initialDefinition?: SyncForm;
  connections?: DataSourceRecord[];
  executionLocked?: boolean;
  executionLockMessage?: string;
}

export interface AuthoredTask {
  name: string;
  remark: string;
  definition: SyncForm;
}

export type EditorValidator = () => void;
