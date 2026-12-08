import { useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";

import {
  getWorkflowInstanceDetail,
  getWorkflowInstanceTasks,
  listWorkflowInstances,
} from "@/service/workflow/management";
import type { PanelKey } from "../shared/types";

const HISTORY_PAGE_SIZE_OPTIONS = [10, 20, 50, 100];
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
  const [historySearchInput, setHistorySearchInput] = useState("");
  const [historySearch, setHistorySearch] = useState("");
  const [historyStateFilter, setHistoryStateFilter] = useState("ALL");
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

  useEffect(() => {
    const timeout = window.setTimeout(() => {
      setHistorySearch(historySearchInput.trim());
    }, 250);
    return () => window.clearTimeout(timeout);
  }, [historySearchInput]);

  useEffect(() => {
    setHistoryPagination({
      workflowCode,
      pageNo: 1,
      pageSize: HISTORY_PAGE_SIZE_OPTIONS[0],
    });
    setHistorySearchInput("");
    setHistorySearch("");
    setHistoryStateFilter("ALL");
  }, [workflowCode]);

  const historyPageNo =
    historyPagination.workflowCode === workflowCode ? historyPagination.pageNo : 1;
  const historyPageSize =
    historyPagination.workflowCode === workflowCode
      ? historyPagination.pageSize
      : HISTORY_PAGE_SIZE_OPTIONS[0];

  const instancesQuery = useQuery({
    queryKey: [
      "workflow-management",
      "instances",
      workspaceId,
      workflowCode,
      historyPageNo,
      historyPageSize,
      historySearch,
      historyStateFilter,
    ],
    queryFn: ({ signal }) =>
      listWorkflowInstances(workflowCode, historyPageNo, historyPageSize, signal, {
        searchVal: historySearch || undefined,
        stateType: historyStateFilter === "ALL" ? undefined : historyStateFilter,
      }),
    enabled: Boolean(
      workspaceId && activePanel === "history" && selectedInstanceId === null,
    ),
    refetchInterval: () =>
      isPageVisible && activePanel === "history" && selectedInstanceId === null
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
    enabled: Boolean(
      workspaceId && activePanel === "history" && selectedInstanceId !== null,
    ),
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
    enabled: Boolean(
      workspaceId && activePanel === "history" && selectedInstanceId !== null,
    ),
    refetchInterval: () =>
      isPageVisible && isWorkflowActive(selectedInstanceQuery.data?.state)
        ? 3000
        : false,
    refetchIntervalInBackground: false,
  });

  const instances = instancesQuery.data?.totalList ?? [];
  const selectedInstance = instances.find((item) => item.id === selectedInstanceId);
  const tasks = instanceTasksQuery.data?.taskList ?? [];

  const updateHistorySearchInput = (value: string) => {
    setHistorySearchInput(value);
    setHistoryPagination((current) => ({
      workflowCode,
      pageNo: 1,
      pageSize:
        current.workflowCode === workflowCode
          ? current.pageSize
          : HISTORY_PAGE_SIZE_OPTIONS[0],
    }));
  };

  const updateHistoryStateFilter = (value: string) => {
    setHistoryStateFilter(value);
    setHistoryPagination((current) => ({
      workflowCode,
      pageNo: 1,
      pageSize:
        current.workflowCode === workflowCode
          ? current.pageSize
          : HISTORY_PAGE_SIZE_OPTIONS[0],
    }));
  };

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
    historyPageNo,
    historyPageSize,
    historyTotal: instancesQuery.data?.total ?? 0,
    historySearchInput,
    setHistorySearchInput: updateHistorySearchInput,
    historyStateFilter,
    setHistoryStateFilter: updateHistoryStateFilter,
    historyPageSizeOptions: HISTORY_PAGE_SIZE_OPTIONS,
    onHistoryPageChange,
  };
}
