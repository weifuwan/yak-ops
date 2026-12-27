import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Empty,
  Modal,
  SectionCard,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Switch,
  Table,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { useState } from "react";

import {
  diffDataServiceVersions,
  listDataServiceVersions,
  offlineDataService,
  onlineDataService,
  publishDataService,
  rollbackDataServiceVersion,
  type DataServiceApi,
  type DataServiceMaskPolicy,
  type DataServiceVersion,
  type DataServiceVersionDiff,
} from "@/service/data-service";
import { formatApiTime } from "@/utils/time";

import { FilterConfigSummary } from "../components/filter-summary";
import { formatCount } from "../shared";
import { useDataSources } from "../use-data-sources";

const STATUS_LABELS: Record<string, string> = {
  PUBLISHED: "已发布",
  OFFLINE: "已下线",
  ARCHIVED: "历史版本",
};

const STATUS_TONES: Record<string, "success" | "warning" | "neutral"> = {
  PUBLISHED: "success",
  OFFLINE: "warning",
  ARCHIVED: "neutral",
};

export function VersionsPanel({
  api,
  scope,
  maskPolicies,
}: {
  api: DataServiceApi;
  scope: string;
  maskPolicies?: DataServiceMaskPolicy[];
}) {
  const queryClient = useQueryClient();
  const { names: dataSourceNames } = useDataSources(scope);
  const [busy, setBusy] = useState<string>();
  const [detailVersion, setDetailVersion] = useState<DataServiceVersion>();
  const [pendingRollback, setPendingRollback] = useState<DataServiceVersion>();
  const [diffOpen, setDiffOpen] = useState(false);
  const [leftVersionId, setLeftVersionId] = useState<number>();
  const [rightVersionId, setRightVersionId] = useState<number>();
  const [onlyChanged, setOnlyChanged] = useState(true);

  const versionsKey = ["data-service", scope, "versions", api.id] as const;
  const versionsQuery = useQuery({
    queryKey: versionsKey,
    queryFn: ({ signal }) => listDataServiceVersions(api.id, signal),
  });
  const versions = versionsQuery.data ?? [];
  const hasPublished = api.publishedVersionNo != null;
  const nextVersionNo = Math.max(0, ...versions.map((version) => version.versionNo)) + 1;

  const diffQuery = useQuery({
    queryKey: [
      "data-service",
      scope,
      "versions-diff",
      api.id,
      leftVersionId ?? "draft",
      rightVersionId ?? "draft",
    ],
    queryFn: ({ signal }) =>
      diffDataServiceVersions(
        api.id,
        { fromVersionId: leftVersionId, toVersionId: rightVersionId },
        signal,
      ),
    enabled: diffOpen,
  });
  const diffs = (diffQuery.data ?? []).filter((item) => !onlyChanged || item.changed);

  const refresh = async () => {
    await queryClient.invalidateQueries({ queryKey: ["data-service", scope] });
  };

  const publish = async () => {
    setBusy("publish");
    try {
      const version = await publishDataService(api.id);
      toast.success(`已发布 V${version.versionNo}`);
      await refresh();
    } finally {
      setBusy(undefined);
    }
  };

  const offline = async () => {
    setBusy("offline");
    try {
      await offlineDataService(api.id);
      toast.success("API 已下线");
      await refresh();
    } finally {
      setBusy(undefined);
    }
  };

  const online = async () => {
    setBusy("online");
    try {
      await onlineDataService(api.id);
      toast.success("API 已重新上线");
      await refresh();
    } finally {
      setBusy(undefined);
    }
  };

  const confirmRollback = async () => {
    if (!pendingRollback) return;
    setBusy("rollback");
    try {
      const version = await rollbackDataServiceVersion(api.id, pendingRollback.id);
      toast.success(`已回滚到 V${version.versionNo}`);
      setPendingRollback(undefined);
      await refresh();
    } finally {
      setBusy(undefined);
    }
  };

  const openDiff = (version?: DataServiceVersion) => {
    setLeftVersionId(version?.id);
    setRightVersionId(undefined);
    setOnlyChanged(true);
    setDiffOpen(true);
  };

  const versionColumns: TableColumns<DataServiceVersion> = [
    {
      key: "versionNo",
      title: "版本",
      width: 120,
      render: (_v, r) => (
        <div className="flex items-center gap-1.5">
          <span className="font-medium">V{r.versionNo}</span>
          {r.current ? (
            <Badge tone={api.enabled ? "success" : "warning"}>
              {api.enabled ? "当前线上" : "当前版本"}
            </Badge>
          ) : null}
        </div>
      ),
    },
    { key: "name", title: "服务名称", minWidth: 160, render: (_v, r) => r.name },
    {
      key: "path",
      title: "调用路径",
      minWidth: 180,
      render: (_v, r) => <span className="font-mono text-xs">{r.path}</span>,
    },
    {
      key: "status",
      title: "状态",
      width: 110,
      render: (_v, r) => (
        <Badge tone={STATUS_TONES[r.status] ?? "neutral"}>
          {STATUS_LABELS[r.status] ?? r.status}
        </Badge>
      ),
    },
    {
      key: "createTime",
      title: "发布时间",
      width: 170,
      render: (_v, r) => formatApiTime(r.createTime),
    },
    {
      key: "actions",
      title: "操作",
      width: 220,
      render: (_v, r) => (
        <div className="flex flex-wrap gap-1.5">
          <Button size="sm" variant="secondary" onClick={() => setDetailVersion(r)}>
            查看
          </Button>
          <Button size="sm" variant="secondary" onClick={() => openDiff(r)}>
            对比
          </Button>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={r.current && !api.draftDirty}
            onClick={() => setPendingRollback(r)}
          >
            回滚
          </Button>
        </div>
      ),
    },
  ];

  const diffColumns: TableColumns<DataServiceVersionDiff> = [
    { key: "label", title: "字段", width: 140, render: (_v, r) => r.label },
    {
      key: "left",
      title: "原值",
      minWidth: 220,
      render: (_v, r) => (
        <pre className="max-h-40 overflow-auto whitespace-pre-wrap break-all font-mono text-xs">
          {r.left}
        </pre>
      ),
    },
    {
      key: "right",
      title: "新值",
      minWidth: 220,
      render: (_v, r) => (
        <pre className="max-h-40 overflow-auto whitespace-pre-wrap break-all font-mono text-xs">
          {r.right}
        </pre>
      ),
    },
    {
      key: "changed",
      title: "变化",
      width: 90,
      render: (_v, r) =>
        r.changed ? (
          <Badge tone="warning">已变更</Badge>
        ) : (
          <span className="text-xs text-black/40">一致</span>
        ),
    },
  ];

  const snapshotItems = [...versions];
  const selectItems = {
    draft: "当前草稿",
    ...Object.fromEntries(
      snapshotItems.map((version) => [
        String(version.id),
        `V${version.versionNo} · ${version.name}`,
      ]),
    ),
  };

  return (
    <>
      <SectionCard title="版本与发布">
        <div className="mb-4 flex flex-wrap items-center gap-2">
          <Badge tone={api.enabled ? "success" : hasPublished ? "warning" : "neutral"}>
            {api.enabled ? "运行中" : hasPublished ? "已下线" : "草稿未发布"}
          </Badge>
          <span className="text-xs text-black/55">
            {hasPublished ? `线上版本 V${api.publishedVersionNo}` : "尚未发布版本"}
          </span>
          {api.draftDirty ? <Badge tone="warning">草稿有未发布修改</Badge> : null}
          <div className="ml-auto flex flex-wrap gap-2">
            {api.draftDirty || !hasPublished ? (
              <Button
                size="sm"
                variant="primary"
                isPending={busy === "publish"}
                onClick={() => void publish()}
              >
                发布 V{nextVersionNo}
              </Button>
            ) : null}
            {api.enabled ? (
              <Button
                size="sm"
                variant="secondary"
                isPending={busy === "offline"}
                onClick={() => void offline()}
              >
                下线
              </Button>
            ) : hasPublished ? (
              <Button
                size="sm"
                variant="secondary"
                isPending={busy === "online"}
                onClick={() => void online()}
              >
                重新上线
              </Button>
            ) : null}
          </div>
        </div>
        <Table
          columns={versionColumns}
          dataSource={versions}
          rowKey="id"
          loading={versionsQuery.isPending}
          bordered
          pagination={false}
          emptyText="暂无版本记录，发布草稿后会生成 V1"
        />
      </SectionCard>

      <Modal
        open={Boolean(detailVersion)}
        onClose={() => setDetailVersion(undefined)}
        title={detailVersion ? `版本快照 V${detailVersion.versionNo}` : "版本快照"}
        footer={
          <div className="flex justify-end">
            <Button size="sm" variant="primary" onClick={() => setDetailVersion(undefined)}>
              关闭
            </Button>
          </div>
        }
      >
        {detailVersion ? (
          <div className="flex flex-col gap-3 text-xs">
            <div className="grid grid-cols-1 gap-2 md:grid-cols-2">
              <SnapshotField label="服务名称" value={detailVersion.name} />
              <SnapshotField label="调用路径" value={detailVersion.path} mono />
              <SnapshotField
                label="数据源"
                value={
                  dataSourceNames.get(detailVersion.dataSourceId)
                    ? `${dataSourceNames.get(detailVersion.dataSourceId)}（#${detailVersion.dataSourceId}）`
                    : `数据源 #${detailVersion.dataSourceId}`
                }
              />
              <SnapshotField
                label="鉴权模式"
                value={api.authMode === "API_KEY" ? "API Key" : "无需鉴权"}
              />
              <SnapshotField label="最大返回行数" value={formatCount(detailVersion.maxRows)} />
              <SnapshotField
                label="超时时间"
                value={`${formatCount(detailVersion.timeoutSeconds)} 秒`}
              />
              <SnapshotField
                label="分页"
                value={detailVersion.paginationEnabled ? "已开启" : "未开启"}
              />
              <SnapshotField
                label="命名参数"
                value={
                  detailVersion.parameterNames.length
                    ? detailVersion.parameterNames.join(", ")
                    : "-"
                }
              />
            </div>
            <div>
              <div className="mb-1 text-black/45">SQL</div>
              <pre className="max-h-60 overflow-auto rounded bg-black/5 p-3 text-xs">
                {detailVersion.sql}
              </pre>
            </div>
            <div>
              <div className="mb-1 text-black/45">过滤器</div>
              <FilterConfigSummary config={detailVersion.filterConfig} policies={maskPolicies} />
            </div>
            {detailVersion.description ? (
              <div>
                <span className="text-black/45">说明：</span>
                {detailVersion.description}
              </div>
            ) : null}
          </div>
        ) : null}
      </Modal>

      <Modal
        open={diffOpen}
        onClose={() => setDiffOpen(false)}
        title="版本对比"
        footer={
          <div className="flex justify-end">
            <Button size="sm" variant="primary" onClick={() => setDiffOpen(false)}>
              关闭
            </Button>
          </div>
        }
      >
        <div className="flex flex-col gap-3">
          <div className="grid grid-cols-1 gap-2 md:grid-cols-2">
            <div className="flex flex-col gap-1 text-xs">
              <span className="text-black/45">原版本</span>
              <Select
                size="small"
                items={selectItems}
                value={leftVersionId == null ? "draft" : String(leftVersionId)}
                onValueChange={(value) =>
                  setLeftVersionId(String(value) === "draft" ? undefined : Number(value))
                }
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="draft">
                    <SelectItemText>当前草稿</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                  {versions.map((version) => (
                    <SelectItem key={version.id} value={String(version.id)}>
                      <SelectItemText>{`V${version.versionNo} · ${version.name}`}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="flex flex-col gap-1 text-xs">
              <span className="text-black/45">新版本</span>
              <Select
                size="small"
                items={selectItems}
                value={rightVersionId == null ? "draft" : String(rightVersionId)}
                onValueChange={(value) =>
                  setRightVersionId(String(value) === "draft" ? undefined : Number(value))
                }
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="draft">
                    <SelectItemText>当前草稿</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                  {versions.map((version) => (
                    <SelectItem key={version.id} value={String(version.id)}>
                      <SelectItemText>{`V${version.versionNo} · ${version.name}`}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>
          <div className="flex items-center gap-2 text-xs">
            <Switch
              size="small"
              checked={onlyChanged}
              onCheckedChange={(checked) => setOnlyChanged(Boolean(checked))}
            />
            <span>仅显示变化项</span>
          </div>
          {diffQuery.isPending ? <div className="text-xs text-black/45">对比中...</div> : null}
          {!diffQuery.isPending && diffs.length === 0 ? (
            <Empty title="没有差异" description="两个版本的定义完全一致" className="min-h-32" />
          ) : (
            <Table
              columns={diffColumns}
              dataSource={diffs}
              rowKey="field"
              bordered
              pagination={false}
              emptyText="没有差异"
            />
          )}
        </div>
      </Modal>

      <Modal
        open={Boolean(pendingRollback)}
        onClose={() => setPendingRollback(undefined)}
        title="回滚版本"
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setPendingRollback(undefined)}>
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              isPending={busy === "rollback"}
              onClick={() => void confirmRollback()}
            >
              确认回滚
            </Button>
          </div>
        }
      >
        <p className="text-sm">
          确认将 API 回滚到 V{pendingRollback?.versionNo}
          ？线上将立即使用该版本快照，当前草稿修改会被覆盖。
        </p>
      </Modal>
    </>
  );
}

function SnapshotField({ label, value, mono }: { label: string; value: string; mono?: boolean }) {
  return (
    <div className="flex gap-2">
      <span className="w-24 shrink-0 text-black/45">{label}</span>
      <span className={mono ? "min-w-0 break-all font-mono" : "min-w-0 break-all"}>{value}</span>
    </div>
  );
}
