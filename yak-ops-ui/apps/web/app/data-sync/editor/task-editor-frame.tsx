import { useEffect, useRef, useState, type ReactNode } from "react";
import { Alert, Button, Modal, toast } from "@yak-ops/yak-ui";
import { useNavigate } from "react-router-dom";
import { openDataAgentAssistant } from "@/app/data-agent/components/FloatingDataAgentAssistant";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { resolveAgentFormProposal } from "@/service/data-agent";

import { EditorAnchorStepper, type EditorAnchorItem } from "./anchor-stepper";
import { AdvancedConfigDrawer } from "./advanced-config-drawer";
import { EditorFooter, EditorHeader } from "./editor-footer";
import { PropertiesDrawer } from "./properties-drawer";
import { YamlPreview } from "./yaml-preview";
import type { TaskEditorController } from "./use-task-editor-controller";
import {
  applyFormProposalPatch,
  mergeFormProposalDefinition,
} from "./form-proposal-patch";

export function TaskEditorFrame({
  editor,
  anchorItems,
  children,
  onSave,
  onPreview,
}: {
  editor: TaskEditorController;
  anchorItems: EditorAnchorItem[];
  children: ReactNode;
  onSave: (publish: boolean) => void;
  onPreview: () => void;
}) {
  const navigate = useNavigate();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scrollRootRef = useRef<HTMLElement | null>(null);
  const proposalHandledRef = useRef(false);
  const [activeTab, setActiveTab] = useState("basic");

  useEffect(() => {
    const root = scrollRootRef.current;
    if (!root) return;
    const update = () => {
      const activationLine = root.getBoundingClientRect().top + 36;
      let current = anchorItems[0]?.id ?? "basic";
      for (const item of anchorItems) {
        const section = document.getElementById(item.id);
        if (section && section.getBoundingClientRect().top <= activationLine) current = item.id;
      }
      setActiveTab(
        current === "datasource" ? "basic"
          : current === "source" ? "source"
            : current === "target" ? "sink"
              : current === "field-mapping" ? "transform"
                : "basic",
      );
    };
    update();
    root.addEventListener("scroll", update, { passive: true });
    return () => root.removeEventListener("scroll", update);
  }, [anchorItems]);

  useEffect(() => {
    const handleApplyProposal = (event: Event) => {
      const detail = (event as CustomEvent<{
        taskId: string;
        proposal: { page?: string; formId?: string; patch?: Array<{ path: string; value: unknown }> };
        accepted: boolean;
      }>).detail;
      if (
        !detail ||
        detail.taskId !== String(editor.task?.id ?? "") ||
        detail.proposal?.page !== "data-sync.task.editor" ||
        detail.proposal?.formId !== "data-sync-task-editor" ||
        !Array.isArray(detail.proposal.patch)
      ) return;
      try {
        editor.edit(applyFormProposalPatch(editor.definition, detail.proposal.patch));
        detail.accepted = true;
        toast.success("AI 修改建议已应用到当前表单，请检查后手动保存");
      } catch (failure) {
        toast.error(failure instanceof Error ? failure.message : "AI 修改建议应用失败");
      }
    };
    window.addEventListener("yak-ops:apply-agent-form-proposal", handleApplyProposal);
    return () => window.removeEventListener("yak-ops:apply-agent-form-proposal", handleApplyProposal);
  }, [editor.task?.id, editor.definition, editor.edit]);

  useEffect(() => {
    if (proposalHandledRef.current || !editor.task?.id || !currentUser?.id || !currentWorkspace?.id) return;
    const proposalRaw = window.sessionStorage.getItem("yak-ops:data-sync:pending-form-proposal");
    const snapshotRaw = window.sessionStorage.getItem("yak-ops:data-sync:agent-form-snapshot");
    if (!proposalRaw && !snapshotRaw) return;
    proposalHandledRef.current = true;

    try {
      let next = editor.definition;
      let snapshotTaskMatches = false;
      if (snapshotRaw) {
        const snapshot = JSON.parse(snapshotRaw) as {
          taskId?: string;
          definition?: unknown;
        };
        snapshotTaskMatches = snapshot.taskId === String(editor.task.id);
        if (snapshotTaskMatches && snapshot.definition && typeof snapshot.definition === "object") {
          next = mergeFormProposalDefinition(next, snapshot.definition);
        }
      }

      let appliedProposal: {
        sessionId?: string;
        proposalId?: string;
      } | undefined;
      if (proposalRaw) {
        const payload = JSON.parse(proposalRaw) as {
          taskId?: string;
          sessionId?: string;
          proposal?: {
            proposalId?: string;
            page?: string;
            formId?: string;
            patch?: Array<{ path: string; value: unknown }>;
          };
        };
        if (
          payload.taskId === String(editor.task.id) &&
          payload.proposal?.page === "data-sync.task.editor" &&
          payload.proposal?.formId === "data-sync-task-editor" &&
          Array.isArray(payload.proposal.patch)
        ) {
          next = applyFormProposalPatch(next, payload.proposal.patch);
          appliedProposal = {
            sessionId: payload.sessionId,
            proposalId: payload.proposal.proposalId,
          };
        } else {
          toast.error("AI 修改建议与当前任务不匹配，已取消应用");
        }
      }

      if (snapshotTaskMatches || appliedProposal) {
        editor.edit(next);
        toast.success(
          appliedProposal
            ? "AI 修改建议已应用，请检查配置后手动保存"
            : "已恢复离开编辑页前的未保存配置",
        );
      }
      window.sessionStorage.removeItem("yak-ops:data-sync:pending-form-proposal");
      window.sessionStorage.removeItem("yak-ops:data-sync:agent-form-snapshot");

      if (appliedProposal?.sessionId && appliedProposal.proposalId) {
        void resolveAgentFormProposal(
          appliedProposal.sessionId,
          appliedProposal.proposalId,
          "applied",
          {
            userId: String(currentUser.id),
            workspaceId: String(currentWorkspace.id),
          },
        ).catch(() => toast.error("配置已应用，但 Agent 建议状态同步失败"));
      }
    } catch (failure) {
      window.sessionStorage.removeItem("yak-ops:data-sync:pending-form-proposal");
      window.sessionStorage.removeItem("yak-ops:data-sync:agent-form-snapshot");
      toast.error(failure instanceof Error ? failure.message : "AI 修改建议应用失败");
    }
  }, [editor.task?.id, editor.definition, editor.edit, currentUser?.id, currentWorkspace?.id]);

  return (
    <div className="flex h-full min-h-0 flex-col overflow-hidden bg-[var(--yak-components-panel-bg)] text-[var(--yak-components-panel-text)]">
      <EditorHeader
        name={editor.authored.name}
        locked={editor.locked}
        onBack={() => navigate("/data-sync")}
        onAdvanced={editor.openAdvanced}
        onProperties={editor.openProperties}
        onAgent={
          editor.task?.id
            ? () => openDataAgentAssistant({
                prompt: "请检查当前同步任务配置，指出配置问题和风险；如果需要调整，请生成可应用的表单建议。",
                objectName: editor.authored.name,
                pageContext: {
                  page: "data-sync.task.editor",
                  objectType: "data-sync-task",
                  objectId: String(editor.task!.id),
                  objectName: editor.authored.name,
                  tab: activeTab,
                },
              })
            : undefined
        }
      />
      <div className="flex min-h-0 flex-1 gap-4 px-4">
        <main ref={scrollRootRef} className="min-h-0 min-w-0 flex-1 space-y-3 overflow-y-auto pb-6 pt-4">
          {editor.executionLocked ? (
            <Alert>
              {editor.executionLockMessage || "任务正在执行，暂不可编辑"}
            </Alert>
          ) : null}
          {editor.task?.status === "ONLINE" ? (
            <Alert>请先下线任务，再修改或重新发布配置。</Alert>
          ) : null}
          {editor.error ? (
            <Alert key={editor.error} pop>
              {editor.error}
            </Alert>
          ) : null}
          {editor.dataSourcesError ? (
            <Alert>
              {editor.dataSourcesError}
              <Button
                variant="secondary"
                size="sm"
                onClick={editor.loadDataSources}
              >
                重试
              </Button>
            </Alert>
          ) : null}
          <fieldset disabled={editor.locked} className="min-w-0 space-y-3">
            {children}
          </fieldset>
        </main>
        <aside className="hidden w-[176px] shrink-0 pt-4 lg:block">
          <EditorAnchorStepper items={anchorItems} />
        </aside>
      </div>

      <EditorFooter
        task={editor.task}
        dirty={editor.dirty}
        locked={editor.locked}
        saving={editor.saving}
        previewing={editor.previewing}
        onSave={() => onSave(false)}
        onPreview={onPreview}
        onPublish={() => onSave(true)}
      />

      {editor.previewYaml !== undefined ? (
        <Modal
          open
          centered
          width={760}
          title="Pipeline 配置预览"
          onClose={() => editor.setPreviewYaml(undefined)}
          footer={
            <div className="flex items-center justify-end gap-2">
              <Button
                variant="secondary"
                size="sm"
                onClick={() => void editor.copyPreviewYaml()}
              >
                复制
              </Button>
              <Button
                variant="secondary"
                size="sm"
                onClick={() => editor.setPreviewYaml(undefined)}
              >
                关闭
              </Button>
            </div>
          }
        >
          <YamlPreview value={editor.previewYaml} />
        </Modal>
      ) : null}

      {editor.advancedOpen !== undefined ? (
        <AdvancedConfigDrawer
          value={editor.definition}
          sourceDbType={editor.sourceType}
          sinkDbType={editor.sinkType}
          open={editor.advancedOpen}
          onApply={(next) => {
            editor.edit(next);
            editor.closeAdvanced();
          }}
          onClose={editor.closeAdvanced}
          onClosed={editor.advancedClosed}
          onDirtyChange={editor.setDrawerDirty}
        />
      ) : null}

      {editor.propertiesOpen !== undefined ? (
        <PropertiesDrawer
          id={editor.task?.id}
          value={{
            name: editor.authored.name,
            remark: editor.authored.remark,
          }}
          syncPlan={editor.syncPlan}
          open={editor.propertiesOpen}
          onApply={(properties) => {
            editor.setAuthored((current) => ({ ...current, ...properties }));
            editor.closeProperties();
          }}
          onClose={editor.closeProperties}
          onClosed={editor.propertiesClosed}
          onDirtyChange={editor.setDrawerDirty}
        />
      ) : null}
    </div>
  );
}
