import HttpUtils from "@/service/http/HttpUtils";
import type { PageInfo } from "@/service/http/page-info";
import { modelingBasePath } from "./shared/modeling-http";
import type {
  DorisPublishRequest,
  DorisTableModel,
  DimensionFieldRecord,
} from "./models/dimension-modeling";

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
export type Review = {
  admin: boolean;
  edit: boolean;
  manage: boolean;
  ownerName: string;
  ownerId: number;
  members?: Record<string, string>;
  editors?: number[];
  projectOwner?: number;
  revision: string;
  reason?: string;
  requester?: string;
  reviewer?: string;
  state: "PENDING" | "APPROVED" | "PUBLISHED" | "DRAFT";
  publishedVersion?: number;
  targetModel?: DorisTableModel;
  targetSource?: number;
  targetReplicas?: number;
};
export type Pending = {
  assetType: AssetType;
  assetId: string;
  assetName: string;
  updateBy: string;
  revision: string;
};
export type Comparison = {
  current: Record<string, unknown>;
  fields?: DimensionFieldRecord[];
  snapshot?: string;
  version?: number;
  revision?: string;
};

const base = (project: string) => modelingBasePath(project) + "/reviews";
const path = (a: Asset) => base(a.projectCode) + "/" + a.type + "/" + encodeURIComponent(a.id);
export const reviewApi = {
  access: (project: string) => HttpUtils.getData<Access>(base(project) + "/access"),
  get: (a: Asset) => HttpUtils.getData<Review>(path(a)),
  pending: (project: string, page: number) =>
    HttpUtils.getData<PageInfo<Pending>>(base(project) + "/pending?pageSize=10&pageNo=" + page),
  compare: (a: Asset, version?: number) =>
    HttpUtils.getData<Comparison>(path(a) + "/compare" + (version ? "?version=" + version : "")),
  collaborate: (a: Asset, userId: string, action: "add" | "remove" | "transfer") =>
    HttpUtils.postData<boolean>(
      path(a) + "/collaborate?action=" + action + "&userId=" + encodeURIComponent(userId),
    ),
  decide: (
    a: Asset,
    revision: string,
    approve: boolean,
    reason: string,
    target?: DorisPublishRequest,
  ) => {
    const params = new URLSearchParams({ revision, approve: String(approve), reason });
    return HttpUtils.postData<boolean>(path(a) + "/decide?" + params, target);
  },
};
