import { wallTime } from "@/utils/time";
import { parseDate, toCalendarDate } from "@internationalized/date";
import type { DataSyncExecutionDay, DataSyncExecutionStats } from "@/service/data-sync/overview";

export type ExecutionTab = "ALL" | "OFFLINE" | "REALTIME";
export type ExecutionPeriod = "yesterday" | "7d" | "30d";
export interface ExecutionRange {
  startDate: string;
  endDate: string;
}

export const EXECUTION_METRICS = [
  { key: "executionCount", label: "执行尝试" },
  { key: "succeededCount", label: "成功尝试" },
  { key: "failedCount", label: "失败尝试" },
  { key: "stoppedCount", label: "停止尝试" },
  { key: "runningCount", label: "运行中" },
  { key: "queuedCount", label: "排队中" },
  { key: "pausedCount", label: "已暂停" },
  { key: "successRate", label: "尝试成功率" },
] as const;

export type ExecutionMetricKey = (typeof EXECUTION_METRICS)[number]["key"];
export type ExecutionCounts = Omit<DataSyncExecutionDay, "date" | "syncType">;
const COUNT_KEYS = [
  "executionCount",
  "succeededCount",
  "failedCount",
  "stoppedCount",
  "runningCount",
  "queuedCount",
  "pausedCount",
] as const;

export function rangeForPeriod(period: ExecutionPeriod, today = new Date()): ExecutionRange {
  const end = toCalendarDate(wallTime(today)).subtract({ days: 1 });
  const length = { yesterday: 1, "7d": 7, "30d": 30 }[period];
  return { startDate: end.subtract({ days: length - 1 }).toString(), endDate: end.toString() };
}

export function activePeriod(range: ExecutionRange, today = new Date()): ExecutionPeriod | undefined {
  for (const period of ["yesterday", "7d", "30d"] as const) {
    const current = rangeForPeriod(period, today);
    if (current.startDate === range.startDate && current.endDate === range.endDate) return period;
  }
  return undefined;
}

export function validRange(range: ExecutionRange, today = new Date()): boolean {
  try {
    const start = parseDate(range.startDate);
    const end = parseDate(range.endDate);
    const days = end.compare(start);
    return days >= 0 && days < 90 && range.endDate <= rangeForPeriod("yesterday", today).endDate;
  } catch {
    return false;
  }
}

export function emptyCounts(): ExecutionCounts {
  return {
    executionCount: 0,
    succeededCount: 0,
    failedCount: 0,
    stoppedCount: 0,
    runningCount: 0,
    queuedCount: 0,
    pausedCount: 0,
  };
}

export function sumExecutionCounts(rows: DataSyncExecutionDay[], tab: ExecutionTab): ExecutionCounts {
  const result = emptyCounts();
  for (const row of rows) {
    if (tab !== "ALL" && row.syncType !== tab) continue;
    for (const key of COUNT_KEYS) {
      result[key] += row[key];
    }
  }
  return result;
}

export function executionMetricValue(counts: ExecutionCounts, key: ExecutionMetricKey) {
  return key === "successRate"
    ? counts.executionCount > 0
      ? Math.round((counts.succeededCount / counts.executionCount) * 10_000) / 100
      : 0
    : counts[key];
}

export function executionTrend(stats: DataSyncExecutionStats, tab: ExecutionTab) {
  const byDate = new Map<string, DataSyncExecutionDay[]>();
  for (const row of stats.days) {
    const existing = byDate.get(row.date) ?? [];
    existing.push(row);
    byDate.set(row.date, existing);
  }
  const points: Array<{ date: string; counts: ExecutionCounts }> = [];
  let day = parseDate(stats.startDate);
  const end = parseDate(stats.endDate);
  while (day.compare(end) <= 0) {
    const date = day.toString();
    points.push({ date, counts: sumExecutionCounts(byDate.get(date) ?? [], tab) });
    day = day.add({ days: 1 });
  }
  return points;
}
