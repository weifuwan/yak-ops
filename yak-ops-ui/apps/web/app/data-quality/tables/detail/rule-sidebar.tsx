import { useRef, useState } from "react";
import { Button, Input, Skeleton } from "@yak-ops/yak-ui";
import { ChevronLeft, ChevronRight, Plus, RefreshCw } from "lucide-react";
import { Link } from "react-router-dom";
import type { DataQualityMonitor, DataQualityTable } from "@/service/data-quality";
import { useQualityListSearch } from "../../components/quality-list-search";
import { QualityLoadError } from "../../components/quality-page-state";
import { resultLabel } from "../../presentation";
import { useTableMonitors, newMonitorPath, triggerLabel } from "./monitor-actions";

export const groups = [
  ["ALL", "全部规则"],
  ["true", "已关联质量监控的规则"],
  ["false", "未关联质量监控的规则"],
] as const;
const muted = "text-[var(--yak-components-muted-text)]";

export function RuleSidebar({
  tableId,
  table,
  monitorId,
  linked,
  onTags,
}: {
  tableId: string;
  table?: DataQualityTable;
  monitorId?: number;
  linked: string;
  onTags: (monitor: DataQualityMonitor) => void;
}) {
  const { updateSearch } = useQualityListSearch();
  const query = useTableMonitors(tableId);
  const [keyword, setKeyword] = useState("");
  const [collapsed, setCollapsed] = useState(false);
  const [mobile, setMobile] = useState(false);
  const [width, setWidth] = useState(300);
  const drag = useRef<{ x: number; width: number }>();
  const resize = (value: number) => setWidth(Math.min(420, Math.max(220, value)));
  const total = table?.ruleCount ?? 0;
  const count = table?.linkedRuleCount ?? 0;
  const items = query.data?.filter((item) =>
    [item.id, item.monitorName, item.description]
      .join(" ")
      .toLowerCase()
      .includes(keyword.trim().toLowerCase()),
  );
  function select(id?: number, group?: string) {
    updateSearch({ monitorId: id, linked: group === "ALL" ? undefined : group });
    setMobile(false);
  }
  return (
    <>
      <div className="mt-2 ml-2 self-start @min-[760px]:hidden">
        <Button size="sm" variant="ghost" aria-expanded={mobile} onClick={() => setMobile(!mobile)}>
          {mobile ? "收起" : "展开"}规则分类与监控
        </Button>
      </div>
      <aside
        aria-label="规则分类与监控"
        style={{ width }}
        className={`shrink-0 overflow-y-auto px-5 py-4 @max-[760px]:max-h-64 @max-[760px]:!w-full ${collapsed ? "@min-[760px]:hidden" : ""} ${mobile ? "" : "@max-[760px]:hidden"}`}
      >
        <h2 className="mb-2 font-semibold">规则管理</h2>
        {groups.map(([key, label], index) => (
          <button
            type="button"
            key={key}
            aria-pressed={!monitorId && linked === key}
            className="flex h-8 w-full cursor-pointer items-center justify-between rounded-sm px-2 hover:bg-[var(--yak-color-hover)] aria-pressed:bg-[var(--yak-color-surface)] aria-pressed:text-[var(--yak-color-primary)]"
            onClick={() => select(undefined, key)}
          >
            {label}
            <span className="rounded bg-[var(--yak-color-surface)] px-1 font-semibold tabular-nums">
              {table ? (
                [total, count, Math.max(0, total - count)][index]
              ) : (
                <Skeleton width={12} height={12} />
              )}
            </span>
          </button>
        ))}
        <div className="mt-4 mb-1 flex items-center gap-2">
          <h2 className="mr-auto font-semibold">质量监控视角</h2>
          <Link
            aria-label="新建质量监控"
            title="新建质量监控"
            to={newMonitorPath(tableId)}
            className="hover:text-[var(--yak-color-primary)]"
          >
            <Plus size={16} />
          </Link>
          <Button
            size="sm"
            variant="ghost"
            isIconOnly
            aria-label="刷新质量监控"
            isDisabled={query.isFetching}
            onClick={() => void query.refetch()}
          >
            <RefreshCw size={13} />
          </Button>
        </div>
        <Input
          size="small"
          type="search"
          variant="outlined"
          aria-label="搜索质量监控"
          placeholder="搜索监控名称或 ID"
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
        />
        <div className="mt-2 space-y-2">
          {query.isError ? (
            <QualityLoadError message={query.error.message} onRetry={() => void query.refetch()} />
          ) : query.isPending ? (
            <div
              aria-busy="true"
              className="space-y-2 rounded-sm border border-[var(--yak-components-panel-border)] px-2 py-3"
            >
              <div className="flex justify-between">
                <Skeleton width="32%" height={12} />
                <Skeleton width={48} height={12} />
              </div>
              {["72%", "46%", "62%", "58%", "48%", "34%"].map((width) => (
                <Skeleton key={width} width={width} height={12} />
              ))}
            </div>
          ) : items?.length ? (
            items.map((item) => (
              <div
                key={item.id}
                className="relative rounded-sm border border-[var(--yak-components-panel-border)] hover:bg-[var(--yak-color-hover)] data-[active=true]:border-transparent data-[active=true]:bg-[color-mix(in_srgb,var(--yak-color-primary)_11%,transparent)]"
                data-active={item.id === monitorId}
              >
                <button
                  type="button"
                  aria-pressed={item.id === monitorId}
                  onClick={() => select(item.id)}
                  className="block w-full cursor-pointer space-y-0.5 p-2 text-left leading-[18px]"
                >
                  <span className={muted}>ID: {item.id}</span>
                  <strong className="block truncate" title={item.monitorName}>
                    {item.monitorName}
                  </strong>
                  <span className={"block truncate " + muted} title={item.whereClause || "全表"}>
                    数据范围：{item.whereClause || "全表"}
                  </span>
                  <span className={"block " + muted}>最近触发方式：{triggerLabel(item)}</span>
                  <span className={"block " + muted}>
                    规则数：启用 {item.enabledRuleCount} / 总数 {item.ruleCount}
                  </span>
                  <span className={"block " + muted}>
                    最近结果：{resultLabel(item.lastCheckResult)}
                  </span>
                  <span className={"block truncate " + muted}>
                    标签：{item.tags?.map((tag) => tag.tagName).join("、") || "—"}
                  </span>
                </button>
                <button
                  type="button"
                  className="absolute top-2 right-2 cursor-pointer text-[var(--yak-color-primary)] hover:underline"
                  onClick={() => onTags(item)}
                >
                  编辑标签
                </button>
              </div>
            ))
          ) : (
            <div className={"py-4 text-center " + muted}>
              {keyword ? "未找到匹配的监控" : "暂无质量监控"}
            </div>
          )}
        </div>
      </aside>
      <div className="relative w-px shrink-0 bg-[var(--yak-components-panel-border)] @max-[760px]:hidden">
        {!collapsed && (
          <div
            role="separator"
            aria-label="调整规则侧栏宽度"
            aria-orientation="vertical"
            tabIndex={0}
            aria-valuemin={220}
            aria-valuemax={420}
            aria-valuenow={width}
            className="absolute inset-y-0 -left-1 w-2 cursor-col-resize touch-none select-none hover:bg-[var(--yak-color-hover)]"
            onKeyDown={(event) => {
              if (event.key === "ArrowLeft" || event.key === "ArrowRight") {
                event.preventDefault();
                resize(width + (event.key === "ArrowLeft" ? -10 : 10));
              }
            }}
            onPointerDown={(event) => {
              event.currentTarget.setPointerCapture(event.pointerId);
              drag.current = { x: event.clientX, width };
            }}
            onPointerMove={(event) => {
              if (drag.current) resize(drag.current.width + event.clientX - drag.current.x);
            }}
            onLostPointerCapture={() => {
              drag.current = undefined;
            }}
          />
        )}
        <button
          type="button"
          className="absolute top-1/2 z-10 flex h-8 w-4 -translate-y-1/2 cursor-pointer items-center justify-center rounded-r border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] hover:text-[var(--yak-color-primary)]"
          aria-label={collapsed ? "展开规则侧栏" : "收起规则侧栏"}
          aria-expanded={!collapsed}
          onClick={() => setCollapsed(!collapsed)}
        >
          {collapsed ? <ChevronRight size={13} /> : <ChevronLeft size={13} />}
        </button>
      </div>
    </>
  );
}
