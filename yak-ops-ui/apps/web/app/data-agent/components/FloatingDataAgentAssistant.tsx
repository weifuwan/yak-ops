import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Bot, Maximize2, Minimize2, Sparkles, X } from "lucide-react";
import { useLocation } from "react-router-dom";

import { useDataAgentConversation } from "@/hooks/useDataAgentConversation";
import type { AgentPageContext } from "@/service/data-agent";
import { DataAgentPromptComposer } from "./DataAgentPromptComposer";
import { MessageList } from "./workspace/conversation/MessageList";
import { FormProposalCard } from "./proposals/FormProposalCard";

type OpenRequest = {
  prompt?: string;
  pageContext?: AgentPageContext;
  objectName?: string;
};

const OPEN_EVENT = "yak-ops:open-agent";

function buildHostContext(path: string, search: string, title: string, pageContext?: AgentPageContext, objectName?: string) {
  return [
    "【当前页面上下文，由 Yak Ops 页面自动提供】",
    "页面标题：" + title,
    "当前 URL：" + path + search,
    pageContext ? "页面类型：" + pageContext.page : "",
    objectName ? "当前对象：" + objectName : pageContext?.objectName ? "当前对象：" + pageContext.objectName : "",
    pageContext?.objectId ? "对象 ID：" + pageContext.objectId : "",
    pageContext?.tab ? "当前 Tab：" + pageContext.tab : "",
    "请优先基于以上页面上下文回答；如需进一步数据，请使用当前 Agent 可用的只读工具查询。不要假设未提供的数据。",
  ].filter(Boolean).join("\n");
}

export function openDataAgentAssistant(request: OpenRequest = {}) {
  window.dispatchEvent(new CustomEvent<OpenRequest>(OPEN_EVENT, { detail: request }));
}

export function FloatingDataAgentAssistant() {
  const location = useLocation();
  const [open, setOpen] = useState(false);
  const [expanded, setExpanded] = useState(false);
  const [sessionId, setSessionId] = useState<string | null>(null);
  const [request, setRequest] = useState<OpenRequest>({});
  const [composerKey, setComposerKey] = useState(0);
  const [queuedPrompt, setQueuedPrompt] = useState("");
  const scrollRef = useRef<HTMLDivElement>(null);
  const lastContextKeyRef = useRef("");

  const pageContext = useMemo(() => {
    // The list page is included in newer Agent deployments. Older deployed
    // agents may not yet have that registry entry, so pass its context in the
    // host message instead of failing session creation with "unknown page".
    return request.pageContext?.page === "data-sync.task.list"
      ? undefined
      : request.pageContext;
  }, [request.pageContext]);

  const hostContext = useMemo(
    () => buildHostContext(
      location.pathname,
      location.search,
      document.title,
      request.pageContext,
      request.objectName,
    ),
    [location.pathname, location.search, request.pageContext, request.objectName],
  );

  const handleSessionCreated = useCallback((id: string) => setSessionId(id), []);
  const agent = useDataAgentConversation({
    sessionId,
    pageContext,
    onSessionCreated: handleSessionCreated,
  });

  useEffect(() => {
    const handleOpen = (event: Event) => {
      const detail = (event as CustomEvent<OpenRequest>).detail ?? {};
      const nextKey = [
        location.pathname,
        location.search,
        detail.pageContext?.page ?? "",
        detail.pageContext?.objectId ?? "",
        detail.pageContext?.tab ?? "",
      ].join("|");
      if (lastContextKeyRef.current && lastContextKeyRef.current !== nextKey) {
        agent.createConversation();
        setSessionId(null);
      }
      lastContextKeyRef.current = nextKey;
      setRequest(detail);
      setOpen(true);
      setQueuedPrompt(detail.prompt?.trim() ?? "");
    };
    window.addEventListener(OPEN_EVENT, handleOpen);
    return () => window.removeEventListener(OPEN_EVENT, handleOpen);
  }, [agent.createConversation, location.pathname, location.search]);

  useEffect(() => {
    if (!open || !queuedPrompt || agent.isLoading || agent.isSending) return;
    const prompt = queuedPrompt;
    setQueuedPrompt("");
    void agent.sendMessage(hostContext + "\n\n【用户请求】\n" + prompt);
  }, [open, queuedPrompt, agent.isLoading, agent.isSending, agent.sendMessage, hostContext]);

  useEffect(() => {
    if (!open) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setOpen(false);
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [open]);

  useEffect(() => {
    const element = scrollRef.current;
    if (element) element.scrollTop = element.scrollHeight;
  }, [agent.messages, open]);

  const submit = useCallback((content: string) => {
    const contextualized = agent.messages.length === 0
      ? hostContext + "\n\n【用户请求】\n" + content
      : content;
    void agent.sendMessage(contextualized);
    return true;
  }, [agent.messages.length, agent.sendMessage, hostContext]);

  const title = request.pageContext?.objectName || request.objectName || "当前页面助手";

  return (
    <>
      <button
        type="button"
        aria-label="打开 Data Agent 助手"
        title="Data Agent"
        onClick={() => open ? setOpen(false) : openDataAgentAssistant()}
        className="fixed bottom-24 right-6 z-[80] flex size-14 cursor-pointer items-center justify-center rounded-full border border-white/70 bg-[#243c79] text-white shadow-[0_8px_28px_rgba(27,47,91,0.24)] transition-all duration-200 hover:-translate-y-0.5 hover:bg-[#1c3268] hover:shadow-[0_12px_32px_rgba(27,47,91,0.3)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#5275c7] focus-visible:ring-offset-2"
      >
        <Sparkles size={22} />
      </button>

      <section
        aria-label="Data Agent 浮动聊天窗口"
        aria-hidden={!open}
        className={
          "fixed bottom-[160px] right-6 z-[90] flex flex-col overflow-hidden rounded-2xl border border-[#e4e9e7] bg-white shadow-[0_18px_60px_rgba(18,31,28,0.2)] transition-[opacity,transform] duration-200 ease-out " +
          (expanded
            ? "inset-4 sm:inset-8 "
            : "h-[min(720px,calc(100dvh-132px))] w-[min(440px,calc(100vw-32px))] ") +
          (open ? "translate-y-0 scale-100 opacity-100" : "pointer-events-none translate-y-3 scale-[0.98] opacity-0")
        }
      >
        <header className="flex h-14 shrink-0 items-center justify-between border-b border-[#edf0ef] bg-white px-4">
          <div className="flex min-w-0 items-center gap-2.5">
            <span className="flex size-8 shrink-0 items-center justify-center rounded-xl bg-[#edf2ff] text-[#3558a7]">
              <Bot size={17} />
            </span>
            <div className="min-w-0">
              <div className="text-sm font-semibold text-[#202a27]">Data Agent</div>
              <div className="max-w-[250px] truncate text-[11px] text-[#87918d]">{title}</div>
            </div>
          </div>
          <div className="flex items-center gap-1">
            <button type="button" aria-label={expanded ? "缩小聊天窗口" : "放大聊天窗口"} title={expanded ? "缩小" : "放大"}
              onClick={() => setExpanded((value) => !value)}
              className="flex size-8 cursor-pointer items-center justify-center rounded-lg text-[#7c8782] hover:bg-[#f3f5f4]">
              {expanded ? <Minimize2 size={16} /> : <Maximize2 size={16} />}
            </button>
            <button type="button" aria-label="收起聊天窗口" title="收起"
              onClick={() => setOpen(false)}
              className="flex size-8 cursor-pointer items-center justify-center rounded-lg text-[#7c8782] hover:bg-[#f3f5f4]">
              <X size={17} />
            </button>
          </div>
        </header>

        <div className="flex min-h-0 flex-1 flex-col bg-white">
          <div className="flex shrink-0 items-center gap-2 border-b border-[#f0f2f1] bg-[#fafbfb] px-4 py-2 text-[11px] text-[#74807a]">
            <span className="size-1.5 rounded-full bg-[#43a477]" />
            已绑定当前页面
            <span className="ml-auto max-w-[65%] truncate font-mono">{location.pathname}{location.search}</span>
          </div>

          {agent.connectionError ? (
            <div role="alert" className="mx-3 mt-3 rounded-lg border border-[#f0d6d6] bg-[#fff7f7] px-3 py-2 text-xs leading-5 text-[#a14d4d]">
              {agent.connectionError}
            </div>
          ) : null}
          {agent.sessionNotice ? (
            <div className="mx-3 mt-2 rounded-lg border border-[#f0e3c7] bg-[#fffaf0] px-3 py-2 text-xs leading-5 text-[#8a6a32]">
              {agent.sessionNotice}
            </div>
          ) : null}

          <div className="relative flex min-h-0 flex-1 flex-col overflow-hidden px-3 py-3">
            {agent.messages.length === 0 && !agent.isLoading ? (
              <div className="pointer-events-none absolute inset-0 z-[1] flex flex-col items-center justify-center px-4 text-center">
                <span className="mb-3 flex size-11 items-center justify-center rounded-2xl bg-[#f0f4ff] text-[#4866ad]">
                  <Sparkles size={20} />
                </span>
                <div className="text-sm font-semibold text-[#29342f]">我正在关注当前页面</div>
                <p className="mb-0 mt-1 max-w-[300px] text-xs leading-5 text-[#8a9590]">
                  可以直接询问任务状态、配置、运行日志或异常原因。我会结合当前页面信息回答。
                </p>
              </div>
            ) : null}
            {agent.isLoading && agent.messages.length === 0 ? (
              <div className="pointer-events-none absolute inset-0 z-[1] flex items-center justify-center text-xs text-[#8a9590]">正在连接 Data Agent…</div>
            ) : null}
            <MessageList
              messages={agent.messages}
              pendingConfirmation={agent.pendingConfirmation}
              onResolveConfirmation={agent.resolveConfirmation}
              scrollRef={scrollRef}
            />
          </div>

          {agent.formProposals.map((proposal) => (
            <div key={proposal.proposalId} className="max-h-56 shrink-0 overflow-y-auto border-t border-[#edf0ef] px-3 pt-2">
              <FormProposalCard
                proposal={proposal}
                taskId={request.pageContext?.objectId}
                onDismiss={async (proposalId) => { await agent.resolveFormProposal(proposalId, "dismissed"); }}
                onApply={async (selected) => {
                  if (selected.page !== "data-sync.task.editor" || !request.pageContext?.objectId) {
                    throw new Error("当前页面不支持直接应用此修改建议");
                  }
                  window.sessionStorage.setItem("yak-ops:data-sync:pending-form-proposal", JSON.stringify({
                    taskId: request.pageContext.objectId,
                    sessionId: agent.activeConversationId,
                    proposal: selected,
                  }));
                  const detail = {
                    taskId: request.pageContext.objectId,
                    proposal: selected,
                    accepted: false,
                  };
                  window.dispatchEvent(new CustomEvent("yak-ops:apply-agent-form-proposal", { detail }));
                  if (!detail.accepted) {
                    throw new Error("当前编辑页面未能接收这条修改建议，请确认仍停留在对应任务编辑页");
                  }
                  await agent.resolveFormProposal(selected.proposalId, "applied");
                }}
              />
            </div>
          ))}

          <div className="shrink-0 border-t border-[#edf0ef] bg-white p-3">
            <DataAgentPromptComposer
              key={composerKey}
              onSubmit={submit}
              isSubmitting={agent.isSending}
              onStop={() => void agent.stopCurrentTurn()}
              placeholder="基于当前页面继续提问…"
            />
            <p className="mb-0 mt-2 text-center text-[10px] text-[#a0a9a5]">AI 生成内容仅供参考，执行和保存仍由你确认</p>
          </div>
        </div>
      </section>
    </>
  );
}
