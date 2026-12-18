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
  defaults: { "scan.fetch-size": 1000, "scan.split-size": 100000 },
  validateOptions(options) {
    for (const key of ["scan.fetch-size", "scan.split-size"]) {
      const value = options[key];
      if (
        value !== undefined &&
        (typeof value !== "number" || !Number.isInteger(value) || value < 1)
      ) {
        throw new Error(key + " 必须是正整数");
      }
    }
  },
} as const satisfies SourceConnector;
