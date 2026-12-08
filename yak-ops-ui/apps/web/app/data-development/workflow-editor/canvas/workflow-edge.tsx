import { useState } from "react";
import {
  BaseEdge,
  EdgeLabelRenderer,
  getBezierPath,
  getSmoothStepPath,
  Position,
  type EdgeProps,
} from "reactflow";
import { Plus } from "lucide-react";

import { useWorkflowStore } from "../store/workflow-store";
import type { WorkflowEdgeData } from "../types";

export function WorkflowEdge({
  id,
  sourceX,
  sourceY,
  targetX,
  targetY,
  selected,
  data,
}: EdgeProps<WorkflowEdgeData>) {
  const [focused, setFocused] = useState(false);
  const [triggerHovered, setTriggerHovered] = useState(false);
  const openEdgeSelector = useWorkflowStore(
    (state) => state.openEdgeSelector,
  );
  const edgeSelectorOpen = useWorkflowStore(
    (state) =>
      state.edgeSelectorRequest?.kind === "edge" &&
      state.edgeSelectorRequest.edgeId === id,
  );
  const edgeStyle = useWorkflowStore(
    (state) => state.edgeStyle,
  );

  const pathOptions = {
    sourceX: sourceX - 8,
    sourceY,
    sourcePosition: Position.Right,
    targetX: targetX + 8,
    targetY,
    targetPosition: Position.Left,
  };
  const [path, labelX, labelY] =
    edgeStyle === "bezier"
      ? getBezierPath({ ...pathOptions, curvature: 0.16 })
      : getSmoothStepPath({
          ...pathOptions,
          borderRadius: edgeStyle === "step" ? 0 : 8,
        });

  if (data?.executionMode) {
    const executionState = data.executionState ?? "pending";
    return (
      <BaseEdge
        id={id}
        path={path}
        interactionWidth={12}
        style={{
          stroke: executionState === "active"
            ? "#26A269"
            : executionState === "skipped"
              ? "#D0D5DD"
              : "#E2E6EC",
          strokeWidth: executionState === "active" ? 2.6 : 1.8,
          strokeDasharray: executionState === "skipped" ? "5 4" : undefined,
          opacity: executionState === "pending" ? 0.55 : 1,
        }}
      />
    );
  }

  const active = Boolean(
    selected || data?.hovered || focused || triggerHovered || edgeSelectorOpen,
  );

  return (
    <>
      <BaseEdge
        id={id}
        path={path}
        interactionWidth={24}
        style={{
          stroke: active
            ? "var(--yak-color-primary)"
            : "#D0D5DD",
          strokeWidth: 2,
          opacity: 1,
        }}
      />

      <EdgeLabelRenderer>
        <div
          className="nodrag nopan absolute transition-opacity duration-150"
          onMouseEnter={() => setTriggerHovered(true)}
          onMouseLeave={() => setTriggerHovered(false)}
          onFocusCapture={() => setFocused(true)}
          onBlurCapture={() => setFocused(false)}
          style={{
            transform:
              "translate(-50%, -50%) translate(" +
              labelX +
              "px, " +
              labelY +
              "px)",
            pointerEvents: active ? "auto" : "none",
            opacity: active ? 1 : 0,
          }}
        >
          <button
            type="button"
            title="在线路中插入节点"
            aria-label="在线路中插入节点"
            aria-expanded={edgeSelectorOpen}
            data-workflow-edge-picker-trigger
            onPointerDown={(event) => event.stopPropagation()}
            onMouseDown={(event) => event.stopPropagation()}
            onClick={(event) => {
              event.stopPropagation();
              const rect = event.currentTarget.getBoundingClientRect();
              openEdgeSelector({
                kind: "edge",
                edgeId: id,
                anchor: {
                  x: rect.right,
                  y: rect.top + rect.height / 2,
                },
              });
            }}
            className="flex size-6 cursor-pointer items-center justify-center rounded-full border border-[var(--yak-components-border)] bg-white text-[var(--yak-color-primary)] shadow-sm"
          >
            <Plus size={13} />
          </button>
        </div>
      </EdgeLabelRenderer>
    </>
  );
}
