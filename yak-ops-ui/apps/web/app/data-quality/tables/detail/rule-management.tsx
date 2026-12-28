import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Button, Skeleton, Switch, Table, toast, type TableColumns } from "@yak-ops/yak-ui";
import { ListFilter, RotateCcw, X } from "lucide-react";
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  deleteQualityRule,
  getQualityMonitor,
  listQualityRules,
  listQualityRuleTemplates,
  listQualityTags,
  updateQualityMonitor,
  updateQualityRuleStatus,
  updateQualityRuleTags,
  type DataQualityMonitor,
  type DataQualityRule,
  type DataQualityRuleListParams,
  type DataQualityRulePayload,
  type DataQualityTable,
  type DataQualityTag,
} from "@/service/data-quality";
import { ConfirmModal } from "../../components/confirm-modal";
import {
  PAGE_SIZE,
  QualityFilter,
  QualitySearch,
  useQualityListSearch,
  useQualityPagination,
} from "../../components/quality-list-search";
import { ActionSkeleton, listSkeletonRows, nameSkeleton, totalSkeleton } from "./list-skeleton";
import { QualityLoadError } from "../../components/quality-page-state";
import { TagAssignmentModal } from "../../components/quality-tags";
import { ThresholdSummary } from "../../components/threshold-summary";
import {
  QUALITY_DIMENSION_LABELS,
  QUALITY_DIMENSION_OPTIONS,
  RULE_SCOPE_LABELS,
  RULE_SCOPE_OPTIONS,
  SEVERITY_LABELS,
  SEVERITY_OPTIONS,
} from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { RuleEditorModal } from "../../rules/rule-editor-body";
import {
  MonitorActions,
  newMonitorPath,
  useMonitorActions,
  useTableMonitors,
} from "./monitor-actions";
import { OperationLog } from "./operation-log";
import { groups, RuleSidebar } from "./rule-sidebar";

async function addMonitorRule(item: DataQualityMonitor, rule: DataQualityRulePayload) {
  const monitor = await getQualityMonitor(item.id);
  if (monitor.dimensionTableId !== rule.dimensionTableId || monitor.revision !== item.revision)
    throw new Error("监控配置已更改，请刷新后重试");
  await updateQualityMonitor(item.id, {
    dimensionTableId: monitor.dimensionTableId,
    expectedRevision: monitor.revision,
    monitorName: monitor.monitorName,
    description: monitor.description,
    owner: monitor.ownerName,
    whereClause: monitor.whereClause,
    workerGroup: monitor.workerGroup ?? undefined,
    tenantCode: monitor.tenantCode ?? undefined,
    compareDatasets: monitor.compareDatasets,
    alertPolicy: monitor.alertPolicy,
    alertGroupId: monitor.alertGroupId,
    blockPolicy: monitor.blockPolicy,
    blockEnforcementEnabled: !!monitor.blockEnforcementEnabled,
    ruleIds: monitor.rules.map((r) => r.id),
    newRules: [rule],
  });
}

const sizes = [10, PAGE_SIZE, 50, 100];
const clearFilters = {
  keyword: null,
  template: null,
  scope: null,
  severity: null,
  enabled: null,
  tag: null,
  dimension: null,
};
export function RuleManagement({
  tableId: dimensionTableId,
  table,
}: {
  tableId: string;
  table?: DataQualityTable;
}) {
  const { search, updateSearch, pageNo } = useQualityListSearch();
  const scope = useQualityScope();
  const navigate = useNavigate();
  const monitors = useTableMonitors(dimensionTableId);
  const monitorId = Number(search.get("monitorId")) || undefined;
  const monitor = monitors.data?.find((item) => item.id === monitorId);
  const group = groups.find(([key]) => key === search.get("linked")) ?? groups[0];
  const { dialog, setAction } = useMonitorActions();
  const [more, setMore] = useState(search.has("tag") || search.has("dimension"));
  const [editing, setEditing] = useState<DataQualityRule>();
  const templates = useQuery({
    queryKey: qualityKeys.ruleTemplates(scope),
    queryFn: ({ signal }) => listQualityRuleTemplates(signal),
    staleTime: 60000,
  });
  const tags = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    staleTime: 30000,
  });
  const pageSize = sizes.find((size) => size === Number(search.get("pageSize"))) ?? PAGE_SIZE;
  const params: DataQualityRuleListParams = {
    dimensionTableId,
    monitorId,
    pageNo,
    pageSize,
    linked: monitorId || group[0] === "ALL" ? undefined : group[0] === "true",
    keyword: search.get("keyword") || undefined,
    templateCode: search.get("template") || undefined,
    severity: SEVERITY_OPTIONS.find(([key]) => key === search.get("severity"))?.[0],
    ruleScope: RULE_SCOPE_OPTIONS.find(([key]) => key === search.get("scope"))?.[0],
    qualityDimension: QUALITY_DIMENSION_OPTIONS.find(
      ([key]) => key === search.get("dimension"),
    )?.[0],
    enabled: search.has("enabled") ? search.get("enabled") === "true" : undefined,
    tagId: Number(search.get("tag")) || undefined,
  };
  const rules = useQuery({
    queryKey: [...qualityKeys.rules(scope), "table", params],
    queryFn: ({ signal }) => listQualityRules(params, signal),
    staleTime: 30000,
  });
  const pagination = useQualityPagination(rules.data?.total, pageSize);
  const clearMonitor = () => updateSearch({ monitorId: null, linked: null });
  const close = (created = false) => {
    setEditing(undefined);
    if (created)
      updateSearch({
        ...clearFilters,
        create: null,
        linked: group[0] === "false" ? "false" : null,
      });
    else if (search.has("create")) updateSearch({ create: null, page: pageNo });
  };
  const creating = search.get("create") === "1";
  return (
    <div className="flex h-full min-h-0 @max-[760px]:flex-col">
      <RuleSidebar
        tableId={dimensionTableId}
        table={table}
        linked={group[0]}
        monitorId={monitorId}
        onTags={(monitor) => setAction({ kind: "tags", monitor })}
      />
      <section className="min-h-0 min-w-0 flex-1 overflow-auto px-5 py-4">
        <div className="mb-4 flex flex-wrap items-center gap-2 border-b border-[var(--yak-components-panel-border)] pb-3">
          {monitorId && monitors.isPending ? (
            <>
              <Skeleton width={140} />
              <Skeleton width={80} height={28} />
              <Skeleton width={28} height={28} />
            </>
          ) : (
            <>
              <h2 className="max-w-full truncate font-medium">
                {monitorId ? monitor?.monitorName || "质量监控 #" + monitorId : group[1]}
              </h2>
              {monitor ? (
                <MonitorActions toolbar monitor={monitor} onAction={setAction} />
              ) : monitorId ? (
                <Button size="sm" variant="ghost" onClick={clearMonitor}>
                  返回全部规则
                </Button>
              ) : (
                <>
                  {table ? (
                    <span className="mr-2 text-[var(--yak-components-muted-text)]">
                      启用 {table.enabledRuleCount ?? 0} / 总数 {table.ruleCount ?? 0}
                    </span>
                  ) : (
                    <Skeleton width={88} height={12} />
                  )}
                  <Button
                    size="sm"
                    variant="outline"
                    isDisabled={!table}
                    onClick={() => navigate(newMonitorPath(dimensionTableId))}
                  >
                    新建质量监控
                  </Button>
                </>
              )}
            </>
          )}
        </div>
        <div className="mb-2 flex flex-wrap items-center gap-2">
          <Button
            size="sm"
            variant="primary"
            isDisabled={!table || (!!monitorId && !monitor)}
            onClick={() => updateSearch({ create: 1, page: pageNo })}
          >
            新建规则
          </Button>
          <QualitySearch name="keyword" placeholder="输入名称或 ID 搜索" className="w-52" />
          <QualityFilter
            label="规则模板"
            name="template"
            options={templates.data?.map((t) => [t.code, t.name]) ?? []}
            className="w-48"
          />
          <QualityFilter
            label="关联范围"
            name="scope"
            options={RULE_SCOPE_OPTIONS}
            className="w-36"
          />
          <QualityFilter
            label="重要程度"
            name="severity"
            options={SEVERITY_OPTIONS}
            className="w-36"
          />
          <QualityFilter
            label="启用状态"
            name="enabled"
            options={[
              ["true", "已启用"],
              ["false", "已停用"],
            ]}
            className="w-36"
          />
          <div className="ml-auto flex">
            <Button size="sm" variant="ghost" aria-expanded={more} onClick={() => setMore(!more)}>
              <ListFilter size={13} />
              {more ? "收起" : params.tagId || params.qualityDimension ? "更多 · 已筛选" : "更多"}
            </Button>
            <Button
              size="sm"
              variant="ghost"
              onClick={() => {
                updateSearch(clearFilters);
                setMore(false);
              }}
            >
              <RotateCcw size={12} />
              重置
            </Button>
          </div>
          {more && (
            <div className="flex w-full flex-wrap gap-2">
              <QualityFilter
                label="标签"
                name="tag"
                options={tags.data?.map((t) => [String(t.id), t.tagName]) ?? []}
              />
              <QualityFilter
                label="质量维度"
                name="dimension"
                options={QUALITY_DIMENSION_OPTIONS}
              />
            </div>
          )}
        </div>
        {templates.isError && (
          <QualityLoadError message="规则模板加载失败" onRetry={() => void templates.refetch()} />
        )}
        {tags.isError && (
          <QualityLoadError message="标签加载失败" onRetry={() => void tags.refetch()} />
        )}
        {monitorId && (
          <Button size="sm" variant="secondary" className="mb-2" onClick={clearMonitor}>
            质量监控 ID：{monitorId}
            <X size={12} />
          </Button>
        )}
        {rules.isError ? (
          <QualityLoadError message={rules.error.message} onRetry={() => void rules.refetch()} />
        ) : (
          <RuleTable
            key={JSON.stringify(params)}
            records={rules.data?.totalList ?? []}
            loading={rules.isPending}
            ruleCount={monitorId ? monitor?.ruleCount : table?.ruleCount}
            pagination={pagination}
            tags={tags.isSuccess ? tags.data : undefined}
            onEdit={setEditing}
          />
        )}
        {table && (editing || (creating && (!monitorId || monitor))) && (
          <RuleEditorModal
            open
            mode={editing ? "edit" : "create"}
            rule={editing}
            dimensionTableId={dimensionTableId}
            onClose={() => close()}
            createInMonitor={
              !editing && monitor ? (payload) => addMonitorRule(monitor, payload) : undefined
            }
            onSaved={() => close(!editing)}
          />
        )}
        {dialog}
      </section>
    </div>
  );
}

function RuleTable({
  tags,
  records,
  ruleCount,
  loading,
  pagination,
  onEdit,
}: {
  tags?: DataQualityTag[];
  records: DataQualityRule[];
  ruleCount?: number | null;
  loading: boolean;
  pagination: ReturnType<typeof useQualityPagination>;
  onEdit: (item: DataQualityRule) => void;
}) {
  const client = useQueryClient();
  const scope = useQualityScope();
  const [log, setLog] = useState<string>();
  const [target, setTarget] = useState<DataQualityRule>();
  const [selected, setSelected] = useState<number[]>([]);
  const [tagIds, setTagIds] = useState<number[]>();
  const refresh = async () => {
    setSelected([]);
    await client.invalidateQueries({ queryKey: qualityKeys.all(scope) });
  };
  const status = useMutation({
    mutationFn: ({ ids, enabled }: { ids: number[]; enabled: boolean }) =>
      updateQualityRuleStatus(ids, enabled),
    onSuccess: async (_, args) => {
      toast.success(args.enabled ? "规则已启用" : "规则已停用");
      await refresh();
    },
    onError: (error) => toast.error(error.message),
  });
  const columns: TableColumns<DataQualityRule> = [
    {
      key: "name",
      renderSkeleton: nameSkeleton,
      title: "ID / 规则名称",
      minWidth: 195,
      render: (_, item) => (
        <div className="min-w-0">
          <div className="text-[var(--yak-components-muted-text)]">{item.id}</div>
          <div className="truncate font-medium" title={item.ruleName}>
            {item.ruleName}
          </div>
        </div>
      ),
    },
    {
      key: "severity",
      renderSkeleton: () => <Skeleton width={36} height={12} />,
      title: "重要程度",
      width: 96,
      render: (_, item) => SEVERITY_LABELS[item.severity],
    },
    {
      key: "scope",
      renderSkeleton: () => <Skeleton width={48} height={12} />,
      title: "关联范围",
      width: 110,
      render: (_, item) => (
        <div className="truncate" title={item.fieldName ?? undefined}>
          {item.fieldName || RULE_SCOPE_LABELS[item.ruleScope]}
        </div>
      ),
    },
    { key: "template", title: "规则模板", width: 160, dataIndex: "templateName", ellipsis: true },
    {
      key: "threshold",
      renderSkeleton: nameSkeleton,
      title: "监控阈值",
      minWidth: 190,
      render: (_, item) => (
        <ThresholdSummary
          templateName={item.templateName}
          summary={item.thresholdSummary}
          thresholds={item.thresholds}
        />
      ),
    },
    {
      key: "dimension",
      renderSkeleton: () => <Skeleton width={36} height={12} />,
      title: "维度",
      width: 80,
      render: (_, item) =>
        item.qualityDimensionLabel || QUALITY_DIMENSION_LABELS[item.qualityDimension],
    },
    {
      key: "enabled",
      renderSkeleton: () => <Skeleton width={32} height={16} className="rounded-full" />,
      title: "启用状态",
      width: 90,
      render: (_, item) => (
        <Switch
          size="small"
          aria-label={item.ruleName + " 启用状态"}
          checked={item.enabled}
          disabled={status.isPending}
          onCheckedChange={(enabled) => status.mutate({ ids: [item.id], enabled })}
        />
      ),
    },
    {
      key: "actions",
      renderSkeleton: () => <ActionSkeleton widths={[24, 24, 48, 48]} />,
      title: "操作",
      fixed: "right",
      width: 222,
      render: (_, item) => (
        <div className="flex items-center gap-3 whitespace-nowrap text-xs text-[var(--yak-color-primary)]">
          <button
            type="button"
            className="cursor-pointer hover:underline"
            onClick={() => onEdit(item)}
          >
            修改
          </button>
          <button
            type="button"
            className="cursor-pointer hover:underline"
            onClick={() => setTarget(item)}
          >
            删除
          </button>
          <Link
            className="hover:underline"
            to={"/data-quality/executions?view=rule&ruleId=" + item.id}
          >
            运行记录
          </Link>
          <button
            type="button"
            className="cursor-pointer hover:underline"
            onClick={() => setLog(item.ruleName)}
          >
            操作日志
          </button>
        </div>
      ),
    },
  ];
  return (
    <>
      <Table<DataQualityRule>
        columns={columns}
        dataSource={records}
        rowKey="id"
        size="small"
        scroll={{ x: true }}
        className="@container"
        emptyClassName="sticky left-0 w-[100cqw]"
        loading={loading}
        skeletonRows={listSkeletonRows(ruleCount)}
        rowHeight={loading ? 48 : undefined}
        pagination={{
          ...pagination,
          renderTotal: loading ? totalSkeleton : pagination.renderTotal,
          showSizeChanger: true,
          pageSizeOptions: sizes,
        }}
        emptyText="暂无符合条件的规则"
        rowSelection={{
          selectedRowKeys: selected,
          onChange: (_, rows) => setSelected(rows.map((item) => item.id)),
        }}
        footer={
          <div className="flex flex-wrap gap-2">
            {[true, false].map((enabled) => (
              <Button
                key={String(enabled)}
                variant="outline"
                size="sm"
                isDisabled={!selected.length || status.isPending}
                onClick={() => status.mutate({ ids: selected, enabled })}
              >
                {enabled ? "启用" : "停用"}
              </Button>
            ))}
            <Button
              size="sm"
              variant="outline"
              isDisabled={!selected.length || !tags}
              onClick={() => setTagIds(selected)}
            >
              批量编辑标签
            </Button>
          </div>
        }
      />
      {log && <OperationLog name={log} onClose={() => setLog(undefined)} />}
      {tagIds && (
        <TagAssignmentModal
          open
          title={"批量编辑标签（" + tagIds.length + " 条规则）"}
          tags={tags ?? []}
          mode="batch"
          initialTagIds={[]}
          onClose={() => setTagIds(undefined)}
          onSubmit={async (addTagIds, removeTagIds) => {
            await updateQualityRuleTags({ ids: tagIds, addTagIds, removeTagIds });
            toast.success("规则标签已更新");
            await refresh();
          }}
        />
      )}
      {target && (
        <ConfirmModal
          open
          title="删除规则"
          danger
          confirmLabel="删除"
          message={`确定删除规则“${target.ruleName}”吗？`}
          onClose={() => setTarget(undefined)}
          onConfirm={async () => {
            await deleteQualityRule(target.id);
            toast.success("规则已删除");
            await refresh();
          }}
        />
      )}
    </>
  );
}
