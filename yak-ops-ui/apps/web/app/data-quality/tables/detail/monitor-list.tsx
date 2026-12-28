import { Button, Skeleton, Table, type TableColumns } from "@yak-ops/yak-ui";
import { RotateCcw } from "lucide-react";
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import type { DataQualityMonitor } from "@/service/data-quality";
import {
  PAGE_SIZE,
  QualityFilter,
  QualitySearch,
  useQualityListSearch,
  useQualityPagination,
} from "../../components/quality-list-search";
import { ActionSkeleton, listSkeletonRows, nameSkeleton, totalSkeleton } from "./list-skeleton";
import { QualityLoadError } from "../../components/quality-page-state";
import { formatDateTime, resultLabel, TRIGGER_TYPE_FILTER_OPTIONS } from "../../presentation";
import {
  MonitorActions,
  newMonitorPath,
  triggerLabel,
  useMonitorActions,
  useTableMonitors,
} from "./monitor-actions";

export function MonitorList({
  tableId,
  monitorCount,
}: {
  tableId: string;
  monitorCount?: number | null;
}) {
  const query = useTableMonitors(tableId);
  const navigate = useNavigate();
  const { search, updateSearch, pageNo } = useQualityListSearch();
  const keyword = search.get("keyword")?.toLowerCase();
  const owner = search.get("owner");
  const trigger = search.get("trigger");
  const owners = Array.from(new Set(query.data?.map((item) => item.ownerName).filter(Boolean)));
  const filtered = query.data?.filter(
    (item) =>
      (!keyword ||
        [item.id, item.monitorName, item.description].join(" ").toLowerCase().includes(keyword)) &&
      (!owner || item.ownerName === owner) &&
      (!trigger || (trigger === "NONE" ? !item.lastExecutionNo : item.lastTriggerType === trigger)),
  );
  const pagination = useQualityPagination(filtered?.length);
  const records = filtered?.slice((pageNo - 1) * PAGE_SIZE, pageNo * PAGE_SIZE) ?? [];
  const [selection, setSelection] = useState<{ filter: string; ids: number[] }>();
  const filter = search.toString();
  const selected = records
    .filter((item) => selection?.filter === filter && selection.ids.includes(item.id))
    .map((item) => item.id);
  const { dialog, setAction } = useMonitorActions(() => setSelection(undefined));
  const columns: TableColumns<DataQualityMonitor> = [
    {
      key: "monitor",
      renderSkeleton: nameSkeleton,
      title: "ID / 名称 / 描述",
      minWidth: 220,
      render: (_, item) => (
        <div>
          <div className="text-[var(--yak-components-muted-text)]">{item.id}</div>
          <Link
            className="block truncate font-medium hover:text-[var(--yak-color-primary)] hover:underline"
            to={"?tab=rules&monitorId=" + item.id}
          >
            {item.monitorName}
          </Link>
          {item.description && (
            <div
              className="truncate text-[var(--yak-components-muted-text)]"
              title={item.description}
            >
              {item.description}
            </div>
          )}
        </div>
      ),
    },
    {
      key: "trigger",
      renderSkeleton: () => <Skeleton width={56} height={12} />,
      title: "最近触发方式",
      width: 140,
      render: (_, item) => triggerLabel(item),
    },
    {
      key: "count",
      renderSkeleton: () => <Skeleton width={36} height={12} />,
      title: "已启用 / 总规则数",
      width: 145,
      render: (_, item) => item.enabledRuleCount + " / " + item.ruleCount,
    },
    {
      key: "owner",
      renderSkeleton: () => <Skeleton width={66} height={12} />,
      title: "责任人",
      dataIndex: "ownerName",
      width: 150,
      ellipsis: true,
    },
    {
      key: "result",
      renderSkeleton: () => <Skeleton width={40} height={12} />,
      title: "最近结果",
      width: 108,
      render: (_, item) =>
        item.lastExecutionNo ? (
          <Link
            className="hover:underline"
            to={"/data-quality/executions/" + encodeURIComponent(item.lastExecutionNo)}
          >
            {resultLabel(item.lastCheckResult)}
          </Link>
        ) : (
          "—"
        ),
    },
    {
      key: "date",
      title: "最近更新时间",
      width: 174,
      render: (_, item) => formatDateTime(item.updateTime),
    },
    {
      key: "actions",
      renderSkeleton: () => <ActionSkeleton widths={[24, 24, 40]} />,
      title: "操作",
      fixed: "right",
      width: 164,
      render: (_, item) => <MonitorActions monitor={item} onAction={setAction} />,
    },
  ];
  return (
    <>
      <div className="mb-2 flex flex-wrap items-center gap-2">
        <Button size="sm" variant="primary" onClick={() => navigate(newMonitorPath(tableId))}>
          新建质量监控
        </Button>
        <QualitySearch name="keyword" placeholder="搜索监控名称、描述或 ID" className="w-56" />
        <QualityFilter
          name="owner"
          label="责任人"
          options={owners.map((owner) => [owner, owner])}
          className="w-48"
        />
        <QualityFilter
          name="trigger"
          label="最近触发方式"
          options={[...TRIGGER_TYPE_FILTER_OPTIONS, ["NONE", "未运行"]]}
          className="w-44"
        />
        <Button
          size="sm"
          variant="ghost"
          className="ml-auto"
          onClick={() => updateSearch({ keyword: null, owner: null, trigger: null })}
        >
          <RotateCcw size={12} />
          重置
        </Button>
      </div>
      {query.isError ? (
        <QualityLoadError message={query.error.message} onRetry={() => void query.refetch()} />
      ) : (
        <Table<DataQualityMonitor>
          rowKey="id"
          size="small"
          loading={query.isPending}
          scroll={{ x: true }}
          className="@container"
          emptyClassName="sticky left-0 w-[100cqw]"
          columns={columns}
          dataSource={records}
          skeletonRows={listSkeletonRows(monitorCount)}
          rowHeight={query.isPending ? 48 : undefined}
          pagination={query.isPending ? { ...pagination, renderTotal: totalSkeleton } : pagination}
          emptyText={keyword || owner || trigger ? "没有符合条件的监控" : "暂无质量监控"}
          rowSelection={{
            selectedRowKeys: selected,
            onChange: (_, rows) => setSelection({ filter, ids: rows.map((item) => item.id) }),
          }}
          footer={
            <Button
              size="sm"
              variant="outline"
              isDisabled={!selected.length}
              onClick={() => setAction({ kind: "batch", ids: selected })}
            >
              批量编辑标签
            </Button>
          }
        />
      )}
      {dialog}
    </>
  );
}
