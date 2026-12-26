import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Button, Input, Modal, Textarea, toast } from "@yak-ops/yak-ui";
import { reviewApi, type Asset, type Pending } from "@/service/data-modeling/review";
import type { DorisPublishRequest } from "@/service/data-modeling/models/dimension-modeling";
import { useAuth } from "@/hooks/use-auth";
import { DorisPublishModal } from "../../models/dimension-modeling/workbench/components/doris-publish-modal";
import { changes } from "./changes";
import { useReview, type ReviewContext } from "./use-review";

const status = { PENDING: "待审核", APPROVED: "已审核", DRAFT: "草稿", PUBLISHED: "已发布" };
const labels = {
  TABLE: "模型表",
  ATOM: "原子指标",
  DERIVED: "派生指标",
  COMPOSITE: "复合指标",
  PERIOD: "时间周期",
  MODIFIER: "修饰词",
};
const error = (e: unknown) =>
  toast.warning(e instanceof Error ? e.message : "操作失败，请刷新重试");
type Mode = "members" | "compare";

export function ReviewActions({
  ctx,
  dirty,
  onChanged,
}: {
  ctx: ReviewContext;
  dirty: boolean;
  onChanged: () => void;
}) {
  const [mode, setMode] = useState<Mode>();
  const review = ctx.data;
  if (ctx.failed)
    return (
      <Button size="sm" variant="ghost" onClick={() => void ctx.refresh()}>
        权限加载失败，重试
      </Button>
    );
  if (!review) return null;
  return (
    <>
      <span className="text-xs text-[var(--yak-components-muted-text)]">
        {status[review.state]} · {review.ownerName}
        {!review.edit && !ctx.pending ? " · 只读" : ""}
        {review.publishedVersion && review.state !== "PUBLISHED"
          ? " · 线上 V" + review.publishedVersion
          : ""}
      </span>
      {review.manage && (
        <Button size="sm" variant="ghost" onClick={() => setMode("members")}>
          协作管理
        </Button>
      )}
      <Button
        size="sm"
        variant={ctx.pending && ctx.admin ? "primary" : "ghost"}
        isDisabled={dirty}
        onClick={() => setMode("compare")}
      >
        {ctx.pending && ctx.admin ? "审核变更" : "版本对比"}
      </Button>
      {review.reason && (
        <span
          className="max-w-48 truncate text-xs text-[var(--yak-color-danger)]"
          title={review.reason}
        >
          驳回 · {review.reason}
        </span>
      )}
      {mode === "members" && (
        <Members ctx={ctx} close={() => setMode(undefined)} onChanged={onChanged} />
      )}
      {mode === "compare" && (
        <ReviewDialog ctx={ctx} close={() => setMode(undefined)} onChanged={onChanged} />
      )}
    </>
  );
}

function Members({
  ctx,
  close,
  onChanged,
}: {
  ctx: ReviewContext;
  close: () => void;
  onChanged: () => void;
}) {
  const [transfer, setTransfer] = useState("");
  const [filter, setFilter] = useState("");
  const save = useMutation({
    mutationFn: ({ id, action }: { id: string; action: "transfer" | "remove" | "add" }) =>
      reviewApi.collaborate(ctx.asset, id, action),
    onSuccess: async (_, { action }) => {
      await ctx.refresh();
      toast.success("已更新协作权限");
      if (action === "transfer") {
        close();
        onChanged();
      }
    },
    onError: error,
  });
  const r = ctx.data;
  if (!r?.manage) return null;
  return (
    <Modal open centered width={520} title="协作管理" onClose={close}>
      <div className="space-y-3 text-sm">
        <p>负责人 · {r.ownerName}</p>
        <p className="text-xs text-[var(--yak-components-muted-text)]">
          可写成员可以协作编辑并提交审核。空间管理员始终可以管理。
        </p>
        <Input
          placeholder="搜索工作空间成员"
          value={filter}
          onChange={(event) => setFilter(event.target.value)}
        />
        <div className="max-h-72 overflow-y-auto">
          {Object.entries(r.members || {})
            .filter(([, name]) => name.includes(filter))
            .map(([id, name]) => {
              const editor = r.editors?.some((item) => String(item) === id);
              return (
                <div
                  key={id}
                  className="flex items-center gap-2 border-b border-[var(--yak-components-panel-border)] py-2"
                >
                  <span className="flex-1 truncate">{name}</span>
                  {String(r.projectOwner) !== id && (
                    <Button
                      size="sm"
                      variant="ghost"
                      isDisabled={save.isPending}
                      onClick={() => save.mutate({ id, action: editor ? "remove" : "add" })}
                    >
                      {editor ? "移除协作" : "添加协作"}
                    </Button>
                  )}
                  <Button
                    size="sm"
                    variant="secondary"
                    isDisabled={ctx.pending || save.isPending}
                    onClick={() => setTransfer(id)}
                  >
                    转交
                  </Button>
                </div>
              );
            })}
          {!Object.keys(r.members || {}).length && (
            <p className="py-4 text-center">暂无其他可写成员</p>
          )}
        </div>
        {transfer && (
          <div className="space-y-2">
            <p>确认转交给 {r.members?.[transfer]}？原负责人将失去负责人权限。</p>
            <Button
              size="sm"
              isPending={save.isPending}
              onClick={() => save.mutate({ id: transfer, action: "transfer" })}
            >
              确认转交
            </Button>
            <Button size="sm" variant="ghost" onClick={() => setTransfer("")}>
              取消
            </Button>
          </div>
        )}
      </div>
    </Modal>
  );
}

function ReviewDialog({
  ctx,
  close,
  onChanged,
}: {
  ctx: ReviewContext;
  close: () => void;
  onChanged: () => void;
}) {
  const { asset, data: review } = ctx;
  const [reason, setReason] = useState("");
  const [version, setVersion] = useState("");
  const [target, setTarget] = useState(false);
  const client = useQueryClient();
  const query = useQuery({
    queryKey: [...ctx.prefix, asset.type, asset.id, "compare", review?.revision, version],
    queryFn: () => reviewApi.compare(asset, Number(version) || undefined),
    enabled: Boolean(review),
    retry: false,
  });
  const info = query.data;
  const decide = useMutation({
    mutationFn: ({ approve, payload }: { approve: boolean; payload?: DorisPublishRequest }) =>
      reviewApi.decide(asset, review!.revision, approve, reason, payload),
    onSuccess: async (_, { approve }) => {
      close();
      toast.success(approve ? "已审核通过" : "已驳回");
      await client.invalidateQueries({ queryKey: ["modeling"] });
      onChanged();
    },
    onError: error,
  });
  const physical = asset.type === "TABLE" && info?.current.tableType !== "DIM";
  const canDecide =
    ctx.admin &&
    ctx.pending &&
    info &&
    info.revision === review?.revision &&
    !query.isFetching &&
    !query.isError;
  const rows = info ? changes(info) : [];
  if (target && info && review && canDecide)
    return (
      <DorisPublishModal
        projectCode={asset.projectCode}
        tableId={asset.id}
        tableType={String(info.current.tableType)}
        modelName={String(info.current.cnName)}
        fields={info.fields || []}
        open
        reviewRevision={review.revision}
        onApprove={async (payload) => {
          await decide.mutateAsync({ approve: true, payload });
        }}
        onOpenChange={setTarget}
        onModelUpdated={onChanged}
      />
    );
  return (
    <Modal
      open
      centered
      width={820}
      title={ctx.pending ? "待审核变更" : "版本对比"}
      onClose={close}
      footer={
        <>
          <Button size="sm" variant="secondary" onClick={close}>
            关闭
          </Button>
          {canDecide && (
            <>
              <Button
                size="sm"
                variant="secondary"
                isDisabled={!reason.trim() || decide.isPending}
                onClick={() => decide.mutate({ approve: false })}
              >
                驳回
              </Button>
              <Button
                size="sm"
                variant="primary"
                isPending={decide.isPending}
                onClick={() => (physical ? setTarget(true) : decide.mutate({ approve: true }))}
              >
                {physical ? "选择发布目标并预览 DDL" : "审核通过"}
              </Button>
            </>
          )}
        </>
      }
    >
      <div className="space-y-3 text-sm">
        <div className="flex flex-wrap items-center gap-3">
          <strong>{String(info?.current.cnName || labels[asset.type])}</strong>
          {review?.requester && <span>提交人 · {review.requester}</span>}
          <span>{info?.version ? "V" + info.version + " → 当前内容" : "首次提交"}</span>
          <Input
            className="ml-auto max-w-40"
            size="small"
            placeholder="指定对比版本号"
            value={version}
            onChange={(e) => setVersion(e.target.value.replace(/\D/g, ""))}
          />
        </div>
        {ctx.failed || query.isError ? (
          <p role="alert">无法获取变更，请检查版本号或刷新重试。</p>
        ) : !info ? (
          <p>正在读取变更…</p>
        ) : (
          <div className="max-h-[45vh] overflow-auto">
            <table className="w-full table-fixed text-left text-xs">
              <thead className="sticky top-0 bg-[var(--yak-components-muted-bg)]">
                <tr>
                  {["变更", "字段 / 属性", "原内容", "当前内容"].map((text, i) => (
                    <th key={text} className={i === 0 ? "w-14 p-2" : "p-2"}>
                      {text}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {rows.map((r, i) => (
                  <tr key={i} className="border-b border-[var(--yak-components-panel-border)]">
                    <td
                      className={r.action === "删除" ? "p-2 text-[var(--yak-color-danger)]" : "p-2"}
                    >
                      {r.action}
                    </td>
                    {[r.key, r.before, r.after].map((v, j) => (
                      <td key={j} className="break-all p-2">
                        {v}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
            {!rows.length && <p className="p-4 text-center">没有结构或属性变更</p>}
          </div>
        )}
        {review?.reason && <p className="break-all">驳回原因 · {review.reason}</p>}
        {canDecide && (
          <Textarea
            placeholder="驳回时请填写原因"
            maxLength={1000}
            rows={2}
            value={reason}
            onValueChange={(v) => setReason(String(v || ""))}
          />
        )}
      </div>
    </Modal>
  );
}

function QueueItem({ asset, close }: { asset: Asset; close: () => void }) {
  const ctx = useReview(asset);
  return <ReviewDialog ctx={ctx} close={close} onChanged={close} />;
}

export function ReviewQueue({ projectCode }: { projectCode: string }) {
  const { currentUser } = useAuth();
  const [page, setPage] = useState(1);
  const [active, setActive] = useState<Pending>();
  const [open, setOpen] = useState(false);
  const queue = useQuery({
    queryKey: ["modeling", "reviews", projectCode, currentUser?.id, "queue", page],
    queryFn: () => reviewApi.pending(projectCode, page),
    enabled: Boolean(projectCode && currentUser?.id),
    refetchInterval: 30000,
  });
  return (
    <>
      <Button variant="secondary" onClick={() => setOpen(true)}>
        待审核 · {queue.data?.total ?? "…"}
      </Button>
      {open && !active && (
        <Modal open centered title="工作空间 · 待审核" width={660} onClose={() => setOpen(false)}>
          {queue.isError ? (
            <Button onClick={() => void queue.refetch()}>加载失败，重试</Button>
          ) : !queue.data ? (
            <p>正在加载…</p>
          ) : !queue.data.totalList.length ? (
            <p>暂无待审核内容</p>
          ) : (
            queue.data.totalList.map((item) => (
              <div
                key={item.revision}
                className="flex items-center gap-3 border-b border-[var(--yak-components-panel-border)] py-2 text-sm"
              >
                <span>{labels[item.assetType]}</span>
                <span className="flex-1 truncate">{item.assetName}</span>
                <span>{item.updateBy}</span>
                <Button size="sm" variant="ghost" onClick={() => setActive(item)}>
                  查看变更
                </Button>
              </div>
            ))
          )}
          <div className="mt-3 flex justify-end gap-2">
            <Button
              size="sm"
              variant="secondary"
              isDisabled={page <= 1}
              onClick={() => setPage(page - 1)}
            >
              上一页
            </Button>
            <Button
              size="sm"
              variant="secondary"
              isDisabled={page >= (queue.data?.totalPage || 1)}
              onClick={() => setPage(page + 1)}
            >
              下一页
            </Button>
          </div>
        </Modal>
      )}
      {active && (
        <QueueItem
          asset={{ projectCode, type: active.assetType, id: active.assetId }}
          close={() => setActive(undefined)}
        />
      )}
    </>
  );
}
