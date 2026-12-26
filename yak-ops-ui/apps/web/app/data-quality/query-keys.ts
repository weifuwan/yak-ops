import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";

/** Query keys include the authenticated user and active workspace identity. */
export const qualityKeys = {
  all: (scope: string) => ["data-quality", scope] as const,
  overview: (scope: string) => [...qualityKeys.all(scope), "overview"] as const,
  tables: (scope: string) => [...qualityKeys.all(scope), "tables"] as const,
  table: (scope: string, dimensionTableId: string) =>
    [...qualityKeys.tables(scope), dimensionTableId] as const,
  ruleTemplates: (scope: string) => [...qualityKeys.all(scope), "rule-templates"] as const,
  tags: (scope: string) => [...qualityKeys.all(scope), "tags"] as const,
  rules: (scope: string) => [...qualityKeys.all(scope), "rules"] as const,
  rule: (scope: string, ruleId: number | string) =>
    [...qualityKeys.rules(scope), String(ruleId)] as const,
  ruleHistory: (scope: string, ruleId: number | string) =>
    [...qualityKeys.rule(scope, ruleId), "history"] as const,
  monitors: (scope: string) => [...qualityKeys.all(scope), "monitors"] as const,
  monitor: (scope: string, monitorId: number | string) =>
    [...qualityKeys.monitors(scope), String(monitorId)] as const,
  executions: (scope: string) => [...qualityKeys.all(scope), "executions"] as const,
  execution: (scope: string, executionNo: string) =>
    [...qualityKeys.executions(scope), executionNo] as const,
  ruleExecutions: (scope: string) => [...qualityKeys.all(scope), "rule-executions"] as const,
};

export function useQualityScope(): string {
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  return currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
}
