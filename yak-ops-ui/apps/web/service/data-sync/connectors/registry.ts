import { toBackendType } from "../../datasource/adapter.ts";
import type { DataSyncCapabilities, DataSyncSourceMode } from "../types";
import type { SourceConnector, SinkConnector } from "./types";
import { jdbcSource } from "./source/jdbc.ts";
import { mysqlSource } from "./source/mysql.ts";
import { postgresSource } from "./source/postgres.ts";
import { oceanbaseSource } from "./source/oceanbase.ts";
import { jdbcSink } from "./sink/jdbc.ts";
import { dorisSink } from "./sink/doris.ts";

const sources: SourceConnector[] = [mysqlSource, postgresSource, oceanbaseSource, jdbcSource];
const sinks: SinkConnector[] = [jdbcSink, dorisSink];

export function builtinSource(type: unknown) {
  return sources.find((item) => item.type === type);
}

export function builtinSink(type: unknown) {
  return sinks.find((item) => item.type === type);
}

export function sourceProfile(type: unknown): SourceConnector {
  const profile = builtinSource(type);
  if (!profile) throw new Error("不支持的来源连接器：" + type);
  return profile;
}

export function sinkProfile(type: unknown): SinkConnector {
  const profile = builtinSink(type);
  if (!profile) throw new Error("不支持的目标连接器：" + type);
  return profile;
}

function resolve<T extends SourceConnector | SinkConnector>(
  profiles: readonly T[],
  db: string,
  type?: string,
) {
  const key = toBackendType(db);
  const matches = profiles.filter(
    (item) =>
      (!type || item.type === type) && item.dbTypes.some((name) => toBackendType(name) === key),
  );
  // Existing tasks specify a connector. Never guess between two providers for new tasks.
  return matches.length === 1 ? matches[0] : undefined;
}

function createRegistry(sourceProfiles: SourceConnector[], sinkProfiles: SinkConnector[]) {
  return {
    source: (db: string, mode: DataSyncSourceMode, type?: string) =>
      resolve(
        sourceProfiles.filter((item) => item.mode === mode),
        db,
        type,
      ),
    sink: (db: string, type?: string) => resolve(sinkProfiles, db, type),
  };
}

export const registeredConnectors = createRegistry(sources, sinks);

function restrict<T extends SourceConnector | SinkConnector>(
  profile: T,
  allowed: string[] = [],
): T {
  const installed = new Set(allowed.map(toBackendType));
  return { ...profile, dbTypes: profile.dbTypes.filter((db) => installed.has(toBackendType(db))) };
}

// Older servers advertise only database names. An explicit empty descriptor list is authoritative.
export function connectorRegistry(data?: DataSyncCapabilities) {
  const sourceProfiles =
    data?.sources?.map(({ connectorType, ...profile }) => ({
      ...builtinSource(connectorType),
      ...profile,
      type: connectorType,
    })) ??
    sources.map((profile) =>
      restrict(
        profile,
        profile.mode === "REALTIME" ? data?.realtimeSourceTypes : data?.offlineSourceTypes,
      ),
    );
  const sinkProfiles =
    data?.sinks?.map(({ connectorType, ...profile }) => ({
      ...builtinSink(connectorType),
      ...profile,
      type: connectorType,
    })) ?? sinks.map((profile) => restrict(profile, data?.sinkTypes));
  return createRegistry(sourceProfiles, sinkProfiles);
}

export function sourceConnectorForDataSourceType(db: string, mode?: DataSyncSourceMode) {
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
