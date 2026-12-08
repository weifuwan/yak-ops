import test from "node:test";
import assert from "node:assert/strict";

import {
  workflowGraphWithExecution,
} from "../apps/web/app/data-development/workflow-editor/adapter/workflow-execution-adapter.ts";

function makeNode(taskCode, taskType = "SHELL") {
  return {
    id: String(taskCode),
    type: "workflowTask",
    position: { x: taskCode * 10, y: 0 },
    data: {
      taskCode,
      name: "task-" + taskCode,
      taskType,
      draft: false,
    },
  };
}

function makeEdge(source, target, sourceHandle = "source") {
  return {
    id: source + "-" + target,
    type: "workflowEdge",
    source: String(source),
    sourceHandle,
    target: String(target),
    targetHandle: "target",
    data: { backend: true },
  };
}

test("condition execution highlights the selected branch and derives skipped descendants", () => {
  const graph = {
    nodes: [
      makeNode(1, "CONDITIONS"),
      makeNode(2),
      makeNode(3),
      makeNode(4),
      makeNode(5),
    ],
    edges: [
      makeEdge(1, 2, "success"),
      makeEdge(1, 3, "failed"),
      makeEdge(2, 4),
      makeEdge(3, 5),
    ],
  };
  const tasks = [
    {
      id: 101,
      taskCode: 1,
      name: "condition",
      taskType: "CONDITIONS",
      state: "SUCCESS",
      taskParams: JSON.stringify({
        conditionResult: {
          conditionSuccess: true,
          successNode: [2],
          failedNode: [3],
        },
      }),
    },
    {
      id: 102,
      taskCode: 2,
      name: "selected",
      taskType: "SHELL",
      state: "SUCCESS",
    },
  ];

  const result = workflowGraphWithExecution(graph, tasks);
  const byCode = new Map(result.nodes.map((node) => [node.data.taskCode, node]));
  const edgeById = new Map(result.edges.map((edge) => [edge.id, edge]));

  assert.equal(byCode.get(1).data.execution.state, "SUCCESS");
  assert.equal(byCode.get(2).data.execution.state, "SUCCESS");
  assert.equal(byCode.get(3).data.execution.state, "SKIPPED");
  assert.equal(byCode.get(5).data.execution.state, "SKIPPED");
  assert.equal(byCode.get(4).data.execution.state, "NOT_STARTED");
  assert.equal(edgeById.get("1-2").data.executionState, "active");
  assert.equal(edgeById.get("1-3").data.executionState, "skipped");
});

test("switch execution highlights nextBranch and marks other cases as skipped", () => {
  const graph = {
    nodes: [
      makeNode(10, "SWITCH"),
      makeNode(11),
      makeNode(12),
      makeNode(13),
    ],
    edges: [
      makeEdge(10, 11, "case-0"),
      makeEdge(10, 12, "case-1"),
      makeEdge(10, 13, "default"),
    ],
  };
  const tasks = [
    {
      id: 201,
      taskCode: 10,
      name: "switch",
      taskType: "SWITCH",
      state: "SUCCESS",
      taskParams: JSON.stringify({
        nextBranch: 12,
        switchResult: {
          dependTaskList: [{ nextNode: 11 }, { nextNode: 12 }],
          nextNode: 13,
        },
      }),
    },
  ];

  const result = workflowGraphWithExecution(graph, tasks);
  const byCode = new Map(result.nodes.map((node) => [node.data.taskCode, node]));
  const edgeById = new Map(result.edges.map((edge) => [edge.id, edge]));

  assert.equal(byCode.get(11).data.execution.state, "SKIPPED");
  assert.equal(byCode.get(12).data.execution.state, "NOT_STARTED");
  assert.equal(byCode.get(13).data.execution.state, "SKIPPED");
  assert.equal(edgeById.get("10-11").data.executionState, "skipped");
  assert.equal(edgeById.get("10-12").data.executionState, "active");
  assert.equal(edgeById.get("10-13").data.executionState, "skipped");
});

test("a node is skipped only when all of its predecessors are skipped", () => {
  const graph = {
    nodes: [
      makeNode(1, "CONDITIONS"),
      makeNode(2),
      makeNode(3),
      makeNode(4),
    ],
    edges: [
      makeEdge(1, 2, "success"),
      makeEdge(1, 3, "failed"),
      makeEdge(2, 4),
      makeEdge(3, 4),
    ],
  };
  const tasks = [
    {
      id: 301,
      taskCode: 1,
      name: "condition",
      taskType: "CONDITIONS",
      state: "SUCCESS",
      taskParams: JSON.stringify({
        conditionResult: {
          conditionSuccess: true,
          successNode: [2],
          failedNode: [3],
        },
      }),
    },
    {
      id: 302,
      taskCode: 2,
      name: "selected",
      taskType: "SHELL",
      state: "SUCCESS",
    },
  ];

  const result = workflowGraphWithExecution(graph, tasks);
  const joinNode = result.nodes.find((node) => node.data.taskCode === 4);
  assert.equal(joinNode.data.execution.state, "NOT_STARTED");
});

test("execution node states keep pause, stop and waiting labels distinct", () => {
  const states = [
    ["SUCCESS", "成功", "success"],
    ["FORCED_SUCCESS", "强制成功", "success"],
    ["READY_PAUSE", "暂停中", "warning"],
    ["PAUSE", "已暂停", "warning"],
    ["READY_STOP", "停止中", "warning"],
    ["STOP", "已停止", "muted"],
    ["KILL", "已停止", "muted"],
    ["WAITING_THREAD", "等待线程", "muted"],
  ];
  const graph = {
    nodes: states.map((_, index) => makeNode(index + 1)),
    edges: [],
  };
  const tasks = states.map(([state], index) => ({
    id: 400 + index,
    taskCode: index + 1,
    name: "task-" + (index + 1),
    taskType: "SHELL",
    state,
  }));

  const result = workflowGraphWithExecution(graph, tasks);
  const byCode = new Map(result.nodes.map((node) => [node.data.taskCode, node]));

  states.forEach(([state, label, tone], index) => {
    const execution = byCode.get(index + 1).data.execution;
    assert.equal(execution.state, state);
    assert.equal(execution.label, label);
    assert.equal(execution.tone, tone);
  });
});
