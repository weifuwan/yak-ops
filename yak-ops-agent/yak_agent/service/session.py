"""Session records, identity, and lifecycle."""

from __future__ import annotations

import asyncio
import logging
import time
import uuid
from collections import deque
from dataclasses import dataclass, field
from datetime import UTC, datetime
from typing import Any

from agentscope.event import RequireUserConfirmEvent
from agentscope.state import AgentState

from yak_agent.agent.budget import ContextBudgetError
from yak_agent.agent.builder import build_agent
from yak_agent.config import Settings
from yak_agent.memory import get_memory
from yak_agent.page_context import PageContext, get_page_registry
from yak_agent.page_context import context_key as build_context_key
from yak_agent.service import persistence
from yak_agent.service.errors import (
    ContextBudgetExceeded,
    ProposalExpired,
    ProposalNotFound,
    ProposalStateConflict,
    QueueItemNotFound,
    QueueItemStarted,
    SessionBusy,
    SessionForbidden,
    SessionNotFound,
    SessionQueueFull,
    SessionStateInvalid,
    ToolConfigurationExceeded,
)
from yak_agent.service.events import EventLog
from yak_agent.tools.validation import ToolConfigurationError
from yak_agent.workspace import SessionWorkspace
from yak_agent.yak_client import YakAuth

_LOGGER = logging.getLogger(__name__)


@dataclass
class Turn:
    """One user message turn and its lifecycle on this process."""

    turn_id: str
    started_at: float
    status: str = "running"  # running | awaiting_confirmation | interrupting
    task: asyncio.Task | None = None
    interrupt_requested: bool = False
    reply_id: str = ""
    message: str = ""
    queue_id: str = ""  # queue item this turn was started from; "" for direct sends


def _idle_event() -> asyncio.Event:
    """Start in the idle state so a freshly created session can turn immediately."""
    event = asyncio.Event()
    event.set()
    return event


@dataclass
class QueuedMessage:
    """One message waiting for the current turn to finish.

    Queue items live in memory only: a process restart drops them, and each
    item carries the session credentials captured at enqueue time.
    """

    queue_id: str
    message: str
    created_at: float
    started: asyncio.Event = field(default_factory=asyncio.Event)
    attached: asyncio.Event = field(default_factory=asyncio.Event)
    cancelled: asyncio.Event = field(default_factory=asyncio.Event)
    cancel_reason: str = ""  # cancelled | session_deleted | start_failed
    turn_id: str = ""
    turn_cursor: int = 0  # replay start for this item's SSE, set when it starts


@dataclass
class Session:
    sid: str
    agent: Any
    workspace: SessionWorkspace
    owner: str = "local"
    workspace_id: str = ""
    auth: Any = None  # per-session YakAuth; refreshed in place on each request
    memory: Any = None  # YakReMeMiddleware shared by (owner, workspace)
    confirm_future: asyncio.Future | None = None
    pending_event: RequireUserConfirmEvent | None = None
    busy: bool = False
    persistent: bool = True
    deleting: bool = False  # set before delete awaits; blocks new turns
    turn: Turn | None = None
    event_log: EventLog = field(default_factory=EventLog)
    queue: deque[QueuedMessage] = field(default_factory=deque)
    queue_worker: asyncio.Task | None = None
    idle_event: asyncio.Event = field(default_factory=_idle_event)
    title: str = ""
    preview: str = ""
    page_context: PageContext | None = None
    context_key: str = ""
    proposals: list[dict[str, Any]] = field(default_factory=list)
    usage: dict[str, int] = field(default_factory=dict)
    last_active_at: float = field(default_factory=time.time)
    # Context capacity snapshot: the last real prompt size, the configured
    # window, the per-component breakdown, and the raw (cache-inclusive) usage
    # used to derive the average cache hit rate.
    context_tokens: int = 0
    context_limit_tokens: int = 0
    context_snapshot: dict[str, Any] | None = None
    # Derived, per-process cache of the fixed context components (tool schemas,
    # skills, system prompt) so the breakdown does not rebuild them every call.
    context_fixed: dict[str, int] = field(default_factory=dict)
    raw_usage: dict[str, int] = field(default_factory=dict)


@dataclass(frozen=True)
class Identity:
    """Verified caller identity resolved from the frontend headers."""

    owner: str
    workspace_id: str
    auth: YakAuth
    persistent: bool


SESSIONS: dict[str, Session] = {}
# Sids whose delete is in flight. The in-memory object is popped late (after
# memory flush/SSE close), so this marker is what stops a concurrent request
# from loading the on-disk state and starting a turn that would resurrect it.
_DELETING: set[str] = set()
# Keyed locks are reference-counted and released when no page-open is waiting.
_CONTEXT_LOCKS: dict[tuple[str, str, str], _ContextLock] = {}
_MAX_PROPOSALS = persistence.MAX_PROPOSALS


@dataclass
class _ContextLock:
    lock: asyncio.Lock = field(default_factory=asyncio.Lock)
    refs: int = 0


def _acquire_context_lock(key: tuple[str, str, str]) -> asyncio.Lock:
    entry = _CONTEXT_LOCKS.get(key)
    if entry is None:
        entry = _ContextLock()
        _CONTEXT_LOCKS[key] = entry
    entry.refs += 1
    return entry.lock


def _release_context_lock(key: tuple[str, str, str]) -> None:
    entry = _CONTEXT_LOCKS.get(key)
    if entry is None:
        return
    entry.refs -= 1
    if entry.refs <= 0:
        _CONTEXT_LOCKS.pop(key, None)


def _proposal_sink(proposals: list[dict[str, Any]]):
    def add(proposal: dict[str, Any]) -> None:
        proposals.append(proposal)
        if len(proposals) > _MAX_PROPOSALS:
            del proposals[:-_MAX_PROPOSALS]

    return add


def mark_expired_proposals(proposals: list[dict[str, Any]]) -> bool:
    """Mark pending proposals whose expiresAt has passed; return whether any changed."""
    now = datetime.now(UTC)
    changed = False
    for proposal in proposals:
        if not isinstance(proposal, dict):
            continue
        status = str(proposal.get("status") or "pending")
        proposal["status"] = status
        if status != "pending":
            continue
        expires_at = proposal.get("expiresAt")
        if not expires_at:
            continue
        try:
            expiry = datetime.fromisoformat(str(expires_at).replace("Z", "+00:00"))
        except ValueError:
            continue
        if expiry.tzinfo is None:
            expiry = expiry.replace(tzinfo=UTC)
        if expiry <= now:
            proposal["status"] = "expired"
            proposal["resolvedAt"] = now.isoformat()
            changed = True
    return changed


def expire_proposals(proposals: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """Mark pending proposals whose expiresAt has passed."""
    mark_expired_proposals(proposals)
    return proposals


def resolve_proposal_in_list(
    proposals: list[dict[str, Any]],
    proposal_id: str,
    status: str,
) -> tuple[dict[str, Any], bool]:
    """Resolve one proposal in a list; return (proposal, changed)."""
    if status not in ("applied", "dismissed"):
        raise ProposalStateConflict("proposal status must be applied or dismissed")
    dirty = mark_expired_proposals(proposals)
    proposal = next(
        (
            item
            for item in proposals
            if isinstance(item, dict) and item.get("proposalId") == proposal_id
        ),
        None,
    )
    if proposal is None:
        raise ProposalNotFound()
    if proposal.get("status") == "expired":
        raise ProposalExpired()
    current = str(proposal.get("status") or "pending")
    if current in ("applied", "dismissed"):
        if current == status:
            return proposal, dirty
        raise ProposalStateConflict(f"proposal is already {current}; cannot change it to {status}")
    proposal["status"] = status
    proposal["resolvedAt"] = datetime.now(UTC).isoformat()
    return proposal, True


def resolve_proposal(
    session: Session,
    proposal_id: str,
    status: str,
) -> dict[str, Any]:
    proposal, changed = resolve_proposal_in_list(session.proposals, proposal_id, status)
    if changed:
        persistence.persist(session)
    return proposal


def mark_deleting(sid: str) -> None:
    _DELETING.add(sid)


def unmark_deleting(sid: str) -> None:
    _DELETING.discard(sid)


def _memory_scope_in_use(owner: str, workspace_id: str) -> bool:
    """Keep one ReMe runtime per scope while any loaded session references it."""
    return any(
        session.owner == owner and session.workspace_id == workspace_id
        for session in SESSIONS.values()
    )


def _page_context_from_meta(meta: dict[str, Any]) -> PageContext | None:
    raw = meta.get("pageContext")
    if not isinstance(raw, dict):
        return None
    try:
        context = PageContext.model_validate(raw)
        get_page_registry().validate_context(context)
        return context
    except Exception as ex:  # noqa: BLE001 - malformed context must not block resume
        _LOGGER.warning("session pageContext ignored: %s", ex)
        return None


def create_session(
    sid: str,
    identity: Identity,
    settings: Settings,
    page_context: PageContext | None = None,
) -> Session:
    workspace = SessionWorkspace(persistence.SESSION_DIR / sid / "workspace")
    memory = (
        get_memory(identity.owner, identity.workspace_id, settings, _memory_scope_in_use)
        if identity.persistent and page_context is None
        else None
    )
    proposals: list[dict[str, Any]] = []
    try:
        agent = build_agent(
            settings,
            state=AgentState(session_id=sid),
            workspace=workspace,
            auth=identity.auth,
            project_code=int(identity.workspace_id),
            memory=memory,
            audit_caller=identity.owner,
            page_context=page_context,
            proposal_sink=_proposal_sink(proposals),
        )
    except ContextBudgetError as ex:
        raise ContextBudgetExceeded(str(ex)) from ex
    except ToolConfigurationError as ex:
        raise ToolConfigurationExceeded(str(ex)) from ex
    session = Session(
        sid=sid,
        agent=agent,
        workspace=workspace,
        owner=identity.owner,
        workspace_id=identity.workspace_id,
        auth=identity.auth,
        memory=memory,
        persistent=identity.persistent,
        page_context=page_context,
        context_key=build_context_key(page_context) if page_context is not None else "",
        proposals=proposals,
        context_limit_tokens=int(getattr(settings, "llm_context_size", 0) or 0),
    )
    SESSIONS[sid] = session
    return session


def load_session(sid: str, identity: Identity, settings: Settings | None) -> Session:
    if sid in _DELETING:
        raise SessionNotFound()
    if sid in SESSIONS:
        session = SESSIONS[sid]
        if session.owner != identity.owner or session.workspace_id != identity.workspace_id:
            raise SessionForbidden()
        return session

    if not identity.persistent:
        # No immutable user key: the session was never written to disk, so it
        # cannot be restored after the process (or the in-memory entry) is gone.
        raise SessionNotFound()

    path = persistence.state_path(sid)
    if not path.exists():
        raise SessionNotFound()
    meta = persistence.read_meta(sid)
    if (
        meta.get("owner") != identity.owner
        or str(meta.get("workspace", "")) != identity.workspace_id
    ):
        raise SessionForbidden()
    try:
        state = AgentState.model_validate_json(path.read_text(encoding="utf-8"))
    except Exception as ex:  # noqa: BLE001
        raise SessionStateInvalid() from ex
    workspace = SessionWorkspace(persistence.SESSION_DIR / sid / "workspace")
    page_context = _page_context_from_meta(meta)
    if ("pageContext" in meta or meta.get("contextKey")) and page_context is None:
        # Never load a page session with a malformed context: doing so would
        # fall back to the full tool surface and break the read-only boundary.
        raise SessionStateInvalid()
    memory = (
        get_memory(identity.owner, identity.workspace_id, settings, _memory_scope_in_use)
        if identity.persistent and settings is not None and page_context is None
        else None
    )
    proposals = [
        proposal for proposal in (meta.get("proposals") or []) if isinstance(proposal, dict)
    ]
    try:
        agent = build_agent(
            settings,
            state=state,
            workspace=workspace,
            auth=identity.auth,
            project_code=int(identity.workspace_id),
            memory=memory,
            audit_caller=identity.owner,
            page_context=page_context,
            proposal_sink=_proposal_sink(proposals),
        )
    except ContextBudgetError as ex:
        raise ContextBudgetExceeded(str(ex)) from ex
    except ToolConfigurationError as ex:
        raise ToolConfigurationExceeded(str(ex)) from ex
    stored_usage = meta.get("usage") or {}
    stored_context = meta.get("context")
    stored_raw_usage = meta.get("rawUsage") or {}
    session = Session(
        sid=sid,
        agent=agent,
        workspace=workspace,
        owner=identity.owner,
        workspace_id=identity.workspace_id,
        auth=identity.auth,
        memory=memory,
        title=str(meta.get("title", "")),
        preview=str(meta.get("preview", "")),
        page_context=page_context,
        context_key=(
            build_context_key(page_context)
            if page_context is not None
            else str(meta.get("contextKey", ""))
        ),
        proposals=proposals,
        usage={
            key: max(0, int(value))
            for key, value in stored_usage.items()
            if isinstance(value, (int, float))
        },
        context_tokens=max(0, int(meta.get("contextTokens") or 0)),
        context_limit_tokens=(
            int(getattr(settings, "llm_context_size", 0) or 0) if settings is not None else 0
        ),
        context_snapshot=stored_context if isinstance(stored_context, dict) else None,
        raw_usage={
            key: max(0, int(value))
            for key, value in stored_raw_usage.items()
            if isinstance(value, (int, float))
        },
    )
    SESSIONS[sid] = session
    return session


def remove_session(sid: str) -> None:
    SESSIONS.pop(sid, None)


def find_page_session(identity: Identity, page_context: PageContext) -> str | None:
    """Find a persisted/in-memory session for the same page+object key."""
    key = build_context_key(page_context)
    for session in SESSIONS.values():
        if (
            session.sid not in _DELETING
            and session.owner == identity.owner
            and session.workspace_id == identity.workspace_id
            and session.context_key == key
        ):
            return session.sid
    if not identity.persistent or not persistence.SESSION_DIR.exists():
        return None
    suffix = ".meta.json"
    for path in persistence.SESSION_DIR.glob(f"*{suffix}"):
        sid = path.name[: -len(suffix)]
        if sid in _DELETING:
            continue
        meta = persistence.read_meta(sid)
        if (
            meta.get("owner") == identity.owner
            and str(meta.get("workspace", "")) == identity.workspace_id
            and meta.get("contextKey") == key
        ):
            return sid
    return None


def _rebuild_page_agent(
    session: Session,
    settings: Settings,
    page_context: PageContext,
) -> None:
    try:
        agent = build_agent(
            settings,
            state=getattr(session.agent, "state", None),
            workspace=session.workspace,
            auth=session.auth,
            project_code=int(session.workspace_id),
            memory=session.memory,
            audit_caller=session.owner,
            page_context=page_context,
            proposal_sink=_proposal_sink(session.proposals),
        )
    except ContextBudgetError as ex:
        raise ContextBudgetExceeded(str(ex)) from ex
    except ToolConfigurationError as ex:
        raise ToolConfigurationExceeded(str(ex)) from ex
    session.agent = agent
    session.page_context = page_context
    session.context_key = build_context_key(page_context)
    session.context_fixed.clear()
    session.context_snapshot = None


async def resolve_page_session(
    identity: Identity,
    settings: Settings,
    page_context: PageContext,
) -> tuple[Session, bool]:
    """Return (session, created); reuse the page/object key unless busy."""
    try:
        spec = get_page_registry().validate_context(page_context)
    except ToolConfigurationError as ex:
        raise ToolConfigurationExceeded(str(ex)) from ex
    key = (identity.owner, identity.workspace_id, build_context_key(page_context))
    lock = _acquire_context_lock(key)
    try:
        async with lock:
            sid = find_page_session(identity, page_context)
            if sid is not None:
                session = load_session(sid, identity, settings)
                if not session.title:
                    label = page_context.object_name or page_context.object_id or ""
                    session.title = f"{spec.title} · {label}".strip(" ·")
                if session.page_context != page_context:
                    if session.busy or session.pending_event is not None or session.queue:
                        raise SessionBusy(
                            "会话正在处理、排队或等待确认，无法更新页面上下文，请稍后重试"
                        )
                    _rebuild_page_agent(session, settings, page_context)
                persistence.persist(session)
                return session, False

            sid = uuid.uuid4().hex
            session = create_session(sid, identity, settings, page_context)
            label = page_context.object_name or page_context.object_id or ""
            session.title = f"{spec.title} · {label}".strip(" ·")
            persistence.persist(session)
            return session, True
    finally:
        _release_context_lock(key)


def queue_position(session: Session, queue_id: str) -> int:
    """1-based position of one queued item; 0 when it is no longer queued."""
    for position, item in enumerate(session.queue, start=1):
        if item.queue_id == queue_id:
            return position
    return 0


def enqueue_message(session: Session, message: str, max_len: int) -> QueuedMessage:
    """Append one message to the FIFO queue; the caller starts the SSE stream."""
    if max_len <= 0 or len(session.queue) >= max_len:
        raise SessionQueueFull()
    item = QueuedMessage(
        queue_id=uuid.uuid4().hex,
        message=message,
        created_at=time.time(),
    )
    session.queue.append(item)
    session.last_active_at = time.time()
    return item


def cancel_queued_message(session: Session, queue_id: str) -> QueuedMessage:
    """Cancel one not-yet-started item; raises when it is gone or already running."""
    for item in session.queue:
        if item.queue_id == queue_id:
            session.queue.remove(item)
            item.cancel_reason = "cancelled"
            item.cancelled.set()
            return item
    turn = session.turn
    if turn is not None and turn.queue_id == queue_id:
        raise QueueItemStarted()
    raise QueueItemNotFound()


def refresh_session_auth(session: Session, auth: YakAuth | None) -> None:
    """Refresh the session's per-user credentials in place.

    YakAuth is a mutable object captured by the tool closures at build time —
    updating `session_id` (and base_url) here makes the running tools use the
    fresh frontend session on the next call.
    """
    if auth is not None and session.auth is not None:
        session.auth.session_id = auth.session_id
        session.auth.base_url = auth.base_url
        session.auth.api_time_zone = auth.api_time_zone
    elif auth is not None and session.auth is None:
        session.auth = auth


def evict_idle_sessions(
    settings: Settings,
    now: float | None = None,
    max_batch: int = 20,
) -> int:
    """Unload sessions idle past the TTL; state is already on disk.

    Only sessions with no running turn, no queued messages and no delete in
    flight are eligible, so a later message lazily reloads them. The batch cap
    bounds how long one pass can block the event loop (state writes are
    synchronous); the next pass continues with the rest.
    """
    ttl = settings.session_idle_seconds
    if ttl <= 0 or max_batch <= 0:
        return 0
    current = time.time() if now is None else now
    evicted = 0
    for sid, session in list(SESSIONS.items()):
        if evicted >= max_batch:
            break
        if session.busy or session.deleting or session.queue:
            continue
        if current - session.last_active_at < ttl:
            continue
        if session.queue_worker is not None:
            session.queue_worker.cancel()
            session.queue_worker = None
        if not persistence.persist(session):
            # Never drop a session from memory when its state could not be
            # written; keep it and retry on the next pass.
            _LOGGER.warning("idle session %s kept: persist failed", sid)
            continue
        remove_session(sid)
        evicted += 1
    if evicted:
        _LOGGER.info("unloaded %d idle session(s)", evicted)
    return evicted


async def session_eviction_loop(settings: Settings) -> None:
    """Periodically unload idle sessions so memory does not grow forever."""
    interval = max(5, int(settings.session_evict_interval_seconds))
    while True:
        await asyncio.sleep(interval)
        try:
            evict_idle_sessions(settings)
        except Exception as ex:  # noqa: BLE001 - one bad pass must not kill the loop
            _LOGGER.warning("idle session eviction failed: %s", ex)
