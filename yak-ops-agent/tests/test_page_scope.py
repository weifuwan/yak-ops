"""Execution-layer page scope: tools cannot read other page objects."""

from __future__ import annotations

import asyncio
import json
import unittest
from unittest.mock import patch

from yak_agent.config import Settings
from yak_agent.page_context import PageContext, get_page_registry
from yak_agent.tools.builder import build_tools
from yak_agent.tools.page_scope import PageScopeViolation, PageToolGuard
from yak_agent.yak_client import YakAuth

_AUTH = YakAuth(base_url="http://yak.example", token="test-token")


def _task() -> str:
    return json.dumps(
        {
            "id": 42,
            "parameters": {
                "definition": {
                    "source": {"datasource-id": "1"},
                    "sink": {"datasource-id": "2"},
                }
            },
        }
    )


def _fake_execute(op, auth, values, project_code, **kwargs):
    if op["id"] == "get_sync_task":
        return _task()
    if op["id"] == "get_sync_instance_detail":
        instance_id = int(values["instance_id"])
        return json.dumps({"definitionId": "42" if instance_id == 7 else "99"})
    raise AssertionError(f"unexpected operation {op['id']}")


def _preview_parameters(source_id: str = "1", sink_id: str = "2") -> str:
    return json.dumps(
        {
            "scope": "SINGLE_TABLE",
            "intent": {
                "version": 2,
                "source": {"datasourceId": source_id},
                "sink": {"datasourceId": sink_id},
            }
        }
    )


def _datasource_guard() -> PageToolGuard:
    return PageToolGuard(
        PageContext(page="datasource.detail", objectType="datasource", objectId="12"),
        _AUTH,
        1,
    )


def _task_guard() -> PageToolGuard:
    return PageToolGuard(
        PageContext(page="data-sync.task.detail", objectType="data-sync-task", objectId="42"),
        _AUTH,
        1,
    )


class PageScopeTests(unittest.TestCase):
    def _validate(self, guard, op_id, values):
        with patch("yak_agent.tools.page_scope.execute", side_effect=_fake_execute):
            return asyncio.run(guard.validate(op_id, values))

    def test_datasource_page_is_bound_to_current_datasource(self) -> None:
        guard = _datasource_guard()

        self._validate(guard, "get_data_source", {"data_source_id": 12})
        self._validate(guard, "list_data_source_tables", {"data_source_id": "12"})
        with self.assertRaises(PageScopeViolation):
            self._validate(guard, "get_data_source", {"data_source_id": 13})

    def test_task_page_binds_task_and_instances(self) -> None:
        guard = _task_guard()

        self._validate(guard, "get_sync_task", {"task_code": 42})
        with self.assertRaises(PageScopeViolation):
            self._validate(guard, "get_sync_task", {"task_code": 43})

        values = self._validate(guard, "list_sync_instances", {})
        self.assertEqual(values["task_code"], 42)
        with self.assertRaises(PageScopeViolation):
            self._validate(guard, "list_sync_instances", {"task_code": 43})

        self._validate(guard, "get_sync_instance_detail", {"instance_id": 7})
        self._validate(guard, "query_task_log", {"task_instance_id": "7"})
        with self.assertRaises(PageScopeViolation):
            self._validate(guard, "get_sync_instance_detail", {"instance_id": 8})
        with self.assertRaises(PageScopeViolation):
            self._validate(guard, "query_task_log", {"task_instance_id": 8})

    def test_task_page_only_allows_related_datasources(self) -> None:
        guard = _task_guard()

        self._validate(guard, "get_data_source", {"data_source_id": 1})
        self._validate(guard, "list_data_source_columns", {"data_source_id": "2"})
        with self.assertRaises(PageScopeViolation):
            self._validate(guard, "get_data_source", {"data_source_id": 3})

    def test_task_page_allows_preview_for_related_datasources(self) -> None:
        values = {"parameters_json": _preview_parameters()}

        self.assertEqual(self._validate(_task_guard(), "preview_sync_task", values), values)

    def test_task_page_rejects_preview_of_unrelated_datasource(self) -> None:
        guard = _task_guard()

        with self.assertRaises(PageScopeViolation):
            self._validate(
                guard,
                "preview_sync_task",
                {"parameters_json": _preview_parameters(source_id="3")},
            )
        with self.assertRaises(PageScopeViolation):
            self._validate(
                guard,
                "preview_sync_task",
                {"parameters_json": _preview_parameters(sink_id="3")},
            )
        with self.assertRaises(PageScopeViolation):
            self._validate(guard, "preview_sync_task", {"parameters_json": "not-json"})
        with self.assertRaises(PageScopeViolation):
            self._validate(guard, "preview_sync_task", {"parameters_json": "{}"})

    def test_operation_tool_is_wrapped_by_the_guard(self) -> None:
        page = get_page_registry().require("data-sync.task.detail")
        settings = Settings(
            llm_base_url="http://llm.example",
            llm_api_key="test-key",
            llm_model="test-model",
            yak_ops_base_url="http://yak.example",
            yak_ops_token="test-token",
            llm_context_size=64000,
            memory_enabled=False,
        )
        tools = {
            tool.name: tool
            for tool in build_tools(
                settings,
                auth=_AUTH,
                project_code=1,
                page_spec=page,
                page_context=PageContext(
                    page="data-sync.task.detail",
                    objectType="data-sync-task",
                    objectId="42",
                ),
            )
        }

        with self.assertRaises(PageScopeViolation):
            asyncio.run(tools["get_sync_task"].call(task_code=43))


if __name__ == "__main__":
    unittest.main()
