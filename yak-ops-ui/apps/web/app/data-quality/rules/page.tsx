import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Checkbox,
  Input,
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
import { Link, useSearchParams } from "react-router-dom";

import {
  deleteQualityRule,
  listQualityRuleTemplates,
  listQualityRules,
  listQualityTags,
  updateQualityRuleStatus,
  updateQualityRuleTags,
  type DataQualityQualityDimension,
  type DataQualityRule,
  type DataQualityRuleScope,
  type DataQualitySeverity,
} from "@/service/data-quality";
import { QualityPageShell } from "../components/quality-page-shell";
import { QualityLoadError } from "../components/quality-page-state";
import { ConfirmModal } from "../components/confirm-modal";
import { TagAssignmentModal, TagBadges, TagManagementModal } from "../components/quality-tags";
import { ThresholdSummary } from "../components/threshold-summary";
import {
  COMPARE_MODE_LABELS,
  QUALITY_DIMENSION_LABELS,
  QUALITY_DIMENSION_OPTIONS,
  RULE_SCOPE_LABELS,
  RULE_SCOPE_OPTIONS,
  SEVERITY_LABELS,
  SEVERITY_OPTIONS,
  severityTone,
} from "../presentation";
import { qualityKeys, useQualityScope } from "../query-keys";
import { RuleEditorModal } from "./rule-editor-body";

const PAGE_SIZE = 20;

function parsePage(search: URLSearchParams) {
  const raw = Number(search.get("page"));
  return Number.isSafeInteger(raw) && raw > 0 ? raw : 1;
}

export function DataQualityRuleListPage() {
  const scope = useQualityScope();
  const queryClient = useQueryClient();
  const [search, setSearch] = useSearchParams();
  const [keywordInput, setKeywordInput] = useState(search.get("keyword") ?? "");
  const [tableKeywordInput, setTableKeywordInput] = useState(search.get("tableKeyword") ?? "");
  const [editor, setEditor] = useState<{ mode: "create" | "edit"; rule?: DataQualityRule }>();
  const [deleteTarget, setDeleteTarget] = useState<DataQualityRule>();
  const [selectedIds, setSelectedIds] = useState<number[]>([]);
  const [tagManagerOpen, setTagManagerOpen] = useState(false);
  const [tagTarget, setTagTarget] = useState<{
    ids: number[];
    initialTagIds: number[];
    mode: "replace" | "batch";
    title: string;
  }>();

  const pageNo = parsePage(search);
  const keyword = search.get("keyword")?.trim() ?? "";
  const tableKeyword = search.get("tableKeyword")?.trim() ?? "";
  const templateCode = search.get("template") ?? "";
  const ruleScope = (search.get("scope") as DataQualityRuleScope | null) ?? "";
  const severity = (search.get("severity") as DataQualitySeverity | null) ?? "";
  const dimension = (search.get("dimension") as DataQualityQualityDimension | null) ?? "";
  const enabledParam = search.get("enabled") ?? "";
  const enabled = enabledParam === "true" ? true : enabledParam === "false" ? false : undefined;
  const tagParam = search.get("tag") ?? "";
  const tagId = Number(tagParam);
  const tagIdFilter = tagParam && Number.isSafeInteger(tagId) && tagId > 0 ? tagId : undefined;

  useEffect(() => {
    setKeywordInput(keyword);
    setTableKeywordInput(tableKeyword);
  }, [keyword, tableKeyword]);

  useEffect(() => {
    setSelectedIds([]);
  }, [
    pageNo,
    keyword,
    tableKeyword,
    templateCode,
    ruleScope,
    severity,
    dimension,
    enabledParam,
    tagParam,
  ]);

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

  const templatesQuery = useQuery({
    queryKey: qualityKeys.ruleTemplates(scope),
    queryFn: ({ signal }) => listQualityRuleTemplates(signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });
  const tagsQuery = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    enabled: Boolean(scope),
    staleTime: 30_000,
  });
  const tags = useMemo(() => tagsQuery.data ?? [], [tagsQuery.data]);
  const query = useQuery({
    queryKey: [
      ...qualityKeys.rules(scope),
      pageNo,
      keyword,
      tableKeyword,
      templateCode,
      ruleScope,
      severity,
      dimension,
      enabledParam,
      tagParam,
    ],
    queryFn: ({ signal }) =>
      listQualityRules(
        {
          pageNo,
          pageSize: PAGE_SIZE,
          keyword: keyword || undefined,
          tableKeyword: tableKeyword || undefined,
          templateCode: templateCode || undefined,
          ruleScope: ruleScope || undefined,
          severity: severity || undefined,
          qualityDimension: dimension || undefined,
          enabled,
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

  const selectedSet = useMemo(() => new Set(selectedIds), [selectedIds]);

  const toggleEnabled = async (rule: DataQualityRule) => {
    try {
      await updateQualityRuleStatus([rule.id], !rule.enabled);
      toast.success(rule.enabled ? "规则已停用" : "规则已启用");
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "更新规则状态失败");
    }
  };

  const batchUpdateStatus = async (enabledValue: boolean) => {
    if (selectedIds.length === 0) return;
    try {
      await updateQualityRuleStatus(selectedIds, enabledValue);
      toast.success(enabledValue ? "规则已批量启用" : "规则已批量停用");
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
      setSelectedIds([]);
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "批量更新规则状态失败");
    }
  };

  const toggleSelected = (ruleId: number, checked: boolean) => {
    setSelectedIds((current) => {
      if (checked) return current.includes(ruleId) ? current : [...current, ruleId];
      return current.filter((id) => id !== ruleId);
    });
  };

  const columns: TableColumns<DataQualityRule> = [
    {
      key: "select",
      title: "",
      width: 48,
      render: (_value, record) => (
        <Checkbox
          checked={selectedSet.has(record.id)}
          onCheckedChange={(checked) => toggleSelected(record.id, checked === true)}
        />
      ),
    },
    {
      key: "ruleName",
      title: "ID / 规则名称",
      minWidth: 220,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.id}
          </div>
          <div className="truncate text-[13px] font-medium">{record.ruleName}</div>
        </div>
      ),
    },
    {
      key: "severity",
      title: "重要程度",
      width: 96,
      render: (_value, record) => (
        <Badge tone={severityTone(record.severity)}>{SEVERITY_LABELS[record.severity]}</Badge>
      ),
    },
    {
      key: "table",
      title: "表名",
      minWidth: 200,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-[13px]">{record.tableName || record.dimensionTableId}</div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {[record.datasourceName, record.databaseName].filter(Boolean).join(" / ") || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "scope",
      title: "关联范围",
      width: 88,
      render: (_value, record) => (
        <div className="text-xs">
          <div>{RULE_SCOPE_LABELS[record.ruleScope]}</div>
          {record.fieldName ? (
            <div className="text-[var(--yak-components-muted-text)]">{record.fieldName}</div>
          ) : null}
        </div>
      ),
    },
    {
      key: "templateName",
      title: "规则模板",
      width: 180,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate">{record.templateName}</div>
          {record.compareMode && record.compareMode !== "FIXED" ? (
            <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
              {COMPARE_MODE_LABELS[record.compareMode]} · 基准 {record.baselineDays ?? 1} 天前
            </div>
          ) : null}
        </div>
      ),
    },
    {
      key: "threshold",
      title: "监控阈值",
      minWidth: 190,
      render: (_value, record) => (
        <ThresholdSummary
          templateName={record.templateName}
          summary={record.thresholdSummary}
          thresholds={record.thresholds}
        />
      ),
    },
    {
      key: "dimension",
      title: "维度",
      width: 80,
      render: (_value, record) =>
        record.qualityDimensionLabel ?? QUALITY_DIMENSION_LABELS[record.qualityDimension],
    },
    {
      key: "tags",
      title: "标签",
      minWidth: 150,
      render: (_value, record) => <TagBadges tags={record.tags} />,
    },
    {
      key: "enabled",
      title: "启用状态",
      width: 88,
      render: (_value, record) => (
        <Badge tone={record.enabled ? "success" : "neutral"}>
          {record.enabled ? "已启用" : "已停用"}
        </Badge>
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: 260,
      render: (_value, record) => (
        <div className="flex flex-wrap items-center gap-0.5 text-xs">
          <Button
            size="sm"
            variant="ghost"
            onClick={() => setEditor({ mode: "edit", rule: record })}
          >
            修改
          </Button>
          <Button
            size="sm"
            variant="ghost"
            onClick={() =>
              setTagTarget({
                ids: [record.id],
                initialTagIds: (record.tags ?? []).map((tag) => tag.id),
                mode: "replace",
                title: `编辑标签：${record.ruleName}`,
              })
            }
          >
            编辑标签
          </Button>
          <Link
            to={`/data-quality/executions?view=rule&ruleId=${record.id}`}
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
          >
            运行记录
          </Link>
          <Button size="sm" variant="ghost" onClick={() => void toggleEnabled(record)}>
            {record.enabled ? "停用" : "启用"}
          </Button>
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
      title="规则列表"
      extra={
        <div className="flex items-center gap-2">
          <Link
            to="/data-quality/tables?intent=create-rule"
            className="inline-flex h-7 items-center rounded bg-[var(--yak-color-primary)] px-3 text-xs text-white hover:opacity-90"
          >
            新建规则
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
            placeholder="搜索规则名称或 ID"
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
        <div className="w-[170px]">
          <Select<string>
            size="small"
            items={{
              ALL: "全部模板",
              ...Object.fromEntries(
                (templatesQuery.data ?? []).map((item) => [item.code, item.name]),
              ),
            }}
            value={templateCode || "ALL"}
            onValueChange={(value) =>
              updateSearch({ template: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>全部模板</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {(templatesQuery.data ?? []).map((item) => (
                <SelectItem key={item.code} value={item.code}>
                  <SelectItemText>{item.name}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[130px]">
          <Select<string>
            size="small"
            items={{ ALL: "全部范围", ...Object.fromEntries(RULE_SCOPE_OPTIONS) }}
            value={ruleScope || "ALL"}
            onValueChange={(value) => updateSearch({ scope: value === "ALL" ? undefined : value })}
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>全部范围</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {RULE_SCOPE_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[130px]">
          <Select<string>
            size="small"
            items={{ ALL: "全部强弱", ...Object.fromEntries(SEVERITY_OPTIONS) }}
            value={severity || "ALL"}
            onValueChange={(value) =>
              updateSearch({ severity: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>全部强弱</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {SEVERITY_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[130px]">
          <Select<string>
            size="small"
            items={{ ALL: "全部维度", ...Object.fromEntries(QUALITY_DIMENSION_OPTIONS) }}
            value={dimension || "ALL"}
            onValueChange={(value) =>
              updateSearch({ dimension: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>全部维度</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {QUALITY_DIMENSION_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[120px]">
          <Select<string>
            size="small"
            items={{ ALL: "全部状态", true: "已启用", false: "已停用" }}
            value={enabledParam || "ALL"}
            onValueChange={(value) =>
              updateSearch({ enabled: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {(["ALL", "true", "false"] as const).map((value) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>
                    {value === "ALL" ? "全部状态" : value === "true" ? "已启用" : "已停用"}
                  </SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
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
        <Button
          size="sm"
          variant="ghost"
          onClick={() => {
            setSearch({}, { replace: true });
            setKeywordInput("");
            setTableKeywordInput("");
          }}
        >
          重置
        </Button>
      </div>

      <div className="mt-2 flex flex-wrap items-center gap-2 text-xs">
        <Button
          size="sm"
          variant="secondary"
          isDisabled={records.length === 0}
          onClick={() =>
            setSelectedIds((current) => {
              const next = new Set(current);
              for (const record of records) next.add(record.id);
              return Array.from(next);
            })
          }
        >
          全选本页
        </Button>
        <Button
          size="sm"
          variant="ghost"
          isDisabled={selectedIds.length === 0}
          onClick={() => setSelectedIds([])}
        >
          清空选择
        </Button>
        <span className="text-[var(--yak-components-muted-text)]">
          已选择 {selectedIds.length} 条规则
        </span>
        <Button
          size="sm"
          variant="secondary"
          isDisabled={selectedIds.length === 0}
          onClick={() => void batchUpdateStatus(true)}
        >
          批量启用
        </Button>
        <Button
          size="sm"
          variant="secondary"
          isDisabled={selectedIds.length === 0}
          onClick={() => void batchUpdateStatus(false)}
        >
          批量停用
        </Button>
        <Button
          size="sm"
          variant="secondary"
          isDisabled={selectedIds.length === 0}
          onClick={() =>
            setTagTarget({
              ids: selectedIds,
              initialTagIds: [],
              mode: "batch",
              title: `批量编辑标签（${selectedIds.length} 条规则）`,
            })
          }
        >
          批量编辑标签
        </Button>
      </div>

      <div className="mt-3 min-h-0 flex-1 overflow-auto">
        {query.isError ? (
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "规则列表加载失败"}
            onRetry={() => void query.refetch()}
          />
        ) : (
          <Table<DataQualityRule>
            columns={columns}
            dataSource={records}
            rowKey="id"
            size="small"
            loading={query.isPending || query.isFetching}
            pagination={false}
            emptyText="暂无规则，请到按表配置选择模型后新建规则"
          />
        )}
      </div>
      <div className="flex shrink-0 items-center justify-between pt-3 text-xs text-[var(--yak-components-muted-text)]">
        <span>共 {total} 条规则</span>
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

      {editor ? (
        <RuleEditorModal
          open
          mode={editor.mode}
          dimensionTableId={editor.rule?.dimensionTableId ?? ""}
          rule={editor.rule}
          onClose={() => setEditor(undefined)}
          onSaved={() => setEditor(undefined)}
        />
      ) : null}
      {tagManagerOpen ? <TagManagementModal open onClose={() => setTagManagerOpen(false)} /> : null}
      {tagTarget ? (
        <TagAssignmentModal
          open
          title={tagTarget.title}
          tags={tags}
          initialTagIds={tagTarget.initialTagIds}
          mode={tagTarget.mode}
          onClose={() => setTagTarget(undefined)}
          onSubmit={async (addTagIds, removeTagIds) => {
            await updateQualityRuleTags({
              ids: tagTarget.ids,
              addTagIds,
              removeTagIds,
            });
            toast.success("规则标签已更新");
            await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
            if (tagTarget.mode === "batch") setSelectedIds([]);
          }}
        />
      ) : null}
      {deleteTarget ? (
        <ConfirmModal
          open
          title="删除规则"
          message={`确定删除规则“${deleteTarget.ruleName}”吗？删除后将从关联的质量监控中移除。`}
          confirmLabel="删除"
          danger
          onClose={() => setDeleteTarget(undefined)}
          onConfirm={async () => {
            await deleteQualityRule(deleteTarget.id);
            toast.success("规则已删除");
            await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
            setDeleteTarget(undefined);
          }}
        />
      ) : null}
    </QualityPageShell>
  );
}
