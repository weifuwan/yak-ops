import { useState } from "react";
import { Check, ChevronDown, ChevronUp, X } from "lucide-react";
import type { AgentFormProposal } from "@/service/data-agent";

type Props = {
  proposal: AgentFormProposal;
  taskId?: string;
  onApply: (proposal: AgentFormProposal) => Promise<void>;
  onDismiss: (proposalId: string) => Promise<void>;
};

function displayValue(value: unknown) {
  if (value === null) return "null";
  if (typeof value === "string") return value;
  if (typeof value === "undefined") return "—";
  return JSON.stringify(value);
}

export function FormProposalCard({ proposal, taskId, onApply, onDismiss }: Props) {
  const [expanded, setExpanded] = useState(true);
  const [previousValues] = useState<Record<string, unknown>>(() => {
    if (!taskId || typeof window === "undefined") return {};
    try {
      const raw = window.sessionStorage.getItem("yak-ops:data-sync:agent-form-snapshot");
      if (!raw) return {};
      const snapshot = JSON.parse(raw) as { taskId?: string; values?: Record<string, unknown> };
      return snapshot.taskId === taskId && snapshot.values ? snapshot.values : {};
    } catch {
      return {};
    }
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function run(action: () => Promise<void>) {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await action();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "处理建议失败，请重试");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="mx-auto mb-4 w-full max-w-3xl overflow-hidden rounded-xl border border-[#dce7e1] bg-[#fbfdfb]">
      <div className="flex items-start justify-between gap-3 px-4 py-3">
        <div className="min-w-0">
          <div className="flex items-center gap-2 text-sm font-semibold text-[#26352e]">
            <span className="flex size-6 items-center justify-center rounded-full bg-[#e7f3eb] text-[#28734c]">
              <Check size={14} />
            </span>
            AI 表单修改建议
          </div>
          <p className="mb-0 mt-2 text-sm leading-6 text-[#53635b]">{proposal.summary}</p>
        </div>
        <button type="button" aria-label={expanded ? "收起修改明细" : "展开修改明细"}
          className="mt-1 flex size-7 shrink-0 cursor-pointer items-center justify-center rounded-md text-[#69766f] hover:bg-[#edf3ef]"
          onClick={() => setExpanded((value) => !value)}>
          {expanded ? <ChevronUp size={16} /> : <ChevronDown size={16} />}
        </button>
      </div>

      {expanded ? (
        <div className="space-y-3 border-t border-[#e8eee9] px-4 py-3">
          <div className="space-y-2">
            {proposal.patch.map((item, index) => (
              <div key={item.path + ":" + index} className="rounded-lg bg-white px-3 py-2">
                <div className="mb-2 break-all font-mono text-[11px] text-[#66756c]">{item.path}</div>
                <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                  <div className="min-w-0">
                    <div className="mb-1 text-[10px] font-medium text-[#929b97]">原值</div>
                    <div className="break-words text-xs text-[#7a8580]">{displayValue(previousValues[item.path] ?? "未记录")}</div>
                  </div>
                  <div className="min-w-0">
                    <div className="mb-1 text-[10px] font-medium text-[#28734c]">建议值</div>
                    <div className="break-words text-sm font-semibold text-[#26352e]">{displayValue(item.value)}</div>
                  </div>
                </div>
              </div>
            ))}
          </div>
          {proposal.warnings.length > 0 ? (
            <div className="rounded-lg bg-[#fff8e9] px-3 py-2 text-xs leading-5 text-[#85652c]">
              <div className="mb-1 font-semibold">注意事项</div>
              {proposal.warnings.map((warning, index) => <p key={index} className="m-0">{warning}</p>)}
            </div>
          ) : null}
          {error ? <p role="alert" className="m-0 text-xs text-[#b42318]">{error}</p> : null}
          <div className="flex flex-wrap items-center justify-end gap-2">
            <button type="button" disabled={busy}
              className="inline-flex h-8 cursor-pointer items-center gap-1 rounded-lg px-3 text-xs text-[#69766f] hover:bg-[#edf3ef] disabled:cursor-not-allowed disabled:opacity-50"
              onClick={() => void run(() => onDismiss(proposal.proposalId))}>
              <X size={13} /> 忽略
            </button>
            <button type="button" disabled={busy || proposal.patch.length === 0}
              className="inline-flex h-8 cursor-pointer items-center gap-1 rounded-lg bg-[#256b49] px-3 text-xs font-medium text-white hover:bg-[#1f5a3d] disabled:cursor-not-allowed disabled:opacity-50"
              onClick={() => void run(() => onApply(proposal))}>
              <Check size={13} /> {busy ? "处理中…" : "返回编辑页并应用"}
            </button>
          </div>
        </div>
      ) : null}
    </section>
  );
}
