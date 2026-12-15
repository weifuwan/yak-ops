"""Page-scoped agent context: registry, validation and prompt rendering.

A page session is created from a small, whitelisted context (page/object/tab).
The registry (`pages.yaml`) decides which read-only tools and prompt fragment a
page may use; nothing here grants write access.
"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path
from typing import Any

import yaml
from pydantic import BaseModel, ConfigDict, Field, field_validator

from yak_agent.service.errors import InvalidPageContext

_PAGE_ID = re.compile(r"^[a-z][a-z0-9.-]{1,63}$")
_PROMPT_NAME = re.compile(r"^[a-z0-9][a-z0-9-]{0,63}$")
_OBJECT_TYPE = re.compile(r"^[A-Za-z][A-Za-z0-9_.:-]{0,31}$")
_OBJECT_ID = re.compile(r"^[A-Za-z0-9_.:-]{1,128}$")
_CONTROL_CHARS = re.compile(r"[\x00-\x1f\x7f]")
_FIELD_TYPES = frozenset({"string", "integer", "number", "boolean", "object", "array", "null"})
_PAGE_DIR = Path(__file__).resolve().parent
_REGISTRY_PATH = _PAGE_DIR / "pages.yaml"
_PROMPT_DIR = _PAGE_DIR / "prompts" / "pages"


class PageContext(BaseModel):
    """Host-provided page context; never trusted as an instruction."""

    model_config = ConfigDict(extra="forbid", populate_by_name=True)

    page: str
    object_type: str | None = Field(default=None, alias="objectType")
    object_id: str | None = Field(default=None, alias="objectId")
    object_name: str | None = Field(default=None, alias="objectName")
    tab: str | None = None

    @field_validator("page")
    @classmethod
    def _validate_page(cls, value: str) -> str:
        value = value.strip()
        if not _PAGE_ID.fullmatch(value):
            raise ValueError("page must match ^[a-z][a-z0-9.-]{1,63}$")
        return value

    @field_validator("object_type")
    @classmethod
    def _validate_object_type(cls, value: str | None) -> str | None:
        if value is None:
            return None
        value = value.strip()
        if not _OBJECT_TYPE.fullmatch(value):
            raise ValueError("objectType must be a short identifier")
        return value

    @field_validator("object_id")
    @classmethod
    def _validate_object_id(cls, value: str | None) -> str | None:
        if value is None:
            return None
        value = value.strip()
        if not _OBJECT_ID.fullmatch(value):
            raise ValueError("objectId must be 1-128 chars of [A-Za-z0-9_.:-]")
        return value

    @field_validator("object_name")
    @classmethod
    def _validate_object_name(cls, value: str | None) -> str | None:
        if value is None:
            return None
        value = _CONTROL_CHARS.sub("", value).strip()
        if len(value) > 256:
            raise ValueError("objectName must be at most 256 characters")
        return value or None

    @field_validator("tab")
    @classmethod
    def _validate_tab(cls, value: str | None) -> str | None:
        if value is None:
            return None
        value = value.strip()
        if len(value) > 64:
            raise ValueError("tab must be at most 64 characters")
        return value or None


@dataclass(frozen=True)
class FormField:
    pointer: str
    value_type: str


@dataclass(frozen=True)
class FormSpec:
    id: str
    mode: str
    version: int
    fields: tuple[FormField, ...]
    sensitive_paths: tuple[str, ...]
    max_patch_bytes: int
    max_items: int

    def match_field(self, path: str) -> FormField | None:
        segments = _pointer_segments(path)
        if segments is None or any(segment == "*" for segment in segments):
            return None
        for field in self.fields:
            pattern = _pointer_segments(field.pointer)
            if pattern is None or len(pattern) != len(segments):
                continue
            if all(
                (left == "*" and right.isdigit()) or left == right
                for left, right in zip(pattern, segments, strict=True)
            ):
                return field
        return None


@dataclass(frozen=True)
class PageSpec:
    id: str
    title: str
    object_types: tuple[str, ...]
    object_id_required: bool
    tabs: tuple[str, ...]
    prompt: str
    tools: tuple[str, ...]
    form: FormSpec | None = None

    def validate_context(self, context: PageContext) -> None:
        if context.object_type not in self.object_types:
            raise InvalidPageContext(
                f"objectType {context.object_type!r} is not supported by page {self.id!r}; "
                f"expected one of {list(self.object_types)}"
            )
        if self.object_id_required and not context.object_id:
            raise InvalidPageContext(f"objectId is required for page {self.id!r}")
        if context.tab and self.tabs and context.tab not in self.tabs:
            raise InvalidPageContext(
                f"tab {context.tab!r} is not supported by page {self.id!r}; "
                f"expected one of {list(self.tabs)}"
            )


class PageRegistry:
    def __init__(self, pages: dict[str, PageSpec]) -> None:
        self._pages = pages

    def require(self, page: str) -> PageSpec:
        spec = self._pages.get(page)
        if spec is None:
            raise InvalidPageContext(
                f"unknown page {page!r}; expected one of {sorted(self._pages)}"
            )
        return spec

    def validate_context(self, context: PageContext) -> PageSpec:
        spec = self.require(context.page)
        spec.validate_context(context)
        return spec

    def __len__(self) -> int:
        return len(self._pages)


def load_page_registry(
    path: Path | None = None,
    *,
    prompt_dir: Path | None = None,
) -> PageRegistry:
    """Load and validate `pages.yaml`; fail closed on any configuration error."""
    # Imported lazily: `yak_agent.tools.__init__` imports the tool builder,
    # which imports PageSpec from this module.
    from yak_agent.tools.registry import load_allowlist, load_operations
    from yak_agent.tools.validation import ToolConfigurationError

    registry_path = path or _REGISTRY_PATH
    prompts = prompt_dir or _PROMPT_DIR
    try:
        data = yaml.safe_load(registry_path.read_text(encoding="utf-8")) or {}
    except OSError as ex:
        raise ToolConfigurationError(f"page registry is unreadable: {registry_path}") from ex
    raw_pages = data.get("pages")
    if not isinstance(raw_pages, list) or not raw_pages:
        raise ToolConfigurationError(f"page registry has no pages: {registry_path}")

    operations = {str(op.get("id", "")): op for op in load_operations()}
    allowlist = load_allowlist()
    pages: dict[str, PageSpec] = {}
    for raw in raw_pages:
        spec = _parse_page(raw, operations, allowlist, prompts, registry_path)
        if spec.id in pages:
            raise ToolConfigurationError(f"duplicate page id: {spec.id}")
        pages[spec.id] = spec
    return PageRegistry(pages)


def _parse_page(
    raw: Any,
    operations: dict[str, dict[str, Any]],
    allowlist: set[str],
    prompts: Path,
    registry_path: Path,
) -> PageSpec:
    from yak_agent.tools.registry import is_read_only
    from yak_agent.tools.validation import ToolConfigurationError

    if not isinstance(raw, dict):
        raise ToolConfigurationError(f"{registry_path}: each page must be an object")
    page = str(raw.get("id", "")).strip()
    if not _PAGE_ID.fullmatch(page):
        raise ToolConfigurationError(f"{registry_path}: invalid page id {page!r}")
    title = str(raw.get("title", "")).strip()
    if not title:
        raise ToolConfigurationError(f"{registry_path}: page {page!r} needs a title")
    object_types = tuple(str(value) for value in raw.get("object_types") or ())
    if not object_types:
        raise ToolConfigurationError(f"{registry_path}: page {page!r} needs object_types")
    object_id_required = raw.get("object_id_required")
    if not isinstance(object_id_required, bool):
        raise ToolConfigurationError(
            f"{registry_path}: page {page!r} needs boolean object_id_required"
        )
    tabs = tuple(str(value) for value in raw.get("tabs") or ())
    if len(set(tabs)) != len(tabs):
        raise ToolConfigurationError(f"{registry_path}: page {page!r} has duplicate tabs")
    prompt = str(raw.get("prompt", "")).strip()
    if not _PROMPT_NAME.fullmatch(prompt) or not (prompts / f"{prompt}.md").is_file():
        raise ToolConfigurationError(
            f"{registry_path}: page {page!r} prompt file is missing: {prompt}.md"
        )
    tools = tuple(str(value) for value in raw.get("tools") or ())
    if not tools:
        raise ToolConfigurationError(f"{registry_path}: page {page!r} needs tools")
    for tool in tools:
        op = operations.get(tool)
        if op is None or tool not in allowlist:
            raise ToolConfigurationError(
                f"{registry_path}: page {page!r} tool {tool!r} is not allowlisted"
            )
        if not is_read_only(op):
            raise ToolConfigurationError(
                f"{registry_path}: page {page!r} tool {tool!r} is not read-only"
            )
    form = _parse_form(raw.get("form"), page, registry_path, ToolConfigurationError)
    return PageSpec(
        id=page,
        title=title,
        object_types=object_types,
        object_id_required=object_id_required,
        tabs=tabs,
        prompt=prompt,
        tools=tools,
        form=form,
    )


def _parse_form(
    raw: Any,
    page: str,
    registry_path: Path,
    error_type: type[Exception],
) -> FormSpec | None:
    if raw is None:
        return None
    if not isinstance(raw, dict):
        raise error_type(f"{registry_path}: page {page!r} form must be an object")
    form_id = str(raw.get("id", "")).strip()
    if not form_id:
        raise error_type(f"{registry_path}: page {page!r} form needs an id")
    mode = str(raw.get("mode", "")).strip()
    if mode not in ("create", "update"):
        raise error_type(f"{registry_path}: page {page!r} form.mode must be create or update")
    try:
        version = int(raw.get("version", 0))
        max_patch_bytes = int(raw.get("max_patch_bytes", 0))
        max_items = int(raw.get("max_items", 0))
    except (TypeError, ValueError) as ex:
        raise error_type(f"{registry_path}: page {page!r} form numbers are invalid") from ex
    if version < 1 or max_patch_bytes < 1 or max_items < 1:
        raise error_type(f"{registry_path}: page {page!r} form limits must be positive")
    raw_fields = raw.get("fields")
    if not isinstance(raw_fields, dict) or not raw_fields:
        raise error_type(f"{registry_path}: page {page!r} form needs fields")
    fields: list[FormField] = []
    seen_pointers: set[str] = set()
    for pointer, value_type in raw_fields.items():
        pointer = str(pointer)
        value_type = str(value_type)
        if _pointer_segments(pointer) is None:
            raise error_type(
                f"{registry_path}: page {page!r} form field {pointer!r} is not a valid pointer"
            )
        if pointer in seen_pointers:
            raise error_type(f"{registry_path}: page {page!r} duplicate form field {pointer!r}")
        seen_pointers.add(pointer)
        if value_type not in _FIELD_TYPES:
            raise error_type(
                f"{registry_path}: page {page!r} field {pointer!r} has unsupported type {value_type!r}"
            )
        fields.append(FormField(pointer=pointer, value_type=value_type))
    sensitive = tuple(str(value) for value in raw.get("sensitive_paths") or ())
    for path in sensitive:
        if _pointer_segments(path) is None:
            raise error_type(f"{registry_path}: page {page!r} sensitive path must be a pointer")
        if any(_sensitive_conflicts(field.pointer, path) for field in fields):
            raise error_type(
                f"{registry_path}: page {page!r} sensitive path {path!r} overlaps form fields"
            )
    return FormSpec(
        id=form_id,
        mode=mode,
        version=version,
        fields=tuple(fields),
        sensitive_paths=sensitive,
        max_patch_bytes=max_patch_bytes,
        max_items=max_items,
    )


def _sensitive_conflicts(field_pointer: str, sensitive_path: str) -> bool:
    field = _pointer_segments(field_pointer)
    sensitive = _pointer_segments(sensitive_path)
    if field is None or sensitive is None:
        return False
    if len(field) == len(sensitive):
        return all(
            left == "*" or left == right for left, right in zip(field, sensitive, strict=True)
        )
    if len(sensitive) < len(field):
        return all(
            left == "*" or left == right
            for left, right in zip(field[: len(sensitive)], sensitive, strict=True)
        )
    return False


@lru_cache(maxsize=1)
def get_page_registry() -> PageRegistry:
    """Process-wide registry, validated on first use."""
    return load_page_registry()


def context_key(context: PageContext) -> str:
    return "|".join((context.page, context.object_type or "", context.object_id or ""))


def _pointer_segments(path: str) -> tuple[str, ...] | None:
    if not isinstance(path, str) or not path.startswith("/") or path == "/":
        return None
    segments = tuple(path.split("/")[1:])
    return segments if all(segments) else None


def render_page_context(context: PageContext) -> str:
    """Render as escaped JSON so object names cannot close the tag or inject rules."""
    data = json.dumps(
        context.model_dump(by_alias=True, exclude_none=True),
        ensure_ascii=False,
        separators=(",", ":"),
    )
    escaped = (
        data.replace("&", "\\u0026")
        .replace("<", "\\u003c")
        .replace(">", "\\u003e")
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")
    )
    return f'<page-context source="host">\n{escaped}\n</page-context>'


def load_page_prompt(prompt: str, prompt_dir: Path | None = None) -> str:
    path = (prompt_dir or _PROMPT_DIR) / f"{prompt}.md"
    return path.read_text(encoding="utf-8").strip()
