import { Button, Skeleton, Table, type TableColumns } from "@yak-ops/yak-ui";
import { useNavigate } from "react-router-dom";

import { ExecutionProgressBar } from "../execution/execution-progress-bar";
import { ExecutionStages } from "../execution/execution-stages";
import { TaskRoute } from "./task-route";
import { DataSyncTaskStatusIndicator } from "./task-lifecycle";
import { readExecutionReport } from "@/service/data-sync/report";
import type { TaskPolicy } from "./task-policy";
import {
  isWorkflowActive,
  workflowStatusText,
  type DataSyncTaskInstanceRecord,
  type DataSyncWorkflowInstance,
} from "@/service/data-sync";
import { TaskActions } from "./task-actions";
import { scopeLabels } from "../routes";
import type { DataSourceRecord } from "@/service/datasource";
import type { UserRecord } from "@/service/user";
import type {
  DataSyncTaskListRecord,
  DataSyncTaskRecord,
  DataSyncUnreadableTaskRecord,
} from "@/service/data-sync";
import type { TaskCommand } from "./use-task-actions";

const PAGE_SIZE = 20;

function isUnreadable(record: DataSyncTaskListRecord): record is DataSyncUnreadableTaskRecord {
  return "configurationError" in record;
}

function taskVersionText(
  record: Pick<DataSyncTaskRecord, "definitionVersion" | "publishedVersion">,
): string {
  const { definitionVersion, publishedVersion } = record;
  if (!publishedVersion) return `V${definitionVersion} · 未发布`;
  if (publishedVersion === definitionVersion) return `V${definitionVersion}`;
  return `最新 V${definitionVersion} · 已发布 V${publishedVersion}`;
}

function syncStrategyText(record: DataSyncTaskRecord): string {
  if (record.syncType === "OFFLINE") return "一次性全量";
  const full = record.steps.includes("FULL");
  const incremental = record.steps.includes("INCREMENTAL");
  return full && incremental ? "全量 + 增量" : full ? "全量" : "增量";
}

interface Data {
  dataSourceMap: Map<string, DataSourceRecord>;
  dataSourcesLoading: boolean;
  updateUserMap: Map<string, UserRecord>;
  updateUsersLoading: boolean;
  latestByTask: Map<string, DataSyncTaskInstanceRecord>;
  policy: (task: DataSyncTaskRecord) => TaskPolicy;
  workflowsByTask: Map<string, DataSyncWorkflowInstance | undefined>;
  submittedByTask: Record<string, number>;
  stateLoadingByTask: Map<string, boolean>;
  stateErrorByTask: Set<string>;
  actionKey?: string;
}

interface Actions {
  command: (value: TaskCommand) => void;
  alert: (task: DataSyncTaskRecord) => void;
  delete: (task: DataSyncTaskRecord) => void;
  page: (page: number) => void;
}

interface Props {
  records: DataSyncTaskListRecord[];
  pageNo: number;
  total: number;
  loading: boolean;
  failed: boolean;
  data: Data;
  actions: Actions;
  selectedTaskIds: string[];
  selectionDisabled: boolean;
  onSelectionChange: (selectedTaskIds: string[]) => void;
}

export function TaskTable({
  records,
  pageNo,
  total,
  loading,
  failed,
  data,
  actions,
  selectedTaskIds,
  selectionDisabled,
  onSelectionChange,
}: Props) {
  const navigate = useNavigate();
  const {
    dataSourceMap,
    dataSourcesLoading,
    updateUserMap,
    updateUsersLoading,
    latestByTask,
    policy,
    workflowsByTask,
    submittedByTask,
    stateLoadingByTask,
    stateErrorByTask,
    actionKey,
  } = data;

  const updateOperatorText = (record: DataSyncTaskListRecord) => {
    if (!record.updateBy) return "-";
    if (record.updateBy === "system") return "SYSTEM";
    const user = updateUserMap.get(record.updateBy);
    return user?.userName || "未知用户";
  };
  const workflowFor = (record: DataSyncTaskRecord) => workflowsByTask.get(record.id);
  const columns: TableColumns<DataSyncTaskListRecord> = [
    {
      key: "name",
      title: "任务名称",
      minWidth: 240,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-[13px] font-medium text-[var(--yak-components-panel-text)]">
            {record.name}
          </div>
          <div className="mt-0.5 text-xs text-[var(--yak-components-muted-text)]">
            {taskVersionText(record)}
          </div>
        </div>
      ),
    },
    {
      key: "route",
      title: "同步链路",
      minWidth: 320,
      render: (_value, record) => {
        if (isUnreadable(record)) {
          return <span className="text-[var(--yak-components-muted-text)]">—</span>;
        }
        if (
          dataSourcesLoading &&
          (!dataSourceMap.has(record.sourceDataSourceId) ||
            !dataSourceMap.has(record.targetDataSourceId))
        ) {
          return <Skeleton width="90%" height={16} />;
        }
        return (
          <TaskRoute
            source={dataSourceMap.get(record.sourceDataSourceId)}
            target={dataSourceMap.get(record.targetDataSourceId)}
          />
        );
      },
    },
    {
      key: "product",
      title: "同步方案",
      minWidth: 260,
      render: (_value, record) =>
        isUnreadable(record) ? (
          <span
            className="block truncate text-xs text-[var(--yak-components-danger-text)]"
            title={record.configurationError}
          >
            配置异常：{record.configurationError}
          </span>
        ) : (
          <div className="flex min-w-0 flex-col gap-1.5">
            <div className="flex items-center gap-2">
              <span className="text-xs font-medium text-[#667085]">
                {scopeLabels[record.scope]}
              </span>
              <span
                className={
                  record.syncType === "REALTIME"
                    ? "inline-flex items-center rounded bg-[#eef4ff] px-1.5 py-0.5 text-[11px] font-medium leading-4 text-[#3538cd]"
                    : "inline-flex items-center rounded bg-[#fff4e5] px-1.5 py-0.5 text-[11px] font-medium leading-4 text-[#b54708]"
                }
              >
                {record.syncType === "REALTIME" ? "实时" : "离线"}
              </span>
            </div>
            <div className="flex min-w-0 items-center gap-2">
              <span className="text-xs font-semibold text-[var(--yak-components-tab-text-hover)]">
                {syncStrategyText(record)}
              </span>
              <span className="text-[11px] text-[var(--yak-components-muted-text)]">
                {record.scope === "DATABASE" ? "整库" : record.tableMappings.length + " 张表"}
              </span>
            </div>
          </div>
        ),
    },
    {
      key: "status",
      title: "状态",
      width: 100,
      align: "center",
      render: (_value, record) => <DataSyncTaskStatusIndicator status={record.status} />,
    },
    {
      key: "execution",
      title: "执行概况",
      width: 180,
      render: (_value, record) => {
        if (isUnreadable(record)) {
          return <span className="text-[var(--yak-components-muted-text)]">—</span>;
        }
        const workflow = workflowFor(record);
        const waiting = policy(record).awaitingSubmission;
        const latest = latestByTask.get(record.id);
        const instance =
          waiting || (workflow && latest?.workflowInstanceId !== workflow.id) ? undefined : latest;
        const workflowId = waiting ? submittedByTask[record.id] : workflow?.id;
        const statusText = waiting
          ? "启动中"
          : instance?.status === "RUNNING_EXECUTION"
            ? undefined
            : workflow
              ? workflowStatusText(workflow.state)
              : "暂无执行";
        if (!instance) {
          if (!workflowId && stateLoadingByTask.get(record.id)) {
            return <Skeleton width="100%" height={22} />;
          }
          if (!workflowId && stateErrorByTask.has(record.id)) {
            return (
              <span className="text-xs text-[var(--yak-components-danger-text)]">状态获取失败</span>
            );
          }
          if (!workflowId)
            return (
              <span className="text-xs text-[var(--yak-components-muted-text)]">暂无执行</span>
            );
          return (
            <button
              type="button"
              className="block w-full cursor-pointer text-left text-xs text-[var(--yak-components-tab-text-hover)]"
              onClick={() =>
                navigate(`/data-sync/${record.id}/detail?workflowInstanceId=${workflowId}`)
              }
            >
              <div>{statusText}</div>
              <div className="mt-1 text-[var(--yak-components-muted-text)]">
                工作流 #{workflowId} ·{" "}
                {workflow && !isWorkflowActive(workflow.state) ? "未进入节点执行" : "等待执行节点"}
              </div>
            </button>
          );
        }
        const report = readExecutionReport(
          instance.executionReport,
          record.tableMappings.length,
          record.steps,
        );
        const summary = report && report.version !== 1 ? report : undefined;
        const batchReport = report?.version === 1 ? report : undefined;
        return (
          <button
            type="button"
            className="block w-full cursor-pointer text-left"
            title="查看本次执行"
            onClick={() => navigate(`/data-sync/${record.id}/detail?executionId=${instance.id}`)}
          >
            {summary || batchReport ? (
              <ExecutionStages
                compact
                status={instance.status}
                steps={record.steps}
                summary={summary}
                batchReport={batchReport}
              />
            ) : (
              <>
                <ExecutionProgressBar
                  status={instance.status}
                  percent={instance.progressPercent}
                  realtime={record.syncType === "REALTIME"}
                />
              </>
            )}
          </button>
        );
      },
    },
    {
      key: "updated",
      title: "更新信息",
      width: 180,
      render: (_value, record) => (
        <div className="min-w-0">
          <div
            className="truncate text-xs font-medium text-[var(--yak-components-tab-text-hover)]"
            title={record.updateBy}
          >
            {updateUsersLoading &&
            record.updateBy &&
            record.updateBy !== "system" &&
            !updateUserMap.has(record.updateBy) ? (
              <Skeleton width={90} height={12} />
            ) : (
              updateOperatorText(record)
            )}
          </div>
          <div className="mt-0.5 text-xs text-[var(--yak-components-muted-text)]">
            {record.updateTime || "-"}
          </div>
        </div>
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: 240,
      fixed: "right",
      align: "center",
      render: (_value, record) =>
        isUnreadable(record) ? (
          <Button
            size="sm"
            variant="ghost"
            onClick={() => navigate(`/data-sync/${record.id}/edit`)}
          >
            查看
          </Button>
        ) : (
          <TaskActions
            record={record}
            latest={latestByTask.get(record.id)}
            workflow={workflowFor(record)}
            policy={policy(record)}
            actionKey={actionKey}
            onCommand={actions.command}
            onAlert={actions.alert}
            onDelete={actions.delete}
          />
        ),
    },
  ];

  return (
    <Table<DataSyncTaskListRecord>
      className="min-h-full"
      columns={columns}
      dataSource={records}
      rowKey="id"
      loading={loading}
      bordered
      rowSelection={{
        selectedRowKeys: selectedTaskIds,
        columnWidth: 48,
        getCheckboxProps: (record) => ({
          disabled: selectionDisabled || isUnreadable(record) || !policy(record).canManage,
        }),
        onChange: (keys) => onSelectionChange(keys.map(String)),
      }}
      size="medium"
      rowHeight={64}
      scroll={{ x: 1630 }}
      emptyText={failed ? "任务列表加载失败" : "还没有同步任务"}
      pagination={
        total > 0
          ? {
              current: pageNo,
              pageSize: PAGE_SIZE,
              total,
              disabled: loading,
              onChange: actions.page,
            }
          : false
      }
    />
  );
}
