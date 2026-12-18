import type { DataSyncScope } from "@/service/data-sync";

export const scopePaths = {
  SINGLE_TABLE: "/data-sync/new/single-table",
  MULTI_TABLE: "/data-sync/new/multi-table",
  DATABASE: "/data-sync/new/database",
} satisfies Record<DataSyncScope, string>;

export const scopeLabels = {
  DATABASE: "整库同步",
  MULTI_TABLE: "多表同步",
  SINGLE_TABLE: "单表同步",
} satisfies Record<DataSyncScope, string>;
