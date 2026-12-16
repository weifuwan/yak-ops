import { useCallback, useEffect, useMemo, useReducer, useRef, useState } from "react";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { handleAuthenticationFailure } from "@/service/http/request";
import { createUuid } from "@/utils/uuid";
import {
  confirmAgentSession,
  createAgentSession,
  DataAgentApiError,
  deleteAgentSession,
  getAgentSessionMessages,
  getAgentSessionQueue,
  getAgentSessionStatus,
  interruptAgentSession,
  listAgentSessions,
  renameAgentSession,
  resolveAgentFormProposal,
  resumeAgentStream,
  sendAgentMessage,
  type AgentFormProposal,
  type AgentFormProposalStatus,
  type AgentPageContext,
  type AgentSessionContext,
  type AgentSessionQueueItem,
  type AgentSessionStatus,
  type AgentSessionSummary,
  type AgentSessionUsage,
  type AgentStreamEvent,
} from "@/service/data-agent";

import {
  conversationReducer,
  initialConversationState,
} from "../app/data-agent/model/conversation-reducer";
import type {
  AgentConversation,
  AgentMessage,
  PendingConfirmation,
} from "../app/data-agent/model/types";
import { mapAgentHistoryToConversation } from "../app/data-agent/model/session-history";
import {
  agentErrorMessage,
  conversationTitle,
  formatSessionTime,
} from "../app/data-agent/utils/message-formatters";

type SendMessageResult = {
  restoreDraft: boolean;
};

type UseDataAgentConversationOptions = {
  sessionId: string | null;
  pageContext?: AgentPageContext;
  onSessionCreated?: (sessionId: string) => void;
};

const EMPTY_USAGE: AgentSessionUsage = {
  inputTokens: 0,
  outputTokens: 0,
  cacheInputTokens: 0,
  cacheCreationInputTokens: 0,
};

function normalizeUsage(value?: AgentSessionUsage | null): AgentSessionUsage {
  return {
    inputTokens: Math.max(0, Number(value?.inputTokens) || 0),
    outputTokens: Math.max(0, Number(value?.outputTokens) || 0),
    cacheInputTokens: Math.max(0, Number(value?.cacheInputTokens) || 0),
    cacheCreationInputTokens: Math.max(0, Number(value?.cacheCreationInputTokens) || 0),
  };
}

function appendActiveTurn(
  conversation: AgentConversation,
  status: AgentSessionStatus,
  preferredAssistantId?: string,
) {
  const activeText = status.activeTurnMessage?.trim() ?? "";
  if (!status.busy && !status.stale) {
    return { conversation, assistantMessageId: preferredAssistantId ?? null };
  }

  const turnId = status.turnId || conversation.id;
  const assistantId = preferredAssistantId || "turn:" + turnId;
  const messages = [...conversation.messages];
  let lastUserIndex = -1;
  messages.forEach((message, index) => {
    if (message.role === "user") lastUserIndex = index;
  });
  const lastUser = lastUserIndex >= 0 ? messages[lastUserIndex] : null;
  const activeUserAlreadyRestored =
    Boolean(activeText) &&
    lastUser?.content === activeText &&
    lastUserIndex >= messages.length - 2;

  if (!activeUserAlreadyRestored && activeText) {
    messages.push({
      id: "turn-user:" + turnId,
      role: "user",
      content: activeText,
      createdAt: status.startedAt || new Date().toISOString(),
      status: "complete",
    });
  }

  let resolvedAssistantId = assistantId;
  const lastMessage = messages[messages.length - 1];
  if (activeUserAlreadyRestored && lastMessage?.role === "assistant") {
    resolvedAssistantId = preferredAssistantId || lastMessage.id;
  } else {
    messages.push({
      id: assistantId,
      role: "assistant",
      content: status.stale
        ? "上一轮执行因 Agent 服务重启而中断，已恢复此前保存的对话记录。"
        : "",
      createdAt: status.startedAt || new Date().toISOString(),
      status: status.stale ? "interrupted" : "streaming",
      toolCalls: [],
      activities: [],
    });
  }

  return {
    conversation: { ...conversation, messages },
    assistantMessageId: resolvedAssistantId,
  };
}

function appendQueuedTurns(
  conversation: AgentConversation,
  queueItems: AgentSessionQueueItem[],
) {
  if (queueItems.length === 0) {
    return { conversation, firstAssistantMessageId: null as string | null };
  }

  const messages = [...conversation.messages];
  let firstAssistantMessageId: string | null = null;

  for (const item of queueItems) {
    const userId = "queue-user:" + item.queueId;
    const assistantId = "queue-assistant:" + item.queueId;
    firstAssistantMessageId ??= assistantId;

    if (messages.some((message) => message.id === userId || message.id === assistantId)) {
      continue;
    }

    const createdAt = item.createdAt || new Date().toISOString();
    const startedAt = Number.isFinite(Date.parse(createdAt))
      ? Date.parse(createdAt)
      : Date.now();

    messages.push({
      id: userId,
      role: "user",
      content: item.messagePreview,
      createdAt,
      status: "complete",
    });
    messages.push({
      id: assistantId,
      role: "assistant",
      content: "",
      createdAt,
      status: "streaming",
      toolCalls: [],
      activities: [
        {
          id: "progress:queue:" + item.queueId,
          kind: "progress",
          title: "已排队 · 第 " + item.position + " 个",
          phase: "queue:" + item.queueId,
          status: "running",
          startedAt,
        },
      ],
    });
  }

  return {
    conversation: { ...conversation, messages },
    firstAssistantMessageId,
  };
}

function createSessionSummary(
  session: AgentSessionSummary,
): AgentConversation {
  return {
    id: session.sessionId,
    title: session.title || "历史会话 · " + session.sessionId.slice(0, 6),
    preview: session.preview || "",
    contextTokens: Math.max(0, Number(session.contextTokens) || 0),
    updatedAt: formatSessionTime(session.updatedAt),
    messages: [],
    restored: true,
  };
}

export function useDataAgentConversation({
  sessionId,
  pageContext,
  onSessionCreated,
}: UseDataAgentConversationOptions) {
  const { currentUser } = useAuth();
  const { currentWorkspace, loading: isWorkspaceLoading } = useWorkspace();
  const requestIdentity = useMemo(
    () =>
      currentUser?.id && currentWorkspace?.id
        ? {
            userId: String(currentUser.id),
            workspaceId: String(currentWorkspace.id),
          }
        : null,
    [currentUser?.id, currentWorkspace?.id],
  );

  const [state, dispatch] = useReducer(
    conversationReducer,
    initialConversationState,
  );
  const [isSending, setIsSending] = useState(false);
  const [isReconnecting, setIsReconnecting] = useState(false);
  const [isLoadingSessions, setIsLoadingSessions] = useState(true);
  const [isRestoringSession, setIsRestoringSession] = useState(false);
  const [restoredIdentityKey, setRestoredIdentityKey] = useState<string | null>(null);
  const [connectionError, setConnectionError] = useState("");
  const [sessionNotice, setSessionNotice] = useState("");
  const [sessionUsage, setSessionUsage] = useState<AgentSessionUsage>(EMPTY_USAGE);
  const [contextTokensBySession, setContextTokensBySession] = useState<Record<string, number>>({});
  const [pendingConfirmation, setPendingConfirmation] =
    useState<PendingConfirmation | null>(null);
  const [formProposals, setFormProposals] = useState<AgentFormProposal[]>([]);
  const [sessionPageContext, setSessionPageContext] = useState<AgentPageContext | null>(pageContext ?? null);

  const requestIdentityKey = requestIdentity
    ? requestIdentity.userId + ":" + requestIdentity.workspaceId
    : null;

  const sendingRef = useRef(false);
  const activeSendCountRef = useRef(0);
  const streamControllerRef = useRef<AbortController | null>(null);
  const streamControllersRef = useRef(new Set<AbortController>());
  const streamSessionIdRef = useRef<string | null>(null);
  const turnIdRef = useRef<string | null>(null);
  const lastEventCursorRef = useRef(0);
  const pendingConfirmationRef = useRef<PendingConfirmation | null>(null);
  const stateRef = useRef(state);
  const onSessionCreatedRef = useRef(onSessionCreated);

  useEffect(() => {
    stateRef.current = state;
  }, [state]);

  useEffect(() => {
    onSessionCreatedRef.current = onSessionCreated;
  }, [onSessionCreated]);

  const activeConversation = useMemo(
    () =>
      state.conversations.find(
        (conversation) => conversation.id === (sessionId ?? state.activeConversationId),
      ) ?? null,
    [sessionId, state.activeConversationId, state.conversations],
  );
  const activeConversationId = sessionId ?? state.activeConversationId;
  const messages = activeConversation?.messages ?? [];
  const lastMessage = messages[messages.length - 1];

  const setPending = useCallback((pending: PendingConfirmation | null) => {
    pendingConfirmationRef.current = pending;
    setPendingConfirmation(pending);
  }, []);

  const restoreSessionSnapshot = useCallback(
    async (
      targetSessionId: string,
      signal: AbortSignal,
      preferredAssistantId?: string,
    ) => {
      if (!requestIdentity) throw new Error("请先登录并选择工作空间");

      const [status, history, queue] = await Promise.all([
        getAgentSessionStatus(targetSessionId, requestIdentity, signal),
        getAgentSessionMessages(targetSessionId, requestIdentity, signal),
        getAgentSessionQueue(targetSessionId, requestIdentity, signal),
      ]);
      if (signal.aborted) return { status, assistantMessageId: null };

      const existing = stateRef.current.conversations.find(
        (item) => item.id === targetSessionId,
      );
      const summary = {
        ...status,
        contextTokens: status.context?.usedTokens ?? existing?.contextTokens ?? 0,
        title: status.title || existing?.title || "历史会话 · " + targetSessionId.slice(0, 6),
        preview: status.preview || existing?.preview || "",
      };
      if (typeof status.context?.usedTokens === "number") {
        const usedTokens = status.context.usedTokens;
        setContextTokensBySession((current) => ({
          ...current,
          [targetSessionId]: usedTokens,
        }));
      }
      let conversation = mapAgentHistoryToConversation(targetSessionId, summary, history);
      const activeTurn = appendActiveTurn(
        conversation,
        status,
        preferredAssistantId,
      );
      conversation = activeTurn.conversation;
      const queuedTurns = appendQueuedTurns(conversation, queue.items);
      conversation = queuedTurns.conversation;

      dispatch({ type: "HYDRATE_CONVERSATION", conversation });
      setFormProposals((status.proposals ?? []).filter((proposal) => proposal.status === "pending"));
      setSessionPageContext(status.pageContext ?? null);
      setSessionUsage(normalizeUsage(status.usage ?? history.usage));

      if (status.stale) {
        setSessionNotice("上一轮执行因 Agent 服务重启而中断，已恢复此前保存的对话记录。");
      } else if (queue.items.length > 0) {
        setSessionNotice(
          "当前还有 " + queue.items.length + " 条消息排队，Agent 会按发送顺序继续执行。",
        );
      } else if (history.truncated) {
        setSessionNotice("历史消息较多，当前展示最近一段对话记录。");
      } else {
        setSessionNotice("");
      }

      turnIdRef.current = status.turnId || null;

      if (status.pendingConfirmation && activeTurn.assistantMessageId) {
        const event = {
          type: "confirm_required" as const,
          replyId: status.pendingConfirmation.replyId,
          toolCalls: status.pendingConfirmation.toolCalls,
        };
        setPending({
          sessionId: targetSessionId,
          assistantMessageId: activeTurn.assistantMessageId,
          event,
        });
        dispatch({
          type: "CONFIRMATION_REQUIRED",
          sessionId: targetSessionId,
          messageId: activeTurn.assistantMessageId,
          toolCalls: event.toolCalls.map((toolCall) => ({
            ...toolCall,
            status: "awaiting-confirmation" as const,
          })),
          updatedAt: new Date().toISOString(),
        });
      } else {
        setPending(null);
      }

      return {
        status,
        assistantMessageId:
          activeTurn.assistantMessageId ?? queuedTurns.firstAssistantMessageId,
      };
    },
    [requestIdentity, setPending],
  );

  const createStreamOptions = useCallback(
    (
      targetSessionId: string,
      assistantMessageId: string,
      signal: AbortSignal,
    ) => ({
      identity: requestIdentity!,
      signal,
      onReconnect: () => setIsReconnecting(true),
      onConfirmRequired: (
        event: Extract<AgentStreamEvent, { type: "confirm_required" }>,
      ) => {
        if (event.turnId) turnIdRef.current = event.turnId;
        const pending = {
          sessionId: targetSessionId,
          assistantMessageId,
          event,
        };
        setPending(pending);
        dispatch({
          type: "CONFIRMATION_REQUIRED",
          sessionId: targetSessionId,
          messageId: assistantMessageId,
          toolCalls: event.toolCalls.map((toolCall) => ({
            ...toolCall,
            status: "awaiting-confirmation" as const,
          })),
          updatedAt: new Date().toISOString(),
        });
      },
      onEvent: async (event: AgentStreamEvent) => {
        if (event.seq) lastEventCursorRef.current = Math.max(lastEventCursorRef.current, event.seq);
        if (event.turnId) turnIdRef.current = event.turnId;
        const updatedAt = event.at || new Date().toISOString();

        switch (event.type) {
          case "reply_start":
            break;
          case "replay_reset":
            await restoreSessionSnapshot(targetSessionId, signal, assistantMessageId);
            break;
          case "stream_idle":
            break;
          case "text_delta":
            dispatch({
              type: "TEXT_DELTA",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              delta: event.delta,
              replyId: event.replyId,
              blockId: event.blockId,
              updatedAt,
            });
            break;
          case "thinking_start":
            dispatch({
              type: "THINKING_STARTED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              replyId: event.replyId,
              blockId: event.blockId,
              updatedAt,
            });
            break;
          case "thinking_delta":
            // Raw model reasoning is intentionally not persisted or rendered.
            break;
          case "thinking_end":
            dispatch({
              type: "THINKING_COMPLETED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              replyId: event.replyId,
              blockId: event.blockId,
              updatedAt,
            });
            break;
          case "tool_start":
            dispatch({
              type: "TOOL_STARTED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              toolCallId: event.toolCallId,
              toolName: event.tool,
              replyId: event.replyId,
              updatedAt,
            });
            break;
          case "tool_call_delta":
            dispatch({
              type: "TOOL_INPUT_DELTA",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              toolCallId: event.toolCallId,
              delta: event.delta,
              updatedAt,
            });
            break;
          case "tool_call_end":
            dispatch({
              type: "TOOL_INPUT_COMPLETED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              toolCallId: event.toolCallId,
              updatedAt,
            });
            break;
          case "tool_result_start":
            dispatch({
              type: "TOOL_EXECUTION_STARTED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              toolCallId: event.toolCallId,
              toolName: event.tool,
              updatedAt,
            });
            break;
          case "tool_result_delta":
            dispatch({
              type: "TOOL_OUTPUT_DELTA",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              toolCallId: event.toolCallId,
              delta: event.delta,
              updatedAt,
            });
            break;
          case "tool_result":
            dispatch({
              type: "TOOL_COMPLETED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              toolCallId: event.toolCallId,
              state: event.state,
              updatedAt,
            });
            break;
          case "queue_waiting":
            dispatch({
              type: "PROGRESS_UPDATED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              phase: "queue:" + event.queueId,
              title: "已排队 · 第 " + event.position + " 个",
              status: "running",
              updatedAt,
            });
            break;
          case "queue_started":
            dispatch({
              type: "PROGRESS_UPDATED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              phase: "queue:" + event.queueId,
              title: "排队结束，开始执行",
              status: "completed",
              updatedAt,
            });
            break;
          case "queue_cancelled":
            dispatch({
              type: "PROGRESS_UPDATED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              phase: "queue:" + event.queueId,
              title: "排队已取消",
              status: "error",
              updatedAt,
            });
            dispatch({
              type: "MESSAGE_COMPLETED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              updatedAt,
              finishedReason: "interrupted",
            });
            break;
          case "progress":
            dispatch({
              type: "PROGRESS_UPDATED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              phase: event.phase,
              title: event.title,
              status: event.status,
              replyId: event.replyId,
              updatedAt,
            });
            if (event.phase === "confirm" && event.status === "error") {
              setPending(null);
            }
            break;
          case "usage":
            if (typeof event.contextTokens === "number") {
              const usedTokens = event.contextTokens;
              setContextTokensBySession((current) => ({
                ...current,
                [targetSessionId]: usedTokens,
              }));
            }
            dispatch({
              type: "USAGE_RECORDED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              usage: {
                replyId: event.replyId,
                inputTokens: event.inputTokens,
                outputTokens: event.outputTokens,
                cacheInputTokens: event.cacheInputTokens,
                cacheCreationInputTokens: event.cacheCreationInputTokens,
              },
              updatedAt,
            });
            break;
          case "exceed_max_iters":
            break;
          case "reply_end":
            dispatch({
              type: "REPLY_ENDED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              replyId: event.replyId,
              finishedReason: event.finishedReason,
              error: event.error,
              updatedAt,
            });
            break;
          case "done":
            dispatch({
              type: "MESSAGE_COMPLETED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              updatedAt,
              finishedReason: event.finishedReason,
            });
            break;
          case "error":
            dispatch({
              type: "MESSAGE_FAILED",
              sessionId: targetSessionId,
              messageId: assistantMessageId,
              error: event.message,
              updatedAt,
            });
            break;
          case "form_proposal":
            setFormProposals((current) => {
              const next = current.filter((item) => item.proposalId !== event.proposal.proposalId);
              return event.proposal.status === "pending" ? [...next, event.proposal] : next;
            });
            break;
          case "confirm_required":
            break;
        }
      },
    }),
    [requestIdentity, restoreSessionSnapshot, setPending],
  );

  useEffect(() => {
    const controller = new AbortController();

    streamControllerRef.current?.abort();
    streamControllerRef.current = null;
    streamSessionIdRef.current = null;
    sendingRef.current = false;
    activeSendCountRef.current = 0;
    turnIdRef.current = null;
    lastEventCursorRef.current = 0;
    setIsSending(false);
    setIsReconnecting(false);
    setPending(null);
    setFormProposals([]);
    setSessionPageContext(pageContext ?? null);
    setConnectionError("");
    setSessionNotice("");
    setSessionUsage(EMPTY_USAGE);
    setContextTokensBySession({});
    dispatch({ type: "RESET" });

    if (!requestIdentity) {
      setIsLoadingSessions(false);
      setRestoredIdentityKey(null);
      return () => controller.abort();
    }

    setIsLoadingSessions(true);
    listAgentSessions(requestIdentity, controller.signal)
      .then((sessions) => {
        if (controller.signal.aborted) return;
        dispatch({
          type: "RESTORE_CONVERSATIONS",
          conversations: sessions
            .filter((session) => Boolean(session.sessionId))
            .map(createSessionSummary),
        });
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof DataAgentApiError && error.status === 401) {
          handleAuthenticationFailure(
            "Data Agent 无法验证当前 Yak-OPS 登录状态，请重新登录。",
          );
          return;
        }
        setConnectionError(agentErrorMessage(error));
      })
      .finally(() => {
        if (!controller.signal.aborted && requestIdentityKey) {
          setRestoredIdentityKey(requestIdentityKey);
          setIsLoadingSessions(false);
        }
      });

    return () => controller.abort();
  }, [requestIdentity, requestIdentityKey, setPending]);

  useEffect(() => {
    if (!requestIdentity || !sessionId) {
      setIsRestoringSession(false);
      if (streamSessionIdRef.current !== sessionId) {
        streamControllerRef.current?.abort();
        streamControllerRef.current = null;
        streamSessionIdRef.current = null;
        sendingRef.current = false;
        setIsSending(false);
        setIsReconnecting(false);
      }
      dispatch({ type: "SELECT_CONVERSATION", sessionId: null });
      setPending(null);
      setSessionNotice("");
      return;
    }

    dispatch({ type: "SELECT_CONVERSATION", sessionId });

    // The first POST already owns this stream. Updating the URL after session
    // creation must not abort it or start a duplicate subscription.
    if (streamSessionIdRef.current === sessionId && sendingRef.current) {
      return;
    }

    streamControllerRef.current?.abort();
    const controller = new AbortController();
    streamControllerRef.current = controller;
    streamSessionIdRef.current = sessionId;
    lastEventCursorRef.current = 0;
    setIsRestoringSession(true);
    setConnectionError("");

    void (async () => {
      let restored = await restoreSessionSnapshot(sessionId, controller.signal);
      if (controller.signal.aborted) return;
      setIsRestoringSession(false);

      while (
        !controller.signal.aborted &&
        (restored.status.busy ||
          restored.status.state === "queued" ||
          restored.status.queued > 0)
      ) {
        const assistantMessageId =
          restored.assistantMessageId ||
          "turn:" + (restored.status.turnId || sessionId);
        sendingRef.current = true;
        activeSendCountRef.current = Math.max(1, activeSendCountRef.current);
        setIsSending(true);
        setIsReconnecting(true);

        await resumeAgentStream(
          sessionId,
          0,
          createStreamOptions(sessionId, assistantMessageId, controller.signal),
        );
        if (controller.signal.aborted) return;
        restored = await restoreSessionSnapshot(sessionId, controller.signal);
      }
    })()
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof DataAgentApiError && error.status === 401) {
          handleAuthenticationFailure(
            "Data Agent 无法验证当前 Yak-OPS 登录状态，请重新登录。",
          );
        } else {
          setConnectionError(agentErrorMessage(error));
        }
      })
      .finally(() => {
        if (streamControllerRef.current === controller) {
          streamControllerRef.current = null;
        }
        if (!controller.signal.aborted) {
          sendingRef.current = false;
          activeSendCountRef.current = 0;
          setIsSending(false);
          setIsReconnecting(false);
        }
        if (!controller.signal.aborted) {
          setIsRestoringSession(false);
        }
      });

    return () => {
      controller.abort();
      if (streamControllerRef.current === controller) {
        streamControllerRef.current = null;
      }
    };
  }, [
    sessionId,
    requestIdentity,
    restoreSessionSnapshot,
    createStreamOptions,
    setPending,
  ]);

  useEffect(
    () => () => {
      streamControllerRef.current?.abort();
      for (const controller of streamControllersRef.current) controller.abort();
      streamControllersRef.current.clear();
      streamControllerRef.current = null;
      pendingConfirmationRef.current = null;
    },
    [],
  );

  const createConversation = useCallback(() => {
    if (sendingRef.current) return;
    setIsRestoringSession(false);
    dispatch({ type: "SELECT_CONVERSATION", sessionId: null });
    setSessionPageContext(null);
    setConnectionError("");
    setSessionNotice("");
    setPending(null);
  }, [setPending]);

  const selectConversation = useCallback(
    (targetSessionId: string) => {
      if (sendingRef.current || targetSessionId === sessionId) return;
      setIsRestoringSession(true);
      dispatch({ type: "SELECT_CONVERSATION", sessionId: targetSessionId });
      setConnectionError("");
      setSessionNotice("");
    },
    [sessionId],
  );

  const sendMessage = useCallback(
    async (
      content: string,
      onAccepted?: () => void,
    ): Promise<SendMessageResult> => {
      if (!requestIdentity) {
        setConnectionError("请先登录并选择工作空间，再使用 Data Agent。");
        return { restoreDraft: true };
      }

      let resolvedSessionId = sessionId ?? streamSessionIdRef.current;
      if (sendingRef.current && !resolvedSessionId) {
        setSessionNotice("会话正在创建，请稍后再次发送。");
        return { restoreDraft: true };
      }

      try {
        onAccepted?.();
      } catch {
        // Visual effects are optional and must never block message delivery.
      }

      activeSendCountRef.current += 1;
      sendingRef.current = true;
      setIsSending(true);
      setIsReconnecting(false);
      setConnectionError("");
      setSessionNotice("");

      const controller = new AbortController();
      streamControllerRef.current = controller;
      streamControllersRef.current.add(controller);
      const now = new Date().toISOString();
      const userMessage: AgentMessage = {
        id: createUuid(),
        role: "user",
        content,
        createdAt: now,
        status: "complete",
      };
      const assistantMessage: AgentMessage = {
        id: createUuid(),
        role: "assistant",
        content: "",
        createdAt: now,
        status: "streaming",
        toolCalls: [],
        activities: [],
      };

      try {
        if (!resolvedSessionId) {
          const created = await createAgentSession(
            requestIdentity,
            pageContext,
            controller.signal,
          );
          resolvedSessionId = created.sessionId;
          setSessionPageContext(created.pageContext ?? pageContext ?? null);
          streamSessionIdRef.current = resolvedSessionId;
          setContextTokensBySession((current) => ({ ...current, [resolvedSessionId!]: 0 }));
          dispatch({ type: "SELECT_CONVERSATION", sessionId: resolvedSessionId });
          onSessionCreatedRef.current?.(resolvedSessionId);
        }

        const targetSessionId = resolvedSessionId;
        const preview = content.replace(/\s+/g, " ").trim().slice(0, 120);
        dispatch({
          type: "MESSAGE_PAIR_ADDED",
          sessionId: targetSessionId,
          title: conversationTitle(content),
          preview,
          updatedAt: now,
          userMessage,
          assistantMessage,
        });

        await sendAgentMessage(targetSessionId, content, {
          ...createStreamOptions(targetSessionId, assistantMessage.id, controller.signal),
          queue: true,
        });

        if (!controller.signal.aborted && activeSendCountRef.current === 1) {
          await restoreSessionSnapshot(
            targetSessionId,
            controller.signal,
            assistantMessage.id,
          );
        }
        return { restoreDraft: false };
      } catch (error) {
        if (!controller.signal.aborted) {
          if (error instanceof DataAgentApiError && error.status === 401) {
            handleAuthenticationFailure(
              "Data Agent 无法验证当前 Yak-OPS 登录状态，请重新登录。",
            );
          }

          const message = agentErrorMessage(error);
          if (resolvedSessionId) {
            dispatch({
              type: "MESSAGE_FAILED",
              sessionId: resolvedSessionId,
              messageId: assistantMessage.id,
              error: message,
              updatedAt: new Date().toISOString(),
            });
          }
          setConnectionError(message);
          return { restoreDraft: !resolvedSessionId };
        }
        return { restoreDraft: false };
      } finally {
        streamControllersRef.current.delete(controller);
        if (streamControllerRef.current === controller) {
          streamControllerRef.current = null;
        }
        if (!controller.signal.aborted) {
          activeSendCountRef.current = Math.max(0, activeSendCountRef.current - 1);
          const hasActiveSends = activeSendCountRef.current > 0;
          sendingRef.current = hasActiveSends;
          setIsSending(hasActiveSends);
          if (!hasActiveSends) setIsReconnecting(false);
        }
      }
    },
    [
      requestIdentity,
      sessionId,
      pageContext,
      createStreamOptions,
      restoreSessionSnapshot,
    ],
  );

  const resolveConfirmation = useCallback(
    (approved: boolean) => {
      const pending = pendingConfirmationRef.current;
      if (!pending || !requestIdentity) return;

      const controller = new AbortController();
      void confirmAgentSession(
        pending.sessionId,
        approved,
        requestIdentity,
        controller.signal,
      )
        .then(() => {
          dispatch({
            type: "CONFIRMATION_RESOLVED",
            sessionId: pending.sessionId,
            messageId: pending.assistantMessageId,
            approved,
            updatedAt: new Date().toISOString(),
          });
          setPending(null);
        })
        .catch((error: unknown) => {
          if (error instanceof DataAgentApiError && error.status === 409) {
            setPending(null);
            return;
          }
          setConnectionError(agentErrorMessage(error));
        });
    },
    [requestIdentity, setPending],
  );

  const resolveFormProposal = useCallback(
    async (
      proposalId: string,
      status: Extract<AgentFormProposalStatus, "applied" | "dismissed">,
    ) => {
      if (!requestIdentity || !activeConversationId) {
        throw new Error("当前会话尚未就绪，无法处理修改建议");
      }
      const result = await resolveAgentFormProposal(
        activeConversationId,
        proposalId,
        status,
        requestIdentity,
      );
      setFormProposals((current) =>
        current.filter((proposal) => proposal.proposalId !== proposalId),
      );
      return result;
    },
    [requestIdentity, activeConversationId],
  );

  const loadSessionContext = useCallback(
    async (targetSessionId: string, signal?: AbortSignal): Promise<AgentSessionContext | null> => {
      if (!requestIdentity) throw new Error("请先登录并选择工作空间");
      const status = await getAgentSessionStatus(targetSessionId, requestIdentity, signal);
      return status.context ?? null;
    },
    [requestIdentity],
  );

  const stopCurrentTurn = useCallback(async () => {
    if (!sessionId || !requestIdentity || !sendingRef.current) return;
    try {
      const result = await interruptAgentSession(
        sessionId,
        turnIdRef.current,
        requestIdentity,
      );
      if (result.turnId) turnIdRef.current = result.turnId;
      if (result.accepted) {
        setSessionNotice("正在停止当前任务…");
      }
    } catch (error) {
      if (error instanceof DataAgentApiError && error.status === 409) return;
      setConnectionError(agentErrorMessage(error));
    }
  }, [requestIdentity, sessionId]);

  const renameConversation = useCallback(
    async (targetSessionId: string, title: string) => {
      if (!requestIdentity) throw new Error("请先登录并选择工作空间");
      const result = await renameAgentSession(
        targetSessionId,
        title,
        requestIdentity,
      );
      dispatch({
        type: "RENAME_CONVERSATION",
        sessionId: targetSessionId,
        title: result.title,
      });
    },
    [requestIdentity],
  );

  const deleteConversation = useCallback(
    async (targetSessionId: string) => {
      if (!requestIdentity) throw new Error("请先登录并选择工作空间");
      await deleteAgentSession(targetSessionId, requestIdentity);
      dispatch({ type: "REMOVE_CONVERSATION", sessionId: targetSessionId });
      setContextTokensBySession((current) => {
        const next = { ...current };
        delete next[targetSessionId];
        return next;
      });
      if (targetSessionId === sessionId) {
        setPending(null);
        setSessionUsage(EMPTY_USAGE);
      }
    },
    [requestIdentity, sessionId, setPending],
  );

  const conversations = useMemo(
    () =>
      state.conversations.map((conversation) => ({
        ...conversation,
        contextTokens:
          contextTokensBySession[conversation.id] ?? conversation.contextTokens ?? 0,
      })),
    [state.conversations, contextTokensBySession],
  );

  return {
    conversations,
    activeConversationId,
    activeConversation,
    messages,
    lastMessage,
    isSending,
    isReconnecting,
    isRestoringSession,
    isLoading:
      isWorkspaceLoading ||
      isLoadingSessions ||
      isRestoringSession ||
      Boolean(requestIdentityKey && restoredIdentityKey !== requestIdentityKey),
    connectionError,
    sessionNotice,
    sessionUsage,
    pendingConfirmation,
    formProposals,
    sessionPageContext,
    resolveFormProposal,
    createConversation,
    selectConversation,
    sendMessage,
    resolveConfirmation,
    stopCurrentTurn,
    renameConversation,
    deleteConversation,
    loadSessionContext,
  };
}
