import type { DataSyncStep } from "@/service/data-sync";
export const realtimeMode = {
  defaultSteps: (): DataSyncStep[] => ["SCHEMA", "FULL", "INCREMENTAL"],
  schemaEvolution: true,
  database: "pattern",
  strategyLabel: (steps: DataSyncStep[]) =>
    steps.includes("FULL") ? (steps.includes("INCREMENTAL") ? "全量 + 增量" : "全量") : "增量",
} as const;
