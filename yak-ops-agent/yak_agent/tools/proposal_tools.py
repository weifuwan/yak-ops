"""Read-only form proposal tool: draft patches, never submit them."""

from __future__ import annotations

import json
import uuid
from collections.abc import Callable
from datetime import UTC, datetime, timedelta
from typing import Any

from agentscope.message import TextBlock, ToolResultState
from agentscope.tool import FunctionTool, ToolChunk

from yak_agent.page_context import FormSpec, PageSpec

ProposalSink = Callable[[dict[str, Any]], None]


def build_proposal_tool(page: PageSpec, form: FormSpec, sink: ProposalSink) -> FunctionTool:
    """Build `propose_form_patch` for one page form contract."""

    async def propose_form_patch(
        summary: str,
        patch: list[dict[str, Any]],
        warnings: list[str] | None = None,
    ) -> ToolChunk:
        """Propose form field changes for the user to review and apply.

        Args:
            summary: Short human-readable description of the change.
            patch: List of {"path": "/json/pointer", "value": ...} entries.
            warnings: Optional caveats for the user.
        """
        error = _validate_patch(form, summary, patch, warnings)
        if error is not None:
            return ToolChunk(
                content=[TextBlock(text=f"ProposalError: {error}")],
                state=ToolResultState.ERROR,
            )
        # Keep only JSON-safe values in the proposal that is persisted and sent.
        patch = json.loads(json.dumps(patch, ensure_ascii=False, default=str))
        created = datetime.now(UTC)
        proposal = {
            "type": "form_proposal",
            "proposalId": f"prop_{uuid.uuid4().hex}",
            "page": page.id,
            "formId": form.id,
            "mode": form.mode,
            "version": form.version,
            "summary": summary.strip(),
            "patch": patch,
            "warnings": [str(value) for value in warnings or ()],
            "status": "pending",
            "resolvedAt": None,
            "createdAt": created.isoformat(),
            "expiresAt": (created + timedelta(minutes=30)).isoformat(),
        }
        sink(proposal)
        return ToolChunk(
            content=[TextBlock(text=f"已生成建议 {proposal['proposalId']}：{proposal['summary']}")],
            metadata={"form_proposal": proposal},
        )

    allowed = ", ".join(f"{field.pointer}:{field.value_type}" for field in form.fields)
    return FunctionTool(
        propose_form_patch,
        name="propose_form_patch",
        description=(
            "Generate a form patch for the user to review; never submit it. "
            f"Allowed JSON Pointer paths: {allowed}. "
            "The user must click Apply and then submit the page form themselves."
        ),
        input_schema={
            "type": "object",
            "properties": {
                "summary": {"type": "string", "description": "Short change summary"},
                "patch": {
                    "type": "array",
                    "minItems": 1,
                    "items": {
                        "type": "object",
                        "properties": {
                            "path": {
                                "type": "string",
                                "description": f"One of: {allowed}",
                            },
                            "value": {"description": "New field value"},
                        },
                        "required": ["path", "value"],
                    },
                },
                "warnings": {
                    "type": "array",
                    "items": {"type": "string"},
                    "description": "Optional caveats for the user",
                },
            },
            "required": ["summary", "patch"],
        },
        is_read_only=True,
        is_concurrency_safe=False,
    )


def _validate_patch(
    form: FormSpec,
    summary: str,
    patch: list[dict[str, Any]],
    warnings: list[str] | None,
) -> str | None:
    if not isinstance(summary, str) or not summary.strip():
        return "summary must be a non-empty string"
    if len(summary) > 500:
        return "summary must be at most 500 characters"
    if not isinstance(patch, list) or not patch:
        return "patch must be a non-empty array"
    if len(patch) > form.max_items:
        return f"patch has too many items (max {form.max_items})"
    seen_paths: set[str] = set()
    for item in patch:
        if not isinstance(item, dict):
            return "each patch item must be an object"
        path = item.get("path")
        if not isinstance(path, str) or not path.startswith("/"):
            return "each patch item needs a JSON Pointer path"
        if path in seen_paths:
            return f"duplicate patch path {path!r}"
        seen_paths.add(path)
        field = form.match_field(path)
        if field is None:
            return f"path {path!r} is not a known form field"
        if any(_path_overlaps(path, blocked) for blocked in form.sensitive_paths):
            return f"refusing to patch sensitive path {path!r}"
        if "value" not in item:
            return f"patch item {path!r} needs a value"
        if not _value_matches(item["value"], field.value_type):
            return f"path {path!r} expects {field.value_type}"
    try:
        encoded = json.dumps(patch, ensure_ascii=False, default=str).encode("utf-8")
    except (TypeError, ValueError):
        return "patch is not JSON serializable"
    if len(encoded) > form.max_patch_bytes:
        return f"patch exceeds {form.max_patch_bytes} bytes"
    if warnings is not None:
        if not isinstance(warnings, list):
            return "warnings must be an array of strings"
        if len(warnings) > 20:
            return "warnings has too many items (max 20)"
        if any(not isinstance(value, str) or len(value) > 200 for value in warnings):
            return "each warning must be a string of at most 200 characters"
    return None


def _value_matches(value: Any, value_type: str) -> bool:
    if value_type == "string":
        return isinstance(value, str)
    if value_type == "integer":
        return isinstance(value, int) and not isinstance(value, bool)
    if value_type == "number":
        return isinstance(value, (int, float)) and not isinstance(value, bool)
    if value_type == "boolean":
        return isinstance(value, bool)
    if value_type == "object":
        return isinstance(value, dict)
    if value_type == "array":
        return isinstance(value, list)
    if value_type == "null":
        return value is None
    return False


def _path_overlaps(path: str, other: str) -> bool:
    return path == other or path.startswith(other + "/") or other.startswith(path + "/")
