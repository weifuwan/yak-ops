import { useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";

import {
  getWorkflowInstanceDetail,
  getWorkflowInstanceTasks,
  listWorkflowInstances,
} from "@/service/workflow/management";
import type { PanelKey } from "../shared/types";

const HISTORY_PAGE_SIZE_OPTIONS = [10, 20, 50, 100];
const OPERATIONS_PAGE_SIZE = 20;
const ACTIVE_WORKFLOW_STATES = new Set([
  "SUBMITTED_SUCCESS",
  "RUNNING_EXECUTION",
  "READY_PAUSE",
  "READY_STOP",
  "SERIAL_WAIT",
  "FAILOVER",
]);

function isWorkflowActive(state?: string | null) {
  return Boolean(state && ACTIVE_WORKFLOW_STATES.has(state));
}

interface UseWorkflowInstancesOptions {
  workflowCode: number;
  workspaceId: string;
  activePanel: PanelKey | null;
  selectedInstanceId: number | null;
  onSelectedInstanceChange: (instanceId: number | null) => void;
}

export function useWorkflowInstances({
  workflowCode,
  workspaceId,
  activePanel,
  selectedInstanceId,
  onSelectedInstanceChange,
}: UseWorkflowInstancesOptions) {
  const [historyPagination, setHistoryPagination] = useState({
    workflowCode,
    pageNo: 1,
    pageSize: HISTORY_PAGE_SIZE_OPTIONS[0],
  });
  const [isPageVisible, setIsPageVisible] = useState(
    () => typeof document === "undefined" || document.visibilityState === "visible",
  );

  useEffect(() => {
    const updateVisibility = () => {
      setIsPageVisible(document.visibilityState === "visible");
    };
    document.addEventListener("visibilitychange", updateVisibility);
    return () => document.removeEventListener("visibilitychange", updateVisibility);
  }, []);

  // Keep history pagination independent from the operations overview's fixed recent-20 query.
  const historyPageNo =
    historyPagination.workflowCode === workflowCode ? historyPagination.pageNo : 1;
  const historyPageSize =
    historyPagination.workflowCode === workflowCode
      ? historyPagination.pageSize
      : HISTORY_PAGE_SIZE_OPTIONS[0];
  const isOperationsPanel = activePanel === "ops";
  const requestPageNo = isOperationsPanel ? 1 : historyPageNo;
  const requestPageSize = isOperationsPanel ? OPERATIONS_PAGE_SIZE : historyPageSize;

  const instancesQuery = useQuery({
    queryKey: [
      "workflow-management",
      "instances",
      workspaceId,
      workflowCode,
      isOperationsPanel ? "operations" : "history",
      requestPageNo,
      requestPageSize,
    ],
    queryFn: ({ signal }) =>
      listWorkflowInstances(workflowCode, requestPageNo, requestPageSize, signal),
    enabled: Boolean(
      workspaceId && (activePanel === "history" || activePanel === "ops"),
    ),
    refetchInterval: () =>
      isPageVisible && (activePanel === "history" || activePanel === "ops")
        ? 5000
        : false,
    refetchIntervalInBackground: false,
  });

  const selectedInstanceQuery = useQuery({
    queryKey: [
      "workflow-management",
      "instance-detail",
      workspaceId,
      selectedInstanceId,
    ],
    queryFn: ({ signal }) => getWorkflowInstanceDetail(selectedInstanceId!, signal),
    enabled: Boolean(workspaceId && selectedInstanceId !== null),
    refetchInterval: (query) =>
      isPageVisible && isWorkflowActive(query.state.data?.state) ? 3000 : false,
    refetchIntervalInBackground: false,
  });

  const instanceTasksQuery = useQuery({
    queryKey: [
      "workflow-management",
      "instance-tasks",
      workspaceId,
      selectedInstanceId,
    ],
    queryFn: ({ signal }) => getWorkflowInstanceTasks(selectedInstanceId!, signal),
    enabled: Boolean(workspaceId && selectedInstanceId !== null),
    refetchInterval: () =>
      isPageVisible && isWorkflowActive(selectedInstanceQuery.data?.state)
        ? 3000
        : false,
    refetchIntervalInBackground: false,
  });

  const instances = instancesQuery.data?.totalList ?? [];
  const selectedInstance = instances.find((item) => item.id === selectedInstanceId);
  const tasks = instanceTasksQuery.data?.taskList ?? [];
  const activeInstanceCount = instances.filter((item) =>
    ACTIVE_WORKFLOW_STATES.has(item.state),
  ).length;
  const failedInstanceCount = instances.filter((item) => item.state === "FAILURE").length;
  const successInstanceCount = instances.filter((item) => item.state === "SUCCESS").length;

  const onHistoryPageChange = (pageNo: number, pageSize: number) => {
    setHistoryPagination({
      workflowCode,
      pageNo: pageSize === historyPageSize ? pageNo : 1,
      pageSize,
    });
  };

  return {
    selectedInstanceId,
    setSelectedInstanceId: onSelectedInstanceChange,
    instancesQuery,
    selectedInstanceQuery,
    instanceTasksQuery,
    instances,
    selectedInstance,
    tasks,
    activeInstanceCount,
    failedInstanceCount,
    successInstanceCount,
    historyPageNo,
    historyPageSize,
    historyTotal: instancesQuery.data?.total ?? 0,
    onHistoryPageChange,
  };
}
