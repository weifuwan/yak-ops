import type { DataSyncStep } from "@/service/data-sync";
export const offlineMode = {
  defaultSteps: (): DataSyncStep[] => ["SCHEMA", "FULL"],
  database: "fixed",
  strategyLabel: () => "一次性全量",
} as const;
