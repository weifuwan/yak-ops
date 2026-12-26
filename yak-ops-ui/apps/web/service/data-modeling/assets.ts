import HttpUtils from "@/service/http/HttpUtils";
import { modelingBasePath } from "./shared/modeling-http";
import type { DimensionFieldRecord } from "./models/dimension-modeling";

export const indicatorTypes = {
  atomIndicator: "ATOM",
  derivativeIndicator: "DERIVED",
  composeIndicator: "COMPOSITE",
  modifier: "MODIFIER",
  timePeriod: "PERIOD",
} as const;
export type AssetType = "TABLE" | (typeof indicatorTypes)[keyof typeof indicatorTypes];
export type Asset = { projectCode: string; type: AssetType; id: string };
export type Access = { admin: boolean; write: boolean };
export type Comparison = {
  current: Record<string, unknown>;
  fields?: DimensionFieldRecord[];
  snapshot?: string;
  version?: number;
};

const base = (project: string) => modelingBasePath(project) + "/assets";
const path = (a: Asset) => base(a.projectCode) + "/" + a.type + "/" + encodeURIComponent(a.id);
export const modelAssetApi = {
  access: (project: string) => HttpUtils.getData<Access>(base(project) + "/access"),
  compare: (a: Asset, version?: number) =>
    HttpUtils.getData<Comparison>(path(a) + "/compare" + (version ? "?version=" + version : "")),
};
