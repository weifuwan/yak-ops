"""Session lifecycle errors; the API layer maps them to HTTP responses."""

from __future__ import annotations


class AgentSessionError(Exception):
    """Base error for session access and lifecycle conflicts."""

    default_message = "会话请求无法处理"

    def __init__(self, message: str | None = None) -> None:
        super().__init__(message or self.default_message)


class SessionForbidden(AgentSessionError):
    default_message = "当前用户没有该会话或工作空间的访问权限"


class SessionNotFound(AgentSessionError):
    default_message = "会话不存在或已过期"


class SessionBusy(AgentSessionError):
    default_message = "当前会话正在处理上一条消息，请稍后再试"


class SessionQueueFull(AgentSessionError):
    default_message = "当前会话排队已满，请等待队列清空后再试"


class QueueItemNotFound(AgentSessionError):
    default_message = "排队消息不存在或已结束"


class QueueItemStarted(AgentSessionError):
    default_message = "排队消息已开始执行，无法取消"


class ConfirmationNotPending(AgentSessionError):
    default_message = "当前没有待确认的操作"


class ConfirmationInvalid(AgentSessionError):
    default_message = "确认结果无效"


class SessionStateInvalid(AgentSessionError):
    default_message = "会话状态不可读，请新建会话"


class ContextBudgetExceeded(AgentSessionError):
    default_message = "模型上下文窗口不足，请调大 LLM_CONTEXT_SIZE 或减少工具/记忆预算"


class MemoryDisabled(AgentSessionError):
    default_message = "长期记忆未启用"


class ToolConfigurationExceeded(AgentSessionError):
    default_message = "工具配置无效或超过数量上限，请检查 operations/allowlist 与工具名"


class InvalidPageContext(AgentSessionError):
    default_message = "页面上下文无效，请检查 page/object 参数"


class ProposalNotFound(AgentSessionError):
    default_message = "建议不存在或不属于当前会话"


class ProposalExpired(AgentSessionError):
    default_message = "建议已过期，请重新生成"


class ProposalStateConflict(AgentSessionError):
    default_message = "建议状态已变化，无法执行该操作"
