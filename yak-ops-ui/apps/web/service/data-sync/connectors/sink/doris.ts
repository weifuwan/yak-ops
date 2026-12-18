import type { SinkConnector } from "../types";

export const dorisSink = {
  type: "doris",
  dbTypes: ["DORIS"],
  schemaPath: false,
} as const satisfies SinkConnector;
