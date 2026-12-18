import type { SourceConnector } from "../types";

export const oceanbaseSource = {
  type: "oceanbase",
  dbTypes: ["OCEANBASE"],
  label: "OceanBase CDC",
  databaseLabel: "OceanBase (MySQL)",
  mode: "REALTIME",
  schema: "none",
  schemaEvolution: true,
  excludeTables: true,
  chunkKeyColumn: true,
} as const satisfies SourceConnector;
