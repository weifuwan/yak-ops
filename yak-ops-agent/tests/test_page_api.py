"""HTTP contract for page sessions."""

from __future__ import annotations

import asyncio
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from yak_agent.api import server
from yak_agent.config import Settings
from yak_agent.service import persistence
from yak_agent.service.errors import InvalidPageContext
from yak_agent.service.session import SESSIONS, Identity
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


class PageSessionApiTests(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self._original_dir = persistence.SESSION_DIR
        persistence.SESSION_DIR = Path(self._tmp.name)
        SESSIONS.clear()

    def tearDown(self) -> None:
        SESSIONS.clear()
        persistence.SESSION_DIR = self._original_dir
        self._tmp.cleanup()

    def _call(self, body):
        identity = _identity()
        with (
            patch.object(server, "_get_settings", return_value=_settings()),
            patch.object(server, "request_identity", return_value=identity),
        ):
            return asyncio.run(server.create_session(None, body))

    def test_create_and_reuse_page_session(self) -> None:
        body = server.CreateSessionBody(
            page="datasource.detail",
            objectType="datasource",
            objectId="12",
            objectName="mysql_prod",
            tab="tables",
        )

        first = self._call(body)
        second = self._call(body)

        self.assertTrue(first["created"])
        self.assertFalse(second["created"])
        self.assertEqual(first["sessionId"], second["sessionId"])
        self.assertEqual(first["pageContext"]["objectId"], "12")

    def test_status_returns_page_context(self) -> None:
        body = server.CreateSessionBody(
            page="data-sync.task.detail",
            objectType="data-sync-task",
            objectId="42",
            objectName="orders_sync",
            tab="logs",
        )
        created = self._call(body)

        with (
            patch.object(server, "_get_settings", return_value=_settings()),
            patch.object(server, "request_identity", return_value=_identity()),
        ):
            status = asyncio.run(server.session_status(created["sessionId"], None))

        self.assertEqual(status["pageContext"]["page"], "data-sync.task.detail")
        self.assertEqual(status["pageContext"]["objectId"], "42")

    def test_resolve_proposal_marks_it_applied(self) -> None:
        body = server.CreateSessionBody(
            page="data-sync.task.editor",
            objectType="data-sync-task",
            objectId="42",
            objectName="orders_sync",
            tab="sink",
        )
        created = self._call(body)
        session = SESSIONS[created["sessionId"]]
        session.proposals.append(
            {
                "proposalId": "p1",
                "status": "pending",
                "expiresAt": "2999-01-01T00:00:00+00:00",
                "patch": [],
            }
        )

        with (
            patch.object(server, "_get_settings", return_value=_settings()),
            patch.object(server, "request_identity", return_value=_identity()),
        ):
            result = asyncio.run(
                server.resolve_proposal_status(
                    created["sessionId"],
                    "p1",
                    server.ProposalStatusBody(status="applied"),
                    None,
                )
            )

        self.assertEqual(result["proposal"]["status"], "applied")

    def test_resolve_proposal_on_disk_session_avoids_agent_rebuild(self) -> None:
        body = server.CreateSessionBody(
            page="data-sync.task.editor",
            objectType="data-sync-task",
            objectId="42",
            objectName="orders_sync",
            tab="sink",
        )
        created = self._call(body)
        session = SESSIONS[created["sessionId"]]
        session.proposals.append(
            {
                "proposalId": "p1",
                "status": "pending",
                "expiresAt": "2999-01-01T00:00:00+00:00",
                "patch": [],
            }
        )
        persistence.persist(session)
        SESSIONS.clear()

        with (
            patch.object(server, "_get_settings", return_value=_settings()),
            patch.object(server, "request_identity", return_value=_identity()),
            patch.object(
                server,
                "load_session",
                side_effect=AssertionError("proposal resolve must not rebuild the agent"),
            ),
        ):
            result = asyncio.run(
                server.resolve_proposal_status(
                    created["sessionId"],
                    "p1",
                    server.ProposalStatusBody(status="applied"),
                    None,
                )
            )

        self.assertEqual(result["proposal"]["status"], "applied")
        restored = persistence.read_meta(created["sessionId"])["proposals"][0]
        self.assertEqual(restored["status"], "applied")

    def test_status_marks_expired_proposals_on_disk(self) -> None:
        body = server.CreateSessionBody(
            page="data-sync.task.editor",
            objectType="data-sync-task",
            objectId="42",
            objectName="orders_sync",
            tab="sink",
        )
        created = self._call(body)
        session = SESSIONS[created["sessionId"]]
        session.proposals.append(
            {
                "proposalId": "p1",
                "status": "pending",
                "expiresAt": "2000-01-01T00:00:00+00:00",
                "patch": [],
            }
        )
        persistence.persist(session)
        SESSIONS.clear()

        with (
            patch.object(server, "_get_settings", return_value=_settings()),
            patch.object(server, "request_identity", return_value=_identity()),
        ):
            status = asyncio.run(server.session_status(created["sessionId"], None))

        self.assertEqual(status["proposals"][0]["status"], "expired")
        restored = persistence.read_meta(created["sessionId"])["proposals"][0]
        self.assertEqual(restored["status"], "expired")

    def test_object_context_without_page_is_rejected(self) -> None:
        body = server.CreateSessionBody(objectType="datasource", objectId="12")

        with self.assertRaises(InvalidPageContext):
            self._call(body)


if __name__ == "__main__":
    unittest.main()
