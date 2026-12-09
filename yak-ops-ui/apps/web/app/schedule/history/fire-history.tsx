import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Button, Table, type TableColumns } from "@yak-ops/yak-ui";
import {
  listWorkflowInstances,
  type WorkflowInstanceSummary,
} from "@/service/workflow/management";
import { formatScheduleTime } from "../schedule-presentation";

const PAGE_SIZE = 20;

const STATE_LABELS: Record<string, string> = {
  SUBMITTED_SUCCESS: "等待执行",
  RUNNING_EXECUTION: "运行中",
  SUCCESS: "成功",
  FAILURE: "失败",
  KILL: "已停止",
  PAUSE: "已暂停",
  NEED_FAULT_TOLERANCE: "待容错",
  DELAY_EXECUTION: "延迟执行",
  DISPATCH: "派发中",
  SERIAL_WAIT: "排队等待",
};

export function ScheduleFireHistory({
  workflowCode,
  workspaceId,
  timeZone,
  onViewInstance,
}: {
  workflowCode: number;
  workspaceId: string;
  timeZone: string;
  onViewInstance: (id: number) => void;
}) {
  const [pageNo, setPageNo] = useState(1);
  const query = useQuery({
    queryKey: ["workflow-schedule-history", workspaceId, workflowCode, pageNo],
    queryFn: ({ signal }) =>
      listWorkflowInstances(workflowCode, pageNo, PAGE_SIZE, signal, {
        commandType: "SCHEDULER",
      }),
    enabled: Boolean(workspaceId && workflowCode),
    retry: false,
    refetchInterval: 5000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: false,
  });

  const columns: TableColumns<WorkflowInstanceSummary> = [
    {
      key: "scheduleTime",
      title: "计划触发时间",
      minWidth: 180,
      render: (_value, row) => formatScheduleTime(row.scheduleTime, timeZone),
    },
    {
      key: "startTime",
      title: "实际开始时间",
      minWidth: 180,
      render: (_value, row) => formatScheduleTime(row.startTime, timeZone),
    },
    {
      key: "state",
      title: "执行状态",
      width: 110,
      render: (_value, row) => STATE_LABELS[row.state] || row.state || "未知",
    },
    {
      key: "duration",
      title: "耗时",
      width: 100,
      render: (_value, row) => row.duration || "—",
    },
    {
      key: "executorName",
      title: "执行人",
      width: 120,
      render: (_value, row) => row.executorName || "—",
    },
    {
      key: "id",
      title: "执行实例",
      width: 110,
      render: (_value, row) => (
        <Button size="sm" variant="ghost" onClick={() => onViewInstance(row.id)}>
          查看实例
        </Button>
      ),
    },
  ];

  const page = query.data;
  return (
    <div className="space-y-3">
      {query.isError ? (
        <div role="alert" className="text-xs text-[var(--yak-color-danger)]">
          调度执行记录加载失败，请稍后重试。
        </div>
      ) : null}
      <Table<WorkflowInstanceSummary>
        columns={columns}
        dataSource={page?.totalList ?? []}
        rowKey="id"
        size="small"
        loading={query.isPending || query.isFetching}
        scroll={{ x: 780 }}
        emptyText={query.isError ? "无法加载执行记录" : "暂无调度执行记录"}
        pagination={
          page && page.total > 0
            ? {
                current: pageNo,
                pageSize: PAGE_SIZE,
                total: page.total,
                onChange: setPageNo,
              }
            : false
        }
      />
    </div>
  );
}
