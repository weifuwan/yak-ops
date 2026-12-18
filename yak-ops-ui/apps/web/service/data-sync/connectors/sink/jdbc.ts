import type { SinkConnector } from "../types";

export const jdbcSink = {
  type: "jdbc",
  dbTypes: ["MYSQL", "POSTGRESQL"],
  schemaPath: true,
} as const satisfies SinkConnector;
