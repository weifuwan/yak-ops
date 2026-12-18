import type { SourceConnector } from "../types";

export const mysqlSource = {
  type: "mysql",
  dbTypes: ["MYSQL"],
  label: "MySQL CDC",
  mode: "REALTIME",
  schema: "none",
  chunkKeyColumn: true,
} as const satisfies SourceConnector;
