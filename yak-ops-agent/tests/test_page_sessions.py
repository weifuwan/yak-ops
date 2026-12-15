"""Page session resolution: one session per page/object key."""

from __future__ import annotations

import asyncio
import json
import tempfile
import unittest
from pathlib import Path

from yak_agent.config import Settings
from yak_agent.page_context import PageContext
from yak_agent.service import persistence
from yak_agent.service import session as session_service
from yak_agent.service.errors import SessionBusy, SessionStateInvalid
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


def _identity(owner: str = "u-1") -> Identity:
    return Identity(
        owner=owner,
        workspace_id="1",
        auth=YakAuth(base_url="http://yak.example", token="test-token"),
        persistent=True,
    )


def _context(**overrides) -> PageContext:
    values = {
        "page": "datasource.detail",
        "objectType": "datasource",
        "objectId": "12",
        "objectName": "mysql_prod",
        "tab": "tables",
    }
    values.update(overrides)
    return PageContext(**values)


class PageSessionTests(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self._original_dir = persistence.SESSION_DIR
        persistence.SESSION_DIR = Path(self._tmp.name)
        SESSIONS.clear()
        session_service._CONTEXT_LOCKS.clear()

    def tearDown(self) -> None:
        SESSIONS.clear()
        session_service._CONTEXT_LOCKS.clear()
        persistence.SESSION_DIR = self._original_dir
        self._tmp.cleanup()

    def test_reuses_the_session_for_the_same_context(self) -> None:
        identity = _identity()

        first, created = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context())
        )
        second, reused = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context())
        )

        self.assertTrue(created)
        self.assertFalse(reused)
        self.assertEqual(first.sid, second.sid)
        self.assertEqual(second.title, "数据源详情 · mysql_prod")
        self.assertIn("pageContext", persistence.read_meta(first.sid))
        self.assertEqual(session_service._CONTEXT_LOCKS, {})

    def test_new_object_gets_a_new_session(self) -> None:
        identity = _identity()
        first, _ = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context())
        )
        second, created = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context(objectId="13"))
        )

        self.assertTrue(created)
        self.assertNotEqual(first.sid, second.sid)

    def test_tab_change_updates_context_without_new_session(self) -> None:
        identity = _identity()
        first, _ = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context())
        )
        second, created = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context(tab="columns"))
        )

        self.assertFalse(created)
        self.assertEqual(first.sid, second.sid)
        self.assertEqual(second.page_context.tab, "columns")

    def test_context_change_is_rejected_while_busy(self) -> None:
        identity = _identity()
        session, _ = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context())
        )
        session.busy = True

        with self.assertRaises(SessionBusy):
            asyncio.run(
                session_service.resolve_page_session(identity, _settings(), _context(tab="columns"))
            )

    def test_restores_a_page_session_from_disk(self) -> None:
        identity = _identity()
        first, _ = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context())
        )
        SESSIONS.clear()

        second, created = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context())
        )

        self.assertFalse(created)
        self.assertEqual(first.sid, second.sid)
        self.assertEqual(second.page_context.object_id, "12")

    def test_different_owner_does_not_reuse(self) -> None:
        first, _ = asyncio.run(
            session_service.resolve_page_session(_identity("u-1"), _settings(), _context())
        )
        second, created = asyncio.run(
            session_service.resolve_page_session(_identity("u-2"), _settings(), _context())
        )

        self.assertTrue(created)
        self.assertNotEqual(first.sid, second.sid)

    def test_editor_page_session_registers_proposal_tool(self) -> None:
        context = PageContext(
            page="data-sync.task.editor",
            objectType="data-sync-task",
            objectId="42",
            objectName="orders_sync",
            tab="sink",
        )
        session, _ = asyncio.run(
            session_service.resolve_page_session(_identity(), _settings(), context)
        )
        schemas = asyncio.run(session.agent._prepare_model_input())["tools"]
        names = {schema["function"]["name"] for schema in schemas}

        self.assertIn("propose_form_patch", names)
        self.assertNotIn("create_sync_task", names)

    def test_corrupt_page_context_never_falls_back_to_full_tools(self) -> None:
        identity = _identity()
        session, _ = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context())
        )
        meta = persistence.read_meta(session.sid)
        meta["pageContext"] = {"page": "broken"}
        persistence.write_atomic(
            persistence.meta_path(session.sid), json.dumps(meta, ensure_ascii=False)
        )
        SESSIONS.clear()

        with self.assertRaises(SessionStateInvalid):
            session_service.load_session(session.sid, identity, _settings())

    def test_corrupt_page_context_without_context_key_never_falls_back(self) -> None:
        identity = _identity()
        session, _ = asyncio.run(
            session_service.resolve_page_session(identity, _settings(), _context())
        )
        meta = persistence.read_meta(session.sid)
        meta["pageContext"] = {"page": "broken"}
        meta.pop("contextKey", None)
        persistence.write_atomic(
            persistence.meta_path(session.sid), json.dumps(meta, ensure_ascii=False)
        )
        SESSIONS.clear()

        with self.assertRaises(SessionStateInvalid):
            session_service.load_session(session.sid, identity, _settings())

    def test_legacy_session_has_no_page_context(self) -> None:
        session = session_service.create_session("legacy", _identity(), _settings())

        self.assertIsNone(session.page_context)
        self.assertEqual(session.context_key, "")


if __name__ == "__main__":
    unittest.main()
