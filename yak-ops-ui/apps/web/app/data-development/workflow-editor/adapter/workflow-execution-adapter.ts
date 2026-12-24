import { apiTimeMillis } from "@/utils/time";
import type { WorkflowInstanceTask } from "@/service/workflow/management";

import type {
  WorkflowEdgeExecutionState,
  WorkflowGraph,
  WorkflowNodeExecution,
} from "../types";

type JsonRecord = Record<string, unknown>;

type BranchExecution = {
  selectedTaskCodes: Set<number>;
  skippedTaskCodes: Set<number>;
};

function asRecord(value: unknown): JsonRecord {
  return value !== null && typeof value === "object" && !Array.isArray(value)
    ? value as JsonRecord
    : {};
}

function asNumberSet(value: unknown): Set<number> {
  if (!Array.isArray(value)) return new Set();
  return new Set(
    value
      .map(Number)
      .filter((item) => Number.isSafeInteger(item) && item > 0),
  );
}

function parseTaskParams(value?: string | null): JsonRecord {
  if (!value) return {};
  try {
    return asRecord(JSON.parse(value));
  } catch {
    return {};
  }
}

function getBranchExecution(task: WorkflowInstanceTask): BranchExecution | null {
  const params = parseTaskParams(task.taskParams);
  const taskType = task.taskType.toUpperCase();

  if (taskType === "CONDITIONS") {
    const result = asRecord(params.conditionResult);
    if (typeof result.conditionSuccess !== "boolean") return null;

    const success = asNumberSet(result.successNode);
    const failed = asNumberSet(result.failedNode);
    return {
      selectedTaskCodes: result.conditionSuccess ? success : failed,
      skippedTaskCodes: result.conditionSuccess ? failed : success,
    };
  }

  if (taskType === "SWITCH") {
    const selected = Number(params.nextBranch);
    if (!Number.isSafeInteger(selected) || selected <= 0) return null;

    const switchResult = asRecord(params.switchResult);
    const cases = Array.isArray(switchResult.dependTaskList)
      ? switchResult.dependTaskList
      : [];
    const allTargets = new Set<number>();
    cases.forEach((item) => {
      const target = Number(asRecord(item).nextNode);
      if (Number.isSafeInteger(target) && target > 0) allTargets.add(target);
    });
    const defaultTarget = Number(switchResult.nextNode);
    if (Number.isSafeInteger(defaultTarget) && defaultTarget > 0) {
      allTargets.add(defaultTarget);
    }
    allTargets.delete(selected);
    return {
      selectedTaskCodes: new Set([selected]),
      skippedTaskCodes: allTargets,
    };
  }

  return null;
}

function taskStatePresentation(state: string): Pick<WorkflowNodeExecution, "label" | "tone"> {
  switch (state) {
    case "SUCCESS":
      return { label: "成功", tone: "success" };
    case "FORCED_SUCCESS":
      return { label: "强制成功", tone: "success" };
    case "FAILURE":
      return { label: "失败", tone: "danger" };
    case "NEED_FAULT_TOLERANCE":
      return { label: "待容错", tone: "warning" };
    case "RUNNING_EXECUTION":
      return { label: "运行中", tone: "running" };
    case "SUBMITTED_SUCCESS":
      return { label: "已提交", tone: "running" };
    case "DISPATCH":
      return { label: "待调度", tone: "running" };
    case "DELAY_EXECUTION":
      return { label: "等待执行", tone: "running" };
    case "PAUSE":
      return { label: "已暂停", tone: "warning" };
    case "READY_PAUSE":
      return { label: "暂停中", tone: "warning" };
    case "READY_STOP":
      return { label: "停止中", tone: "warning" };
    case "WAITING_THREAD":
      return { label: "等待线程", tone: "muted" };
    case "KILL":
    case "STOP":
      return { label: "已停止", tone: "muted" };
    default:
      return { label: state || "未知", tone: "muted" };
  }
}

function latestTaskInstances(tasks: WorkflowInstanceTask[]): Map<number, WorkflowInstanceTask> {
  const sorted = [...tasks].sort((left, right) => {
    const leftTime = apiTimeMillis(left.startTime || left.submitTime || "") || 0;
    const rightTime = apiTimeMillis(right.startTime || right.submitTime || "") || 0;
    return rightTime - leftTime || right.id - left.id;
  });
  const result = new Map<number, WorkflowInstanceTask>();
  sorted.forEach((task) => {
    if (!result.has(task.taskCode)) result.set(task.taskCode, task);
  });
  return result;
}

function skippedTaskCodes(
  graph: WorkflowGraph,
  branchExecutions: Map<number, BranchExecution>,
  taskByCode: Map<number, WorkflowInstanceTask>,
): Set<number> {
  const skipped = new Set<number>();
  branchExecutions.forEach((branch) => {
    branch.skippedTaskCodes.forEach((code) => skipped.add(code));
  });

  const incomingByTarget = new Map<number, number[]>();
  graph.edges.forEach((edge) => {
    const target = Number(edge.target);
    const source = Number(edge.source);
    const incoming = incomingByTarget.get(target) ?? [];
    incoming.push(source);
    incomingByTarget.set(target, incoming);
  });

  let changed = true;
  while (changed) {
    changed = false;
    incomingByTarget.forEach((sources, target) => {
      if (taskByCode.has(target) || skipped.has(target) || sources.length === 0) return;
      if (sources.every((source) => skipped.has(source))) {
        skipped.add(target);
        changed = true;
      }
    });
  }

  return skipped;
}

function nodeExecution(
  task: WorkflowInstanceTask | undefined,
  isSkipped: boolean,
): WorkflowNodeExecution {
  if (!task) {
    return {
      state: isSkipped ? "SKIPPED" : "NOT_STARTED",
      label: isSkipped ? "已跳过" : "未执行",
      tone: "muted",
    };
  }

  return {
    taskInstanceId: task.id,
    state: task.state,
    ...taskStatePresentation(task.state),
    duration: task.duration,
    retryTimes: task.retryTimes,
    host: task.host,
    startTime: task.startTime,
    endTime: task.endTime,
  };
}

export function workflowGraphWithExecution(
  graph: WorkflowGraph,
  tasks: WorkflowInstanceTask[],
): WorkflowGraph {
  const taskByCode = latestTaskInstances(tasks);
  const branchExecutions = new Map<number, BranchExecution>();
  taskByCode.forEach((task, taskCode) => {
    const branch = getBranchExecution(task);
    if (branch) branchExecutions.set(taskCode, branch);
  });

  const skipped = skippedTaskCodes(graph, branchExecutions, taskByCode);
  const nodes = graph.nodes.map((node) => {
    const taskCode = node.data.taskCode;
    const task = taskCode === null ? undefined : taskByCode.get(taskCode);
    return {
      ...node,
      data: {
        ...node.data,
        executionMode: true,
        execution: nodeExecution(task, taskCode !== null && skipped.has(taskCode)),
      },
    };
  });

  const edges = graph.edges.map((edge) => {
    const sourceCode = Number(edge.source);
    const targetCode = Number(edge.target);
    const branch = branchExecutions.get(sourceCode);
    let executionState: WorkflowEdgeExecutionState = "pending";

    if (branch?.selectedTaskCodes.has(targetCode)) {
      executionState = "active";
    } else if (skipped.has(targetCode) || branch?.skippedTaskCodes.has(targetCode)) {
      executionState = "skipped";
    } else if (taskByCode.has(sourceCode) && taskByCode.has(targetCode)) {
      executionState = "active";
    }

    return {
      ...edge,
      data: {
        ...edge.data,
        backend: edge.data?.backend ?? false,
        executionMode: true,
        executionState,
      },
    };
  });

  return { ...graph, nodes, edges };
}
