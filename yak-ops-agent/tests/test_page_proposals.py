"""Proposal lifecycle: expiry, applied/dismissed, persistence."""

from __future__ import annotations

import asyncio
import tempfile
import unittest
from datetime import UTC, datetime, timedelta
from pathlib import Path

from yak_agent.config import Settings
from yak_agent.page_context import PageContext
from yak_agent.service import persistence
from yak_agent.service import session as session_service
from yak_agent.service.errors import (
    ProposalExpired,
    ProposalNotFound,
    ProposalStateConflict,
)
from yak_agent.service.session import SESSIONS, Identity, expire_proposals, resolve_proposal
from yak_agent.yak_client import YakAuth


def _settings() -> Settings:
    return Settings(
        llm_base_url="http://llm.example",
        llm_api_key="test-key",
        llm_model="test-model",
        yak_ops_base_url="http://yak.example",
        yak_ops_token="test-token",
        llm_context_size=64000,
        memory_enabled=False,
    )


def _identity() -> Identity:
    return Identity(
        owner="u-1",
        workspace_id="1",
        auth=YakAuth(base_url="http://yak.example", token="test-token"),
        persistent=True,
    )


def _context() -> PageContext:
    return PageContext(
        page="data-sync.task.editor",
        objectType="data-sync-task",
        objectId="42",
        objectName="orders_sync",
        tab="sink",
    )


def _proposal(proposal_id: str, expires_in: int = 1800) -> dict:
    now = datetime.now(UTC)
    return {
        "proposalId": proposal_id,
        "status": "pending",
        "expiresAt": (now + timedelta(seconds=expires_in)).isoformat(),
        "patch": [],
    }


class ProposalLifecycleTests(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self._original_dir = persistence.SESSION_DIR
        persistence.SESSION_DIR = Path(self._tmp.name)
        SESSIONS.clear()
        session_service._CONTEXT_LOCKS.clear()
        self.session, _ = asyncio.run(
            session_service.resolve_page_session(_identity(), _settings(), _context())
        )

    def tearDown(self) -> None:
        SESSIONS.clear()
        session_service._CONTEXT_LOCKS.clear()
        persistence.SESSION_DIR = self._original_dir
        self._tmp.cleanup()

    def test_expired_pending_proposal_is_marked(self) -> None:
        self.session.proposals.append(_proposal("p1", expires_in=-1))

        expire_proposals(self.session.proposals)

        self.assertEqual(self.session.proposals[0]["status"], "expired")

    def test_resolve_applied_is_persisted_and_idempotent(self) -> None:
        self.session.proposals.append(_proposal("p1"))

        resolved = resolve_proposal(self.session, "p1", "applied")
        self.assertEqual(resolved["status"], "applied")
        self.assertIsNotNone(resolved["resolvedAt"])
        self.assertEqual(resolve_proposal(self.session, "p1", "applied")["status"], "applied")

        restored = persistence.read_meta(self.session.sid)["proposals"][0]
        self.assertEqual(restored["status"], "applied")

    def test_resolve_rejects_unknown_and_expired(self) -> None:
        self.session.proposals.append(_proposal("p1", expires_in=-1))

        with self.assertRaises(ProposalNotFound):
            resolve_proposal(self.session, "missing", "applied")
        with self.assertRaises(ProposalExpired):
            resolve_proposal(self.session, "p1", "applied")

    def test_resolve_rejects_state_change(self) -> None:
        self.session.proposals.append(_proposal("p1"))
        resolve_proposal(self.session, "p1", "applied")

        with self.assertRaises(ProposalStateConflict):
            resolve_proposal(self.session, "p1", "dismissed")


if __name__ == "__main__":
    unittest.main()
