import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";

/** Query keys include the authenticated user and active workspace identity. */
export const qualityKeys = {
  all: (scope: string) => ["data-quality", scope] as const,
  overview: (scope: string) => [...qualityKeys.all(scope), "overview"] as const,
  tables: (scope: string) => [...qualityKeys.all(scope), "tables"] as const,
  table: (scope: string, dimensionTableId: string) =>
    [...qualityKeys.tables(scope), dimensionTableId] as const,
  monitors: (scope: string) => [...qualityKeys.all(scope), "monitors"] as const,
  monitor: (scope: string, monitorId: number | string) =>
    [...qualityKeys.monitors(scope), String(monitorId)] as const,
  monitorTaskParams: (scope: string, monitorId: number | string) =>
    [...qualityKeys.monitor(scope, monitorId), "task-params"] as const,
  executions: (scope: string) => [...qualityKeys.all(scope), "executions"] as const,
  execution: (scope: string, executionNo: string) =>
    [...qualityKeys.executions(scope), executionNo] as const,
  templates: (scope: string) => [...qualityKeys.all(scope), "templates"] as const,
  templateFolders: (scope: string) => [...qualityKeys.all(scope), "template-folders"] as const,
};

export function useQualityScope(): string {
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  return currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
}
