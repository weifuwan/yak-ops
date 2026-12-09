"""Execution-layer object scope for page-scoped agent tools.

Prompt rules are not a security boundary: every page tool call is checked
against the page context before the REST operation runs.
"""

from __future__ import annotations

import asyncio
import json
from typing import Any

from yak_agent.page_context import PageContext
from yak_agent.tools.registry import load_operations
from yak_agent.tools.runtime import execute


class PageScopeViolation(Exception):
    """A page tool tried to read an object outside the page context."""


class PageToolGuard:
    """Validate page/object bindings before an operation is executed."""

    def __init__(self, context: PageContext, auth: Any, project_code: int) -> None:
        self._context = context
        self._auth = auth
        self._project_code = project_code
        self._operations = {str(op.get("id", "")): op for op in load_operations()}
        self._task: dict[str, Any] | None = None
        self._datasource_ids: set[str] | None = None
        self._instance_ok: dict[str, bool] = {}

    async def validate(self, op_id: str, values: dict[str, Any]) -> dict[str, Any]:
        if self._context.page == "datasource.detail":
            self._datasource_detail(op_id, values)
        elif self._context.page in ("data-sync.task.detail", "data-sync.task.editor"):
            await self._task_detail(op_id, values)
        else:
            raise PageScopeViolation(f"no object scope guard for page {self._context.page!r}")
        return values

    def _datasource_detail(self, op_id: str, values: dict[str, Any]) -> None:
        if op_id not in (
            "get_data_source",
            "list_data_source_tables",
            "list_data_source_columns",
        ):
            raise PageScopeViolation(f"operation {op_id!r} is not scoped for this page")
        expected = str(self._context.object_id)
        actual = str(values.get("data_source_id", ""))
        if actual != expected:
            raise PageScopeViolation(
                f"page is scoped to datasource {expected}, refusing {actual or '<missing>'}"
            )

    async def _task_detail(self, op_id: str, values: dict[str, Any]) -> None:
        task_code = self._task_code()
        if op_id == "get_sync_task":
            self._bind(values, "task_code", task_code)
            return
        if op_id == "list_sync_instances":
            self._bind(values, "task_code", task_code)
            return
        if op_id == "preview_sync_task":
            return
        if op_id in ("get_data_source", "list_data_source_tables", "list_data_source_columns"):
            await self._require_task_datasource(values)
            return
        if op_id == "get_sync_instance_detail":
            await self._require_task_instance(values, "instance_id")
            return
        if op_id == "query_task_log":
            await self._require_task_instance(values, "task_instance_id")
            return
        raise PageScopeViolation(f"operation {op_id!r} is not scoped for this page")

    @staticmethod
    def _bind(values: dict[str, Any], key: str, expected: int) -> None:
        actual = values.get(key)
        if actual is None:
            values[key] = expected
            return
        if str(actual) != str(expected):
            raise PageScopeViolation(f"page is scoped to {key}={expected}, refusing {actual!r}")

    def _task_code(self) -> int:
        try:
            return int(self._context.object_id or "")
        except (TypeError, ValueError) as ex:
            raise PageScopeViolation("page objectId must be a numeric taskCode") from ex

    async def _require_task_datasource(self, values: dict[str, Any]) -> None:
        actual = str(values.get("data_source_id", ""))
        allowed = await self._task_datasource_ids()
        if actual not in allowed:
            raise PageScopeViolation(
                f"datasource {actual or '<missing>'} is not referenced by the current task"
            )

    async def _task_datasource_ids(self) -> set[str]:
        if self._datasource_ids is None:
            task = await self._load_task()
            self._datasource_ids = _collect_datasource_ids(task)
        return self._datasource_ids

    async def _load_task(self) -> dict[str, Any]:
        if self._task is None:
            self._task = await self._execute("get_sync_task", {"task_code": self._task_code()})
        return self._task

    async def _require_task_instance(self, values: dict[str, Any], key: str) -> None:
        instance_id = values.get(key)
        if instance_id is None:
            raise PageScopeViolation(f"missing {key}")
        cache_key = str(instance_id)
        if cache_key not in self._instance_ok:
            try:
                numeric_id = int(instance_id)
            except (TypeError, ValueError) as ex:
                raise PageScopeViolation(f"{key} must be numeric") from ex
            detail = await self._execute("get_sync_instance_detail", {"instance_id": numeric_id})
            definition_id = detail.get("definitionId") or detail.get("taskCode")
            self._instance_ok[cache_key] = str(definition_id) == str(self._context.object_id)
        if not self._instance_ok[cache_key]:
            raise PageScopeViolation(
                f"instance {instance_id} does not belong to task {self._context.object_id}"
            )

    async def _execute(self, op_id: str, values: dict[str, Any]) -> dict[str, Any]:
        op = self._operations.get(op_id)
        if op is None:
            raise PageScopeViolation(f"unknown operation {op_id!r}")
        raw = await asyncio.to_thread(execute, op, self._auth, values, self._project_code)
        try:
            data = json.loads(raw)
        except (TypeError, ValueError) as ex:
            raise PageScopeViolation(f"{op_id} returned non-JSON data") from ex
        if not isinstance(data, dict):
            raise PageScopeViolation(f"{op_id} returned an unexpected payload")
        return data


def _collect_datasource_ids(value: Any) -> set[str]:
    ids: set[str] = set()

    def walk(node: Any) -> None:
        if isinstance(node, dict):
            for key, item in node.items():
                if key in ("datasource-id", "datasourceId"):
                    ids.add(str(item))
                else:
                    walk(item)
        elif isinstance(node, list):
            for item in node:
                walk(item)
        elif isinstance(node, str) and node.lstrip().startswith(("{", "[")):
            try:
                walk(json.loads(node))
            except json.JSONDecodeError:
                return

    walk(value)
    return ids
