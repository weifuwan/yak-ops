import { useEffect, useMemo, useRef, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ReactFlowProvider } from "reactflow";
import { Button, toast } from "@yak-ops/yak-ui";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { LoadingIndicator } from "@/app/components/loading-indicator";
import {
  getWorkflowDefinition,
  releaseWorkflowDefinition,
  saveWorkflowDefinitionGraph,
  type WorkflowDagRecord,
  type WorkflowTaskRecord,
  type WorkflowTaskRelationRecord,
} from "@/service/workflow/definition";

import { useDataDevelopmentWorkbench } from "../workbench-context";
import { workflowDagToGraph } from "./adapter/workflow-adapter";
import { workflowGraphWithExecution } from "./adapter/workflow-execution-adapter";
import { applyWorkflowBranchTargets } from "./adapter/workflow-branch-adapter";
import { WorkflowCanvas } from "./canvas/workflow-canvas";
import type { CanvasPanelKey } from "./canvas/canvas-side-panel";
import { layoutWorkflowGraph } from "./layout/elk-layout";
import {
  WorkflowEdgeNodeSelector,
  WorkflowNodeSelector,
} from "./node-selector/node-selector";
import {
  WorkflowStoreProvider,
  useWorkflowStore,
  useWorkflowStoreApi,
  type WorkflowEditorState,
} from "./store/workflow-store";
import type { WorkflowCanvasEdge, WorkflowCanvasNode } from "./types";
import type { PanelKey } from "./panels/workflow-side-panel/shared/types";
import {
  formatDuration,
  isExecutionActiveState,
  statusClass,
  statusLabel,
} from "./panels/workflow-side-panel/shared/utils";
import { useWorkflowSidePanelController } from "./panels/workflow-side-panel/hooks/useWorkflowSidePanelController";
import { WorkflowToolbar } from "./toolbar/workflow-toolbar";
import { WorkflowSidePanel } from "./panels/workflow-side-panel";
import { WorkflowRunDialog } from "../manual-run/workflow-run-dialog";

type WorkflowEditorProps = {
  workflowCode: number;
  selectedTaskCode?: number;
};

function getWorkflowGraphSignature(
  state: Pick<WorkflowEditorState, "nodes" | "edges">,
): string {
  return JSON.stringify({
    nodes: state.nodes.map((node) => ({
      id: node.id,
      type: node.type,
      position: node.position,
      data: {
        ...node.data,
        branchOutputsPreview: undefined,
      },
      sourcePosition: node.sourcePosition,
      targetPosition: node.targetPosition,
    })),
    edges: state.edges.map((edge) => ({
      id: edge.id,
      type: edge.type,
      source: edge.source,
      sourceHandle: edge.sourceHandle,
      target: edge.target,
      targetHandle: edge.targetHandle,
      data: {
        backend: edge.data?.backend ?? false,
        relation: edge.data?.relation,
      },
    })),
  });
}

function buildWorkflowRelations(
  dag: WorkflowDagRecord,
  nodes: WorkflowCanvasNode[],
  edges: WorkflowCanvasEdge[],
): WorkflowTaskRelationRecord[] {
  const taskByCode = new Map<number, WorkflowTaskRecord>();
  for (const node of nodes) {
    const task = node.data.task;
    if (!task || node.data.taskCode === null) {
      throw new Error("节点“" + node.data.name + "”尚未完成初始化");
    }
    taskByCode.set(node.data.taskCode, {
      ...task,
      code: node.data.taskCode,
      name: node.data.name,
      taskType: node.data.taskType,
    });
  }

  const makeRelation = (
    preTaskCode: number,
    postTaskCode: number,
    existing?: WorkflowTaskRelationRecord,
  ): WorkflowTaskRelationRecord => ({
    id: existing?.id ?? 0,
    name: existing?.name ?? "",
    workflowDefinitionVersion: dag.workflowDefinition.version,
    projectCode: dag.workflowDefinition.projectCode,
    workflowDefinitionCode: dag.workflowDefinition.code,
    preTaskCode,
    preTaskVersion: preTaskCode === 0 ? 0 : taskByCode.get(preTaskCode)?.version ?? 0,
    postTaskVersion: taskByCode.get(postTaskCode)?.version ?? 0,
    postTaskCode,
    conditionType: existing?.conditionType ?? 0,
    conditionParams: existing?.conditionParams ?? "{}",
  });

  const relations = edges.map((edge) =>
    makeRelation(Number(edge.source), Number(edge.target), edge.data?.relation),
  );
  const incoming = new Set(edges.map((edge) => edge.target));
  for (const node of nodes) {
    if (incoming.has(node.id) || node.data.taskCode === null) continue;
    relations.push(makeRelation(0, node.data.taskCode));
  }
  return relations;
}

function WorkflowEditorShell({
  workflowCode,
  selectedTaskCode,
  workflowReleaseState,
  dag,
  onVersionSwitched,
  onRefreshSpec,
  isRefreshingSpec,
}: {
  workflowCode: number;
  selectedTaskCode?: number;
  workflowReleaseState: string;
  dag: WorkflowDagRecord;
  onVersionSwitched: () => void;
  onRefreshSpec: () => Promise<void>;
  isRefreshingSpec: boolean;
}) {
  const selectorOpen = useWorkflowStore((state) => Boolean(state.selectorRequest));
  const edgeSelectorOpen = useWorkflowStore((state) => Boolean(state.edgeSelectorRequest));
  const storeApi = useWorkflowStoreApi();
  const queryClient = useQueryClient();
  const {
    registerWorkflowStore,
    syncWorkflowTaskRecords,
    updateWorkflowDefinition,
    updateWorkflowReleaseState,
    setTabDirty,
  } = useDataDevelopmentWorkbench();
  const savedGraphSignatureRef = useRef("");
  const [activeCanvasPanel, setActiveCanvasPanel] = useState<CanvasPanelKey | null>(null);
  const [activeWorkflowPanel, setActiveWorkflowPanel] = useState<PanelKey | null>(null);
  const [selectedExecutionInstanceId, setSelectedExecutionInstanceId] = useState<number | null>(null);
  const [selectedExecutionTaskId, setSelectedExecutionTaskId] = useState<number | null>(null);
  const [saving, setSaving] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [runDialogOpen, setRunDialogOpen] = useState(false);
  const workflowIsOnline = workflowReleaseState.toUpperCase() === "ONLINE";
  const handleSelectedInstanceChange = (instanceId: number | null) => {
    setSelectedExecutionInstanceId(instanceId);
    setSelectedExecutionTaskId(null);
  };
  const sidePanelController = useWorkflowSidePanelController({
    workflowCode,
    dag,
    activePanel: activeWorkflowPanel,
    onVersionSwitched,
    selectedInstanceId: selectedExecutionInstanceId,
    onSelectedInstanceChange: handleSelectedInstanceChange,
  });
  const executionDag = sidePanelController.selectedInstanceQuery.data?.dagData;
  const executionGraphQuery = useQuery({
    queryKey: [
      "workflow-management",
      "instance-graph",
      workflowCode,
      selectedExecutionInstanceId,
      sidePanelController.selectedInstanceQuery.data?.workflowDefinitionVersion,
    ],
    queryFn: async () => {
      const graph = workflowDagToGraph(executionDag!);
      return graph.preservePositions ? graph : layoutWorkflowGraph(graph);
    },
    enabled: Boolean(selectedExecutionInstanceId && executionDag),
    staleTime: Infinity,
  });
  const executionTasks = sidePanelController.tasks;
  const executionGraph = useMemo(
    () => executionGraphQuery.data
      ? workflowGraphWithExecution(executionGraphQuery.data, executionTasks)
      : null,
    [executionGraphQuery.data, executionTasks],
  );
  const isExecutionMode = selectedExecutionInstanceId !== null;
  const executionInstance =
    sidePanelController.selectedInstanceQuery.data ??
    sidePanelController.selectedInstance;
  const selectedExecutionTaskCode = executionTasks.find(
    (task) => task.id === selectedExecutionTaskId,
  )?.taskCode ?? null;
  const executionNodeStates = executionGraph?.nodes.flatMap((node) =>
    node.data.execution ? [node.data.execution] : [],
  ) ?? [];
  const executionSuccessCount = executionNodeStates.filter(
    (state) => state.state === "SUCCESS" || state.state === "FORCED_SUCCESS",
  ).length;
  const executionFailureCount = executionNodeStates.filter(
    (state) => state.state === "FAILURE",
  ).length;
  const executionRunningCount = executionNodeStates.filter(
    (state) =>
      [
        "SUBMITTED_SUCCESS",
        "RUNNING_EXECUTION",
        "DISPATCH",
        "DELAY_EXECUTION",
        "WAITING_THREAD",
      ].includes(state.state),
  ).length;
  const executionPausingCount = executionNodeStates.filter(
    (state) => state.state === "READY_PAUSE",
  ).length;
  const executionPausedCount = executionNodeStates.filter(
    (state) => state.state === "PAUSE",
  ).length;
  const executionStoppingCount = executionNodeStates.filter(
    (state) => state.state === "READY_STOP",
  ).length;
  const executionStoppedCount = executionNodeStates.filter(
    (state) => state.state === "KILL" || state.state === "STOP",
  ).length;
  const executionSkippedCount = executionNodeStates.filter(
    (state) => state.state === "SKIPPED",
  ).length;

  const handleExecutionTaskSelect = (taskInstanceId: number) => {
    setSelectedExecutionTaskId(taskInstanceId);
    setActiveWorkflowPanel("history");
  };
  const handleExecutionTaskBack = () => setSelectedExecutionTaskId(null);
  const handleSelectExecutionTaskByCode = (taskCode: number | null) => {
    if (taskCode === null) {
      setSelectedExecutionTaskId(null);
      return;
    }
    const taskInstanceId = executionGraph?.nodes.find(
      (node) => node.data.taskCode === taskCode,
    )?.data.execution?.taskInstanceId;
    if (taskInstanceId) handleExecutionTaskSelect(taskInstanceId);
    else setSelectedExecutionTaskId(null);
  };
  const handleExitExecution = () => {
    setSelectedExecutionInstanceId(null);
    setSelectedExecutionTaskId(null);
  };

  useEffect(
    () => registerWorkflowStore(workflowCode, storeApi),
    [registerWorkflowStore, storeApi, workflowCode],
  );

  useEffect(() => {
    const getCurrentSignature = () =>
      getWorkflowGraphSignature(storeApi.getState());
    savedGraphSignatureRef.current = getCurrentSignature();

    const syncDirtyState = () => {
      setTabDirty(
        "workflow:" + workflowCode,
        getCurrentSignature() !== savedGraphSignatureRef.current,
      );
    };

    const unsubscribe = storeApi.subscribe(syncDirtyState);
    syncDirtyState();

    return () => {
      unsubscribe();
      setTabDirty("workflow:" + workflowCode, false);
    };
  }, [setTabDirty, storeApi, workflowCode]);

  useEffect(() => {
    if (!activeCanvasPanel) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setActiveCanvasPanel(null);
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [activeCanvasPanel]);

  const invalidateWorkflowQueries = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ["data-development", "workflow-definition"] }),
      queryClient.invalidateQueries({ queryKey: ["data-development", "workflow-explorer"] }),
      queryClient.invalidateQueries({ queryKey: ["workflow-management", "versions"] }),
    ]);
  };

  const saveWorkflow = async (): Promise<boolean> => {
    if (workflowIsOnline) {
      toast.warning("工作流已上线，请先下线再修改");
      return false;
    }
    setSaving(true);
    try {
      const state = storeApi.getState();
      if (state.nodes.length === 0) {
        toast.warning("请至少添加一个工作流节点");
        return false;
      }

      const taskDefinitionList = state.nodes.map((node) => {
        const task = node.data.task;
        if (!task || node.data.taskCode === null) {
          throw new Error("节点“" + node.data.name + "”尚未完成初始化");
        }
        const taskPayload: Partial<WorkflowTaskRecord> = { ...task };
        if (task.id <= 0) {
          delete taskPayload.id;
        }
        return {
          ...taskPayload,
          taskParams: applyWorkflowBranchTargets(
            node.data.taskType,
            taskPayload.taskParams,
            node.id,
            state.edges,
          ),
          code: node.data.taskCode,
          name: node.data.name,
          taskType: node.data.taskType,
        } as WorkflowTaskRecord;
      });

      const workflowTaskRelationList = buildWorkflowRelations(dag, state.nodes, state.edges);
      if (workflowTaskRelationList.length === 0) {
        throw new Error("工作流依赖关系为空，请检查节点连接");
      }
      const locations = JSON.stringify(state.nodes.map((node) => ({
        taskCode: node.data.taskCode,
        x: node.position.x,
        y: node.position.y,
      })));

      const savedDag = await saveWorkflowDefinitionGraph(workflowCode, {
        taskDefinitionList,
        workflowTaskRelationList,
        locations,
      });

      const savedGraph = workflowDagToGraph(savedDag);
      savedGraphSignatureRef.current = getWorkflowGraphSignature(savedGraph);
      storeApi.getState().replaceGraph(savedGraph);
      setTabDirty("workflow:" + workflowCode, false);
      syncWorkflowTaskRecords(workflowCode, savedDag.taskDefinitionList);
      updateWorkflowDefinition(savedDag.workflowDefinition);
      await invalidateWorkflowQueries();
      toast.success("工作流保存成功");
      return true;
    } catch (error) {
      toast.error("保存工作流失败", {
        description: error instanceof Error ? error.message : "请稍后重试。",
      });
      return false;
    } finally {
      setSaving(false);
    }
  };

  const handlePublish = async () => {
    setPublishing(true);
    try {
      if (workflowIsOnline) {
        const released = await releaseWorkflowDefinition(workflowCode, "OFFLINE");
        if (!released) throw new Error("服务端未确认工作流下线");
        updateWorkflowReleaseState(workflowCode, "OFFLINE");
        await invalidateWorkflowQueries();
        toast.success("工作流已下线，可以继续编辑");
        return;
      }

      const saved = await saveWorkflow();
      if (!saved) return;
      const released = await releaseWorkflowDefinition(workflowCode, "ONLINE");
      if (!released) throw new Error("服务端未确认工作流发布");
      updateWorkflowReleaseState(workflowCode, "ONLINE");
      await invalidateWorkflowQueries();
      toast.success("工作流发布成功");
    } catch (error) {
      toast.error(workflowIsOnline ? "工作流下线失败" : "工作流发布失败", {
        description: error instanceof Error ? error.message : "请稍后重试。",
      });
    } finally {
      setPublishing(false);
    }
  };

  const toggleCanvasPanel = (panel: CanvasPanelKey) => {
    setActiveCanvasPanel((current) => current === panel ? null : panel);
  };

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      {isExecutionMode ? (
        <div className="flex min-h-14 shrink-0 items-center justify-between gap-4 border-b border-[#e5e7eb] bg-white px-4 py-2.5">
          <div className="min-w-0">
            <div className="truncate text-[14px] font-semibold leading-5 text-[#252a32]">
              {executionInstance?.name || dag.workflowDefinition.name}
            </div>
            <div className="mt-0.5 text-[11px] leading-4 text-[#8b93a1]">
              实例 #{selectedExecutionInstanceId}
              {executionInstance?.workflowDefinitionVersion
                ? " · V" + executionInstance.workflowDefinitionVersion
                : ""}
              {" · 历史执行 · "}
              {formatDuration(
                executionInstance?.duration,
                executionInstance?.startTime,
                executionInstance?.endTime,
                isExecutionActiveState(executionInstance?.state),
              )}
            </div>
          </div>
          <div className="flex shrink-0 items-center gap-3">
            <span
              className={
                "hidden rounded-md px-2 py-1 text-[11px] font-medium lg:inline-flex " +
                statusClass(executionInstance?.state)
              }
            >
              {executionInstance?.state ? statusLabel(executionInstance.state) : "加载中"}
            </span>
            <div className="hidden items-center gap-2 text-[11px] xl:flex">
              <span className="text-[#8b93a1]">共 {executionNodeStates.length} 个节点</span>
              {executionSuccessCount > 0 ? (
                <span className="text-[#25834b]">成功 {executionSuccessCount}</span>
              ) : null}
              {executionFailureCount > 0 ? (
                <span className="text-[#cf4a43]">失败 {executionFailureCount}</span>
              ) : null}
              {executionRunningCount > 0 ? (
                <span className="text-[#315efb]">进行中 {executionRunningCount}</span>
              ) : null}
              {executionPausingCount > 0 ? (
                <span className="text-[#a56b12]">暂停中 {executionPausingCount}</span>
              ) : null}
              {executionPausedCount > 0 ? (
                <span className="text-[#a56b12]">已暂停 {executionPausedCount}</span>
              ) : null}
              {executionStoppingCount > 0 ? (
                <span className="text-[#a56b12]">停止中 {executionStoppingCount}</span>
              ) : null}
              {executionStoppedCount > 0 ? (
                <span className="text-[#8b93a1]">已停止 {executionStoppedCount}</span>
              ) : null}
              {executionSkippedCount > 0 ? (
                <span className="text-[#8b93a1]">已跳过 {executionSkippedCount}</span>
              ) : null}
            </div>
            <button
              type="button"
              onClick={handleExitExecution}
              className="shrink-0 cursor-pointer rounded-md border border-[#dfe3e8] bg-white px-3 py-1.5 text-xs font-medium text-[#475467] transition-colors hover:border-[#cbd2dc] hover:bg-[#f7f9fc] hover:text-[#303846]"
            >
              返回设计
            </button>
          </div>
        </div>
      ) : (
        <WorkflowToolbar
          activePanel={activeCanvasPanel}
          onTogglePanel={toggleCanvasPanel}
          onRun={() => setRunDialogOpen(true)}
          runDisabled={!workflowIsOnline || saving || publishing}
          onSave={() => void saveWorkflow()}
          onPublish={() => void handlePublish()}
          saving={saving}
          publishing={publishing}
          workflowIsOnline={workflowIsOnline}
        />
      )}
      <div className="flex min-h-0 flex-1 overflow-hidden">
        {!isExecutionMode && selectorOpen && !workflowIsOnline ? <WorkflowNodeSelector /> : null}
        {!isExecutionMode && edgeSelectorOpen && !workflowIsOnline ? <WorkflowEdgeNodeSelector /> : null}
        <WorkflowCanvas
          workflowCode={workflowCode}
          selectedTaskCode={selectedTaskCode}
          workflowReleaseState={workflowReleaseState}
          activeCanvasPanel={isExecutionMode ? null : activeCanvasPanel}
          onCloseCanvasPanel={() => setActiveCanvasPanel(null)}
          dag={executionDag ?? dag}
          onRefreshSpec={onRefreshSpec}
          isRefreshingSpec={isRefreshingSpec}
          executionMode={isExecutionMode}
          executionGraph={executionGraph}
          executionInstanceId={selectedExecutionInstanceId}
          executionGraphLoading={
            sidePanelController.selectedInstanceQuery.isPending ||
            (Boolean(executionDag) && executionGraphQuery.isFetching)
          }
          executionGraphError={
            sidePanelController.selectedInstanceQuery.isError ||
            executionGraphQuery.isError
          }
          selectedExecutionTaskCode={selectedExecutionTaskCode}
          onSelectExecutionTask={handleSelectExecutionTaskByCode}
        />
        <WorkflowSidePanel
          activePanel={activeWorkflowPanel}
          onActivePanelChange={setActiveWorkflowPanel}
          controller={sidePanelController}
          selectedExecutionTaskId={selectedExecutionTaskId}
          onExecutionTaskSelect={handleExecutionTaskSelect}
          onExecutionTaskBack={handleExecutionTaskBack}
          isExecutionMode={isExecutionMode}
        />
        {!isExecutionMode ? (
          <WorkflowRunDialog
            workflow={dag.workflowDefinition}
            open={runDialogOpen}
            onOpenChange={setRunDialogOpen}
          />
        ) : null}
      </div>
    </div>
  );
}

export function WorkflowEditor({ workflowCode, selectedTaskCode }: WorkflowEditorProps) {
  const { currentUser } = useAuth();
  const createdBy = currentUser?.name?.trim() || currentUser?.userName?.trim() || "当前用户";
  const { currentWorkspace } = useWorkspace();
  const workspaceId = currentWorkspace?.id ?? "";
  const [graphReloadToken, setGraphReloadToken] = useState(0);
  const query = useQuery({
    queryKey: ["data-development", "workflow-definition", workspaceId, workflowCode],
    queryFn: ({ signal }) => getWorkflowDefinition(workflowCode, signal),
    enabled: Boolean(workspaceId && workflowCode),
  });

  const sourceGraph = useMemo(
    () => query.data ? workflowDagToGraph(query.data) : null,
    [query.data],
  );
  const layoutQuery = useQuery({
    queryKey: [
      "data-development",
      "workflow-definition-layout",
      workspaceId,
      workflowCode,
      query.data?.workflowDefinition.version ?? 0,
      graphReloadToken,
    ],
    queryFn: () => layoutWorkflowGraph(sourceGraph!),
    enabled: Boolean(sourceGraph),
    staleTime: Infinity,
  });

  if (query.isError || layoutQuery.isError) {
    return (
      <div className="flex min-h-0 flex-1 items-center justify-center">
        <div className="text-center">
          <div className="text-sm text-[var(--yak-color-danger)]">工作流加载失败</div>
          <Button
            size="sm"
            variant="secondary"
            className="mt-3"
            onClick={() => {
              void query.refetch();
              if (sourceGraph) void layoutQuery.refetch();
            }}
          >
            重试
          </Button>
        </div>
      </div>
    );
  }

  if (query.isPending || layoutQuery.isPending || !layoutQuery.data) {
    return (
      <div
        role="status"
        aria-label="正在加载工作流"
        className="flex min-h-0 flex-1 items-center justify-center"
      >
        <LoadingIndicator />
        <span className="sr-only">正在加载工作流</span>
      </div>
    );
  }

  return (
    <WorkflowStoreProvider
      key={workflowCode + ":" + graphReloadToken}
      initialGraph={layoutQuery.data}
      workflowCode={workflowCode}
      createdBy={createdBy}
    >
      <ReactFlowProvider>
        <WorkflowEditorShell
          workflowCode={workflowCode}
          selectedTaskCode={selectedTaskCode}
          workflowReleaseState={query.data!.workflowDefinition.releaseState ?? "OFFLINE"}
          dag={query.data!}
          onVersionSwitched={() => setGraphReloadToken((current) => current + 1)}
          onRefreshSpec={async () => {
            const result = await query.refetch();
            if (result.isError) throw result.error;
          }}
          isRefreshingSpec={query.isFetching}
        />
      </ReactFlowProvider>
    </WorkflowStoreProvider>
  );
}
