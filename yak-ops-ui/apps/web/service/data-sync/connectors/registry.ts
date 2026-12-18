import { toBackendType } from "../../datasource/adapter.ts";
import type { DataSyncCapabilities, DataSyncType } from "../types";
import type { SourceConnector, SinkConnector } from "./types";
import { jdbcSource } from "./source/jdbc.ts";
import { mysqlSource } from "./source/mysql.ts";
import { postgresSource } from "./source/postgres.ts";
import { oceanbaseSource } from "./source/oceanbase.ts";
import { jdbcSink } from "./sink/jdbc.ts";
import { dorisSink } from "./sink/doris.ts";

const sources = [mysqlSource, postgresSource, oceanbaseSource, jdbcSource] as const;
const sinks = [jdbcSink, dorisSink] as const;

export type SourceType<Mode extends DataSyncType = DataSyncType> = Extract<
  (typeof sources)[number],
  { mode: Mode }
>["type"];
export type SinkType = (typeof sinks)[number]["type"];

export function sourceProfile(type: unknown): SourceConnector & { type: SourceType } {
  const profile = sources.find((item) => item.type === type);
  if (!profile) throw new Error("不支持的来源连接器：" + type);
  return profile;
}

export function sinkProfile(type: unknown): SinkConnector & { type: SinkType } {
  const profile = sinks.find((item) => item.type === type);
  if (!profile) throw new Error("不支持的目标连接器：" + type);
  return profile;
}

function indexByDatabase<T extends SourceConnector | SinkConnector>(
  items: readonly T[],
  installed?: string[],
) {
  const allowed = installed && new Set(installed.map(toBackendType));
  const index = new Map<string, T>();
  for (const item of items) {
    for (const db of item.dbTypes) {
      const key = toBackendType(db);
      if (allowed && !allowed.has(key)) continue;
      if (index.has(key)) throw new Error("重复注册同步连接器：" + key);
      index.set(key, item);
    }
  }
  return index;
}

// An absent capabilities response exposes no choices. Persisted tasks still use the local profiles.
function createRegistry(capabilities?: DataSyncCapabilities) {
  const byMode = {
    REALTIME: indexByDatabase(
      sources.filter((item) => item.mode === "REALTIME"),
      capabilities?.realtimeSourceTypes,
    ),
    OFFLINE: indexByDatabase(
      sources.filter((item) => item.mode === "OFFLINE"),
      capabilities?.offlineSourceTypes,
    ),
  };
  const targets = indexByDatabase(sinks, capabilities?.sinkTypes);
  return {
    source(
      db: string,
      mode: DataSyncType,
      type?: string,
    ): ReturnType<typeof sourceProfile> | undefined {
      const match = byMode[mode].get(toBackendType(db));
      return !type || match?.type === type ? match : undefined;
    },
    sink(db: string, type?: string): ReturnType<typeof sinkProfile> | undefined {
      const match = targets.get(toBackendType(db));
      return !type || match?.type === type ? match : undefined;
    },
  };
}

export const registeredConnectors = createRegistry();

export function connectorRegistry(capabilities?: DataSyncCapabilities) {
  return createRegistry(
    capabilities ?? { realtimeSourceTypes: [], offlineSourceTypes: [], sinkTypes: [] },
  );
}

export function sourceConnectorForDataSourceType(db: string, mode?: DataSyncType) {
  const match = mode
    ? registeredConnectors.source(db, mode)
    : (registeredConnectors.source(db, "REALTIME") ?? registeredConnectors.source(db, "OFFLINE"));
  if (!match) throw new Error("不支持的来源数据源：" + db);
  return match.type;
}

export function sinkConnectorForDataSourceType(db: string) {
  const match = registeredConnectors.sink(db);
  if (!match) throw new Error("不支持的目标数据源：" + db);
  return match.type;
}

export const defaultSource = { OFFLINE: jdbcSource.type, REALTIME: mysqlSource.type };
export const defaultSink = jdbcSink.type;
