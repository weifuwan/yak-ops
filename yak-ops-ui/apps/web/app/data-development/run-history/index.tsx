import { apiTimeMillis } from "@/utils/time";
import { useMemo, useState } from "react";
import { Search } from "lucide-react";
import { ExecutionStatusIndicator } from "@/app/components/execution-status-indicator";
import {
  Input,
  PanelHeader,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";
import { useQuery } from "@tanstack/react-query";

import { useWorkspace } from "@/hooks/use-workspace";
import { listDataSyncWorkflowNames } from "@/service/data-sync";
import { listWorkflowDefinitionNames } from "@/service/workflow/definition";
import { isQualityMonitorWorkflowName } from "@/service/workflow/task-type";
import {
  listWorkflowInstances,
  type WorkflowInstanceSummary,
} from "@/service/workflow/management";
import { useDataDevelopmentWorkbench } from "../workbench-context";

const STATE_OPTIONS = [
  { value: "ALL", label: "全部状态" },
  { value: "RUNNING_EXECUTION", label: "运行中" },
  { value: "SUCCESS", label: "成功" },
  { value: "FAILURE", label: "失败" },
  { value: "STOP", label: "已停止" },
];

function stateLabel(state?: string | null) {
  return STATE_OPTIONS.find((item) => item.value === state)?.label ?? state ?? "-";
}

function workflowDisplayName(
  item: WorkflowInstanceSummary,
  workflowNamesByCode: Map<string, string>,
  dataSyncTaskNamesByWorkflowCode: Map<string, string>,
) {
  const dataSyncTaskName = dataSyncTaskNamesByWorkflowCode
    .get(String(item.workflowDefinitionCode))
    ?.trim();
  if (dataSyncTaskName) return dataSyncTaskName;

  const definitionName = workflowNamesByCode
    .get(String(item.workflowDefinitionCode))
    ?.trim();
  if (definitionName && !/^data_sync_\d+(?:-\d+)?$/i.test(definitionName)) {
    return definitionName;
  }

  const instanceName = item.name?.trim();
  const generatedDataSyncName = /^data_sync_(\d+)(?:-\d+)?$/i.exec(instanceName ?? "");
  if (generatedDataSyncName) {
    return "数据同步任务 #" + generatedDataSyncName[1];
  }

  if (instanceName) return instanceName;
  return item.workflowDefinitionCode
    ? "工作流 #" + item.workflowDefinitionCode
    : "未命名工作流";
}

export function RunHistoryPanel({ width }: { width: number }) {
  const [keyword, setKeyword] = useState("");
  const [state, setState] = useState("ALL");
  const { currentWorkspace } = useWorkspace();
  const workspaceId = currentWorkspace?.id ?? "";
  const { openWorkflowInstance, activeTab } = useDataDevelopmentWorkbench();

  const query = useQuery({
    queryKey: ["data-development", "run-history", workspaceId, state],
    queryFn: ({ signal }) =>
      listWorkflowInstances(
        undefined,
        1,
        100,
        signal,
        { stateType: state === "ALL" ? undefined : state },
      ),
    enabled: Boolean(workspaceId),
    refetchInterval: 5000,
  });

  const definitionsQuery = useQuery({
    queryKey: ["data-development", "workflow-definition-names", workspaceId],
    queryFn: ({ signal }) => listWorkflowDefinitionNames(signal),
    enabled: Boolean(workspaceId),
    staleTime: 30_000,
  });

  const searchQuery = useQuery({
    queryKey: ["data-development", "run-history-search", workspaceId, state, keyword.trim()],
    queryFn: ({ signal }) =>
      listWorkflowInstances(
        undefined,
        1,
        100,
        signal,
        {
          searchVal: keyword.trim(),
          stateType: state === "ALL" ? undefined : state,
        },
      ),
    enabled: Boolean(workspaceId && keyword.trim()),
    staleTime: 5_000,
  });

  const dataSyncTaskNamesQuery = useQuery({
    queryKey: ["data-development", "data-sync-workflow-names", workspaceId],
    queryFn: ({ signal }) => listDataSyncWorkflowNames(signal),
    enabled: Boolean(workspaceId),
    staleTime: 30_000,
  });

  const items: WorkflowInstanceSummary[] = (query.data?.totalList ?? []).filter(
    (item) => !isQualityMonitorWorkflowName(item.name),
  );
  const searchableItems = useMemo(() => {
    if (!keyword.trim()) return items;

    const itemsById = new Map<number, WorkflowInstanceSummary>();
    [...items, ...(searchQuery.data?.totalList ?? [])]
      .filter((item) => !isQualityMonitorWorkflowName(item.name))
      .forEach((item) => {
        itemsById.set(item.id, item);
      });
    return Array.from(itemsById.values()).sort(
      (left, right) =>
        apiTimeMillis(right.startTime ?? "") - apiTimeMillis(left.startTime ?? ""),
    );
  }, [items, keyword, searchQuery.data]);
  const workflowNamesByCode = useMemo(
    () =>
      new Map<string, string>(
        (definitionsQuery.data ?? []).map((definition) => [
          String(definition.code),
          definition.name,
        ] as const),
      ),
    [definitionsQuery.data],
  );
  const dataSyncTaskNamesByWorkflowCode = useMemo(
    () =>
      new Map<string, string>(
        (dataSyncTaskNamesQuery.data ?? []).map((task) => [
          task.workflowCode,
          task.name,
        ] as const),
      ),
    [dataSyncTaskNamesQuery.data],
  );
  const visibleItems = useMemo(() => {
    const search = keyword.trim().toLocaleLowerCase();
    if (!search) return searchableItems;

    return searchableItems.filter((item) => {
      const displayName = workflowDisplayName(
        item,
        workflowNamesByCode,
        dataSyncTaskNamesByWorkflowCode,
      );
      return [
        displayName,
        item.name ?? "",
        String(item.id),
        String(item.workflowDefinitionCode),
      ].some((value) => value.toLocaleLowerCase().includes(search));
    });
  }, [searchableItems, keyword, workflowNamesByCode, dataSyncTaskNamesByWorkflowCode]);

  return (
    <aside
      aria-label="运行历史"
      className="flex h-full shrink-0 flex-col bg-[var(--yak-components-panel-bg)]"
      style={{ width }}
    >
      <PanelHeader title="运行历史" />
      <div className="space-y-2 border-b border-[#ececec] px-3 py-2">
        <div className="relative">
          <Search
            size={14}
            className="pointer-events-none absolute left-2.5 top-1/2 z-10 -translate-y-1/2 text-[var(--yak-components-input-icon)]"
          />
          <Input
            size="small"
            variant="outlined"
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
            placeholder="工作流 / 实例"
            className="h-6 pl-8"
          />
        </div>
        <Select
          size="small"
          items={Object.fromEntries(STATE_OPTIONS.map((option) => [option.value, option.label]))}
          value={state}
          onValueChange={(value) => setState(String(value ?? "ALL"))}
        >
          <SelectTrigger variant="outlined" className="h-6">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {STATE_OPTIONS.map((option) => (
              <SelectItem key={option.value} value={option.value}>
                <SelectItemText>{option.label}</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>

      <div className="min-h-0 flex-1 overflow-y-auto">
        {query.isLoading || searchQuery.isLoading || definitionsQuery.isLoading || dataSyncTaskNamesQuery.isLoading ? (
          <div className="flex h-24 items-center justify-center text-[12px] text-[#9aa0a8]">
            加载中...
          </div>
        ) : visibleItems.length === 0 ? (
          <div className="px-4 py-10 text-center text-[12px] text-[#9aa0a8]">
            {keyword.trim() ? "没有匹配的运行记录" : "暂无运行记录"}
          </div>
        ) : (
          visibleItems.map((item) => {
            const displayName = workflowDisplayName(
              item,
              workflowNamesByCode,
              dataSyncTaskNamesByWorkflowCode,
            );
            const selected = activeTab?.kind === "workflow-instance" && activeTab.instanceId === item.id;
            return (
              <button
                key={item.id}
                aria-pressed={selected}
                type="button"
                onClick={() =>
                  openWorkflowInstance(item.id, displayName + " · 运行 #" + item.id)
                }
                title={displayName}
                className={["group flex w-full cursor-pointer items-start gap-2 border-b border-[#f0f1f3] px-3 py-2.5 text-left", selected ? "bg-[#e8eeff]" : "hover:bg-[var(--yak-color-hover)]"].join(" ")}
              >
                <span className="mt-0.5 shrink-0"><ExecutionStatusIndicator status={item.state} label={stateLabel(item.state)} showLabel={false} size={14} /></span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-[12px] font-medium text-[#30343a]">
                    {displayName}
                  </span>
                  <span className="mt-0.5 block truncate text-[11px] text-[#8a909a]">
                    {stateLabel(item.state)} · 实例 #{item.id} · {item.startTime || "-"}
                  </span>
                </span>
              </button>
            );
          })
        )}
      </div>
    </aside>
  );
}
