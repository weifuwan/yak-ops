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
            await self._require_preview_datasources(values)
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

    async def _require_preview_datasources(self, values: dict[str, Any]) -> None:
        raw = values.get("parameters_json")
        try:
            parameters = json.loads(raw) if isinstance(raw, str) else None
        except json.JSONDecodeError as ex:
            raise PageScopeViolation("parameters_json must be valid JSON") from ex
        if not isinstance(parameters, dict):
            raise PageScopeViolation("parameters_json must be a JSON object")
        definition = parameters.get("intent")
        if not isinstance(definition, dict):
            raise PageScopeViolation("parameters_json requires an intent object")
        allowed = await self._task_datasource_ids()
        for section in ("source", "sink"):
            endpoint = definition.get(section)
            value = endpoint.get("datasourceId") if isinstance(endpoint, dict) else None
            if value is None or str(value) not in allowed:
                raise PageScopeViolation(
                    f"{section} datasource {value!r} is not referenced by the current task"
                )

    async def _task_datasource_ids(self) -> set[str]:
        task = await self._load_task()
        return _collect_datasource_ids(task)

    async def _load_task(self) -> dict[str, Any]:
        return await self._execute("get_sync_task", {"task_code": self._task_code()})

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
        raw = await asyncio.to_thread(
            execute,
            op,
            self._auth,
            values,
            self._project_code,
            truncate_output=False,
        )
        try:
            data = json.loads(raw)
        except (TypeError, ValueError) as ex:
            raise PageScopeViolation(f"{op_id} returned non-JSON data") from ex
        if not isinstance(data, dict):
            raise PageScopeViolation(f"{op_id} returned an unexpected payload")
        return data


def _collect_datasource_ids(task: dict[str, Any]) -> set[str]:
    parameters = task.get("parameters")
    if isinstance(parameters, str):
        try:
            parameters = json.loads(parameters)
        except json.JSONDecodeError:
            return set()
    if not isinstance(parameters, dict):
        return set()
    definition = parameters.get("intent")
    key = "datasourceId"
    if "intent" not in parameters:
        definition = parameters.get("definition")
        key = "datasource-id"
    if not isinstance(definition, dict):
        return set()
    ids: set[str] = set()
    for section in ("source", "sink"):
        endpoint = definition.get(section)
        if not isinstance(endpoint, dict):
            continue
        value = endpoint.get(key)
        if value is not None:
            ids.add(str(value))
    return ids
