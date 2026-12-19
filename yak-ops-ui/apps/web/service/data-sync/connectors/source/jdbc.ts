import type { SourceConnector } from "../types";

export const jdbcSource = {
  type: "jdbc",
  dbTypes: ["MYSQL", "POSTGRESQL", "ORACLE"],
  label: "JDBC 离线",
  mode: "OFFLINE",
  schema: "optional",
  schemaEvolution: false,
  excludeTables: false,
  chunkKeyColumn: false,
} as const satisfies SourceConnector;
