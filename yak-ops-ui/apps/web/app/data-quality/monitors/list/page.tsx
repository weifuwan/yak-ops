import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Field,
  FieldLabel,
  Input,
  Modal,
  DropdownMenu,
  DropdownMenuTrigger,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  Table,
  type TableColumns,
  toast,
} from "@yak-ops/yak-ui";
import { ChevronDown } from "lucide-react";
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";

import {
  deleteQualityMonitor,
  listQualityMonitors,
  listQualityTags,
  runQualityMonitor,
  updateQualityMonitorTags,
  type DataQualityMonitor,
} from "@/service/data-quality";
import { QualityListLayout, QualityListToolbar } from "../../components/quality-list-layout";
import {
  PAGE_SIZE,
  QualitySearch,
  QualityFilter,
  ResetFilters,
  useQualityListSearch,
  useQualityPagination,
} from "../../components/quality-list-search";
import { QualityLoadError } from "../../components/quality-page-state";
import { ConfirmModal } from "../../components/confirm-modal";
import { TagAssignmentModal, TagBadges, TagManagementModal } from "../../components/quality-tags";
import { formatDateTime, resultLabel, resultTone } from "../../presentation";
import { useQualitySourceFilter } from "../../published-sources";
import { qualityKeys, useQualityScope } from "../../query-keys";

function previousDateString() {
  const date = new Date();
  date.setDate(date.getDate() - 1);
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${date.getFullYear()}-${month}-${day}`;
}

export function DataQualityMonitorListPage() {
  const scope = useQualityScope();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const { search, updateSearch, pageNo } = useQualityListSearch();
  const { datasourceId, ready, sources } = useQualitySourceFilter();
  const [selectedIds, setSelectedIds] = useState<number[]>([]);
  const [deleteTarget, setDeleteTarget] = useState<DataQualityMonitor>();
  const [runTarget, setRunTarget] = useState<DataQualityMonitor>();
  const [businessDate, setBusinessDate] = useState(previousDateString);
  const [runError, setRunError] = useState<string>();
  const [runningId, setRunningId] = useState<number>();
  const [tagManagerOpen, setTagManagerOpen] = useState(false);
  const [tagTarget, setTagTarget] = useState<DataQualityMonitor | number[]>();

  const keyword = search.get("keyword")?.trim() ?? "";
  const tableKeyword = search.get("tableKeyword")?.trim() ?? "";
  const owner = search.get("owner")?.trim() ?? "";
  const dimensionTableId = search.get("dimensionTableId") ?? "";
  const tagParam = search.get("tag") ?? "";
  const tagId = Number(tagParam);
  const tagIdFilter = tagParam && Number.isSafeInteger(tagId) && tagId > 0 ? tagId : undefined;

  const tagsQuery = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    enabled: Boolean(scope),
    staleTime: 30_000,
  });
  const tags = tagsQuery.data ?? [];
  const query = useQuery({
    queryKey: [
      ...qualityKeys.monitors(scope),
      pageNo,
      datasourceId,
      keyword,
      tableKeyword,
      owner,
      dimensionTableId,
      tagParam,
    ],
    queryFn: ({ signal }) =>
      listQualityMonitors(
        {
          pageNo,
          pageSize: PAGE_SIZE,
          datasourceId,
          keyword: keyword || undefined,
          tableKeyword: tableKeyword || undefined,
          owner: owner || undefined,
          dimensionTableId: dimensionTableId || undefined,
          tagId: tagIdFilter,
        },
        signal,
      ),
    enabled: Boolean(scope) && ready,
  });
  const records = ready ? (query.data?.totalList ?? []) : [];
  const pagination = useQualityPagination(ready ? query.data?.total : undefined);
  const selected = records
    .filter((record) => selectedIds.includes(record.id))
    .map((record) => record.id);

  const openRunDialog = (monitor: DataQualityMonitor) => {
    setRunError(undefined);
    setBusinessDate(previousDateString());
    setRunTarget(monitor);
  };

  const runMonitor = async (monitor: DataQualityMonitor, date: string) => {
    if (!date) {
      setRunError("请选择业务日期");
      return;
    }
    setRunningId(monitor.id);
    setRunError(undefined);
    try {
      const execution = await runQualityMonitor(monitor.id, date);
      toast.success("已触发测试运行");
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
      setRunTarget(undefined);
      navigate(`/data-quality/executions/${encodeURIComponent(execution.executionNo)}`);
    } catch (error) {
      const message = error instanceof Error ? error.message : "触发运行失败";
      setRunError(message);
      toast.error(message);
    } finally {
      setRunningId(undefined);
    }
  };

  const columns: TableColumns<DataQualityMonitor> = [
    {
      key: "monitorName",
      title: "质量监控 ID / 名称 / 描述",
      minWidth: 220,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="text-xs text-[var(--yak-components-muted-text)]">{record.id}</div>
          <Link
            to={`/data-quality/monitors/${record.id}/edit`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.monitorName}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.description || record.ownerName || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "table",
      title: "表名",
      minWidth: 210,
      render: (_value, record) => (
        <div className="min-w-0">
          <Link
            to={`/data-quality/tables/${encodeURIComponent(record.dimensionTableId)}?tab=monitors`}
            className="block truncate text-xs text-[var(--yak-color-primary)] hover:underline"
          >
            {record.tableName || record.dimensionTableName || record.dimensionTableId}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {[record.datasourceName, record.databaseName].filter(Boolean).join(" / ") || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "tags",
      title: "标签",
      minWidth: 150,
      render: (_value, record) => <TagBadges tags={record.tags} />,
    },
    {
      key: "rules",
      title: "已启用 / 总规则数",
      width: 140,
      render: (_value, record) => `${record.enabledRuleCount} / ${record.ruleCount}`,
    },
    { key: "owner", title: "质量监控责任人", dataIndex: "ownerName", width: 140, ellipsis: true },
    {
      key: "lastResult",
      title: "最近结果",
      width: 110,
      render: (_value, record) => (
        <Badge tone={resultTone(record.lastCheckResult)}>
          {resultLabel(record.lastCheckResult)}
        </Badge>
      ),
    },
    {
      key: "updateTime",
      title: "最近更新时间",
      dataIndex: "updateTime",
      width: 170,
      render: (value) => formatDateTime(value as string | number | null),
    },
    {
      key: "actions",
      title: "操作",
      width: 193,
      fixed: "right",
      render: (_value, record) => (
        <div className="flex items-center gap-3 whitespace-nowrap text-xs text-[var(--yak-color-primary)]">
          {record.lastExecutionNo ? (
            <Link
              to={`/data-quality/executions/${encodeURIComponent(record.lastExecutionNo)}`}
              className="hover:underline"
            >
              最近一次运行记录
            </Link>
          ) : (
            <Link
              to={`/data-quality/executions?view=monitor&monitorId=${record.id}`}
              className="hover:underline"
            >
              运行记录
            </Link>
          )}
          <DropdownMenu>
            <DropdownMenuTrigger
              aria-label={`${record.monitorName} 更多操作`}
              className="inline-flex cursor-pointer items-center gap-1 border-l border-[var(--yak-components-panel-border)] pl-3 hover:underline"
            >
              更多 <ChevronDown size={12} />
            </DropdownMenuTrigger>
            <DropdownMenuContent side="bottom" align="end" className="w-32">
              <DropdownMenuItem
                disabled={runningId !== undefined || record.enabledRuleCount === 0}
                onClick={() => openRunDialog(record)}
              >
                测试运行
              </DropdownMenuItem>
              <DropdownMenuItem
                onClick={() => navigate(`/data-quality/monitors/${record.id}/edit`)}
              >
                编辑监控
              </DropdownMenuItem>
              <DropdownMenuItem
                disabled={!tagsQuery.isSuccess}
                onClick={() => setTagTarget(record)}
              >
                编辑标签
              </DropdownMenuItem>
              <DropdownMenuSeparator />
              <DropdownMenuItem tone="danger" onClick={() => setDeleteTarget(record)}>
                删除
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      ),
    },
  ];

  return (
    <QualityListLayout
      title="质量监控"
      group="质量运维"
      extra={
        <>
          <Link
            to={
              datasourceId
                ? `/data-quality/tables?datasourceId=${datasourceId}`
                : "/data-quality/tables"
            }
            className="inline-flex h-7 items-center rounded border border-[var(--yak-components-control-border)] px-3 text-xs hover:bg-[var(--yak-color-hover)]"
          >
            按表新建监控
          </Link>
          <Button size="sm" variant="secondary" onClick={() => setTagManagerOpen(true)}>
            标签管理
          </Button>
        </>
      }
    >
      <div className="flex flex-wrap items-center gap-2">
        <QualityFilter
          name="tag"
          label="全部标签"
          options={tags.map((tag) => [String(tag.id), tag.tagName])}
        />
        <QualitySearch name="tableKeyword" placeholder="搜索模型名" className="w-64" />
        <QualitySearch name="keyword" placeholder="搜索监控名称" className="w-56" />
        <QualitySearch name="owner" placeholder="责任人" />
        {dimensionTableId && (
          <Button
            size="sm"
            variant="ghost"
            onClick={() => updateSearch({ dimensionTableId: undefined })}
          >
            清除模型筛选
          </Button>
        )}
        <ResetFilters />
      </div>
      {tagsQuery.isError && (
        <QualityLoadError message="监控标签加载失败" onRetry={() => void tagsQuery.refetch()} />
      )}
      <QualityListToolbar
        busy={!ready || query.isFetching}
        onRefresh={() => void query.refetch()}
      />
      {!ready && sources.isError ? (
        <QualityLoadError
          message="无法确认已发布的 Doris 数据源"
          onRetry={() => void sources.refetch()}
        />
      ) : query.isError ? (
        <QualityLoadError
          message={query.error instanceof Error ? query.error.message : "质量监控加载失败"}
          onRetry={() => void query.refetch()}
        />
      ) : (
        <Table<DataQualityMonitor>
          columns={columns}
          dataSource={records}
          rowKey="id"
          size="small"
          loading={!ready || query.isPending || query.isFetching}
          scroll={{ x: true }}
          pagination={pagination}
          rowSelection={{
            selectedRowKeys: selected,
            onChange: (_, rows) => setSelectedIds(rows.map((row) => row.id)),
          }}
          footer={
            <Button
              size="sm"
              variant="secondary"
              isDisabled={!selected.length || !tagsQuery.isSuccess}
              onClick={() => setTagTarget(selected)}
            >
              批量编辑标签{selected.length ? `（${selected.length}）` : ""}
            </Button>
          }
          emptyText="暂无质量监控，请从按表配置选择模型后新建"
        />
      )}
      {tagManagerOpen ? <TagManagementModal open onClose={() => setTagManagerOpen(false)} /> : null}
      {tagTarget ? (
        <TagAssignmentModal
          open
          mode={Array.isArray(tagTarget) ? "batch" : "replace"}
          title={
            Array.isArray(tagTarget)
              ? `批量编辑标签（${tagTarget.length} 个监控）`
              : `编辑标签：${tagTarget.monitorName}`
          }
          tags={tags}
          initialTagIds={
            Array.isArray(tagTarget) ? [] : (tagTarget.tags ?? []).map((tag) => tag.id)
          }
          onClose={() => setTagTarget(undefined)}
          onSubmit={async (addTagIds, removeTagIds) => {
            await updateQualityMonitorTags({
              ids: Array.isArray(tagTarget) ? tagTarget : [tagTarget.id],
              addTagIds,
              removeTagIds,
            });
            if (Array.isArray(tagTarget)) setSelectedIds([]);
            toast.success("监控标签已更新");
            await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
          }}
        />
      ) : null}
      {runTarget ? (
        <Modal
          open
          onClose={() => {
            if (runningId === undefined) setRunTarget(undefined);
          }}
          title="测试运行"
          width={480}
          footer={
            <div className="flex items-center justify-end gap-2">
              <Button
                size="sm"
                variant="secondary"
                isDisabled={runningId !== undefined}
                onClick={() => setRunTarget(undefined)}
              >
                取消
              </Button>
              <Button
                size="sm"
                variant="primary"
                isPending={runningId === runTarget.id}
                isDisabled={runningId !== undefined || !businessDate}
                onClick={() => void runMonitor(runTarget, businessDate)}
              >
                测试运行
              </Button>
            </div>
          }
        >
          <div className="space-y-3 text-sm">
            <div className="grid grid-cols-[96px_minmax(0,1fr)] gap-2 text-xs">
              <div className="text-[var(--yak-components-muted-text)]">质量监控</div>
              <div className="break-words font-medium">
                {runTarget.monitorName}（{runTarget.id}）
              </div>
              <div className="text-[var(--yak-components-muted-text)]">数据范围</div>
              <div className="break-words">{runTarget.whereClause || "全表"}</div>
              <div className="text-[var(--yak-components-muted-text)]">已启用规则数</div>
              <div>{runTarget.enabledRuleCount}</div>
            </div>
            <Field className="grid grid-cols-[96px_minmax(0,1fr)] items-center !gap-3">
              <FieldLabel required>业务日期</FieldLabel>
              <Input
                size="small"
                variant="outlined"
                type="date"
                value={businessDate}
                onChange={(event) => setBusinessDate(event.target.value)}
              />
            </Field>
            <div className="text-xs text-[var(--yak-components-muted-text)]">
              业务日期用于解析数据范围中的日期变量，默认取前一天。
            </div>
            {runError ? (
              <div className="text-xs text-[var(--yak-components-danger-text)]">{runError}</div>
            ) : null}
          </div>
        </Modal>
      ) : null}
      {deleteTarget ? (
        <ConfirmModal
          open
          title="删除质量监控"
          message={`确定删除质量监控“${deleteTarget.monitorName}”吗？关联规则不会被删除。`}
          confirmLabel="删除"
          danger
          onClose={() => setDeleteTarget(undefined)}
          onConfirm={async () => {
            await deleteQualityMonitor(deleteTarget.id);
            toast.success("质量监控已删除");
            await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
            setDeleteTarget(undefined);
          }}
        />
      ) : null}
    </QualityListLayout>
  );
}
