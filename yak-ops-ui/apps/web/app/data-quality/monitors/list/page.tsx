import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Field,
  FieldLabel,
  Input,
  Modal,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Table,
  type TableColumns,
  toast,
} from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";

import {
  deleteQualityMonitor,
  listQualityMonitors,
  listQualityTags,
  runQualityMonitor,
  updateQualityMonitorTags,
  type DataQualityMonitor,
} from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { ConfirmModal } from "../../components/confirm-modal";
import { TagAssignmentModal, TagBadges, TagManagementModal } from "../../components/quality-tags";
import { formatDateTime, resultLabel, resultTone } from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";

const PAGE_SIZE = 20;

function parsePage(search: URLSearchParams) {
  const raw = Number(search.get("page"));
  return Number.isSafeInteger(raw) && raw > 0 ? raw : 1;
}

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
  const [search, setSearch] = useSearchParams();
  const [keywordInput, setKeywordInput] = useState(search.get("keyword") ?? "");
  const [tableKeywordInput, setTableKeywordInput] = useState(search.get("tableKeyword") ?? "");
  const [ownerInput, setOwnerInput] = useState(search.get("owner") ?? "");
  const [deleteTarget, setDeleteTarget] = useState<DataQualityMonitor>();
  const [runTarget, setRunTarget] = useState<DataQualityMonitor>();
  const [businessDate, setBusinessDate] = useState(previousDateString);
  const [runError, setRunError] = useState<string>();
  const [runningId, setRunningId] = useState<number>();
  const [tagManagerOpen, setTagManagerOpen] = useState(false);
  const [tagTarget, setTagTarget] = useState<DataQualityMonitor>();

  const pageNo = parsePage(search);
  const keyword = search.get("keyword")?.trim() ?? "";
  const tableKeyword = search.get("tableKeyword")?.trim() ?? "";
  const owner = search.get("owner")?.trim() ?? "";
  const dimensionTableId = search.get("dimensionTableId") ?? "";
  const tagParam = search.get("tag") ?? "";
  const tagId = Number(tagParam);
  const tagIdFilter = tagParam && Number.isSafeInteger(tagId) && tagId > 0 ? tagId : undefined;

  useEffect(() => {
    setKeywordInput(keyword);
    setTableKeywordInput(tableKeyword);
    setOwnerInput(owner);
  }, [keyword, tableKeyword, owner]);

  const updateSearch = useCallback(
    (patch: Record<string, string | number | undefined | null>) => {
      setSearch(
        (current) => {
          const next = new URLSearchParams(current);
          for (const [key, value] of Object.entries(patch)) {
            if (value === undefined || value === null || value === "" || value === "ALL")
              next.delete(key);
            else next.set(key, String(value));
          }
          if (!("page" in patch)) next.delete("page");
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );

  const tagsQuery = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    enabled: Boolean(scope),
    staleTime: 30_000,
  });
  const tags = useMemo(() => tagsQuery.data ?? [], [tagsQuery.data]);
  const query = useQuery({
    queryKey: [
      ...qualityKeys.monitors(scope),
      pageNo,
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
          keyword: keyword || undefined,
          tableKeyword: tableKeyword || undefined,
          owner: owner || undefined,
          dimensionTableId: dimensionTableId || undefined,
          tagId: tagIdFilter,
        },
        signal,
      ),
    enabled: Boolean(scope),
    placeholderData: (previous, previousQuery) =>
      previousQuery?.queryKey[1] === scope ? previous : undefined,
  });
  const records = useMemo(() => query.data?.totalList ?? [], [query.data]);
  const total = query.data?.total ?? 0;

  useEffect(() => {
    if (query.isSuccess && records.length === 0 && total > 0 && pageNo > 1) {
      const lastPage = Math.max(1, Math.ceil(total / PAGE_SIZE));
      if (lastPage !== pageNo) updateSearch({ page: lastPage });
    }
  }, [pageNo, query.isSuccess, records.length, total, updateSearch]);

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
          <div className="truncate text-[13px]">
            {record.tableName || record.dimensionTableName || record.dimensionTableId}
          </div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {[record.datasourceName, record.databaseName].filter(Boolean).join(" / ") || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "rules",
      title: "已启用 / 总规则数",
      width: 140,
      render: (_value, record) => `${record.enabledRuleCount} / ${record.ruleCount}`,
    },
    { key: "owner", title: "质量监控责任人", dataIndex: "ownerName", width: 140, ellipsis: true },
    {
      key: "tags",
      title: "标签",
      minWidth: 150,
      render: (_value, record) => <TagBadges tags={record.tags} />,
    },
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
      width: 230,
      render: (_value, record) => (
        <div className="flex flex-wrap items-center gap-0.5">
          {record.lastExecutionNo ? (
            <Link
              to={`/data-quality/executions/${encodeURIComponent(record.lastExecutionNo)}`}
              className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
            >
              最近一次运行记录
            </Link>
          ) : null}
          <Button
            size="sm"
            variant="ghost"
            isPending={runningId === record.id}
            isDisabled={runningId !== undefined || record.enabledRuleCount === 0}
            onClick={() => openRunDialog(record)}
          >
            测试运行
          </Button>
          <Button size="sm" variant="ghost" onClick={() => setTagTarget(record)}>
            编辑标签
          </Button>
          <Link
            to={`/data-quality/monitors/${record.id}/edit`}
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
          >
            编辑
          </Link>
          <Button
            size="sm"
            variant="ghost"
            className="text-[var(--yak-components-danger-text)]"
            onClick={() => setDeleteTarget(record)}
          >
            删除
          </Button>
        </div>
      ),
    },
  ];

  return (
    <QualityPageShell
      title="质量监控"
      extra={
        <div className="flex items-center gap-2">
          <Link
            to="/data-quality/tables"
            className="inline-flex h-7 items-center rounded border border-[var(--yak-components-control-border)] px-3 text-xs text-[var(--yak-components-panel-text)] hover:bg-[var(--yak-color-hover)]"
          >
            按表新建监控
          </Link>
          <Button size="sm" variant="secondary" onClick={() => setTagManagerOpen(true)}>
            标签管理
          </Button>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={query.isFetching}
            onClick={() => void query.refetch()}
          >
            <RefreshCw size={14} className={query.isFetching ? "animate-spin" : undefined} />
            刷新
          </Button>
        </div>
      }
    >
      <div className="flex shrink-0 flex-wrap items-center gap-2">
        <div className="w-[170px]">
          <Input
            size="small"
            variant="outlined"
            value={keywordInput}
            placeholder="搜索监控名称"
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter")
                updateSearch({ keyword: keywordInput.trim() || undefined });
            }}
            onBlur={() => {
              if (keywordInput.trim() !== keyword) {
                updateSearch({ keyword: keywordInput.trim() || undefined });
              }
            }}
          />
        </div>
        <div className="w-[170px]">
          <Input
            size="small"
            variant="outlined"
            value={tableKeywordInput}
            placeholder="搜索模型名"
            onChange={(event) => setTableKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                updateSearch({ tableKeyword: tableKeywordInput.trim() || undefined });
              }
            }}
            onBlur={() => {
              if (tableKeywordInput.trim() !== tableKeyword) {
                updateSearch({ tableKeyword: tableKeywordInput.trim() || undefined });
              }
            }}
          />
        </div>
        <div className="w-[150px]">
          <Input
            size="small"
            variant="outlined"
            value={ownerInput}
            placeholder="责任人"
            onChange={(event) => setOwnerInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") updateSearch({ owner: ownerInput.trim() || undefined });
            }}
            onBlur={() => {
              if (ownerInput.trim() !== owner) {
                updateSearch({ owner: ownerInput.trim() || undefined });
              }
            }}
          />
        </div>
        <div className="w-[150px]">
          <Select<string>
            size="small"
            items={{
              ALL: "全部标签",
              ...Object.fromEntries(tags.map((tag) => [String(tag.id), tag.tagName])),
            }}
            value={tagParam || "ALL"}
            onValueChange={(value) => updateSearch({ tag: value === "ALL" ? undefined : value })}
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>全部标签</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {tags.map((tag) => (
                <SelectItem key={tag.id} value={String(tag.id)}>
                  <SelectItemText>{tag.tagName}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {dimensionTableId ? (
          <Button
            size="sm"
            variant="ghost"
            onClick={() => updateSearch({ dimensionTableId: undefined })}
          >
            清除模型筛选
          </Button>
        ) : null}
        <Button
          size="sm"
          variant="ghost"
          onClick={() => {
            setSearch({}, { replace: true });
            setKeywordInput("");
            setTableKeywordInput("");
            setOwnerInput("");
          }}
        >
          重置
        </Button>
      </div>
      <div className="mt-3 min-h-0 flex-1 overflow-auto">
        {query.isError ? (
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
            loading={query.isPending || query.isFetching}
            pagination={false}
            emptyText="暂无质量监控，请从按表配置选择模型后新建"
          />
        )}
      </div>
      <div className="flex shrink-0 items-center justify-between pt-3 text-xs text-[var(--yak-components-muted-text)]">
        <span>共 {total} 个质量监控</span>
        <div className="flex items-center gap-2">
          <Button
            size="sm"
            variant="secondary"
            isDisabled={pageNo <= 1}
            onClick={() => updateSearch({ page: pageNo - 1 > 1 ? pageNo - 1 : undefined })}
          >
            上一页
          </Button>
          <span>
            {pageNo} / {Math.max(1, Math.ceil(total / PAGE_SIZE))}
          </span>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={pageNo >= Math.max(1, Math.ceil(total / PAGE_SIZE))}
            onClick={() => updateSearch({ page: pageNo + 1 })}
          >
            下一页
          </Button>
        </div>
      </div>
      {tagManagerOpen ? <TagManagementModal open onClose={() => setTagManagerOpen(false)} /> : null}
      {tagTarget ? (
        <TagAssignmentModal
          open
          title={`编辑标签：${tagTarget.monitorName}`}
          tags={tags}
          initialTagIds={(tagTarget.tags ?? []).map((tag) => tag.id)}
          onClose={() => setTagTarget(undefined)}
          onSubmit={async (addTagIds, removeTagIds) => {
            await updateQualityMonitorTags({
              ids: [tagTarget.id],
              addTagIds,
              removeTagIds,
            });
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
    </QualityPageShell>
  );
}
