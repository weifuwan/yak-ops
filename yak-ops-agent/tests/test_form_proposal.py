"""Read-only form proposal tool for page forms."""

from __future__ import annotations

import asyncio
import unittest

from agentscope.message import ToolResultState

from yak_agent.page_context import get_page_registry
from yak_agent.tools.proposal_tools import build_proposal_tool


class FormProposalTests(unittest.TestCase):
    def setUp(self) -> None:
        self.page = get_page_registry().require("data-sync.task.editor")
        self.form = self.page.form
        assert self.form is not None
        self.proposals: list[dict] = []
        self.tool = build_proposal_tool(self.page, self.form, self.proposals.append)

    def test_valid_patch_creates_a_proposal_without_submitting(self) -> None:
        chunk = asyncio.run(
            self.tool.call(
                summary="将目标表改为 dst_db.orders",
                patch=[{"path": "/route/0/sink-table", "value": "dst_db.orders"}],
                warnings=["需要确认目标库权限"],
            )
        )

        proposal = chunk.metadata["form_proposal"]
        self.assertEqual(proposal["page"], "data-sync.task.editor")
        self.assertEqual(proposal["patch"][0]["value"], "dst_db.orders")
        self.assertEqual(len(self.proposals), 1)
        self.assertEqual(self.proposals[0]["proposalId"], proposal["proposalId"])

    def test_rejects_sensitive_unknown_and_parent_paths(self) -> None:
        sensitive = asyncio.run(
            self.tool.call(
                summary="bad",
                patch=[{"path": "/source/password", "value": "x"}],
            )
        )
        unknown = asyncio.run(
            self.tool.call(
                summary="bad",
                patch=[{"path": "/sink/notExistField", "value": "x"}],
            )
        )
        parent = asyncio.run(
            self.tool.call(
                summary="bad",
                patch=[{"path": "/sink", "value": {"table": "x"}}],
            )
        )

        self.assertEqual(sensitive.state, ToolResultState.ERROR)
        self.assertEqual(unknown.state, ToolResultState.ERROR)
        self.assertEqual(parent.state, ToolResultState.ERROR)
        self.assertEqual(self.proposals, [])

    def test_rejects_wrong_value_type(self) -> None:
        chunk = asyncio.run(
            self.tool.call(
                summary="bad",
                patch=[{"path": "/pipeline/parallelism", "value": "many"}],
            )
        )

        self.assertEqual(chunk.state, ToolResultState.ERROR)
        self.assertEqual(self.proposals, [])

    def test_accepts_wildcard_array_field(self) -> None:
        chunk = asyncio.run(
            self.tool.call(
                summary="route",
                patch=[{"path": "/route/0/sink-table", "value": "dst_db.orders"}],
            )
        )

        self.assertNotEqual(chunk.state, ToolResultState.ERROR)
        self.assertEqual(len(self.proposals), 1)

    def test_rejects_non_numeric_wildcard_and_duplicate_paths(self) -> None:
        non_numeric = asyncio.run(
            self.tool.call(
                summary="bad",
                patch=[{"path": "/route/foo/sink-table", "value": "dst_db.orders"}],
            )
        )
        duplicate = asyncio.run(
            self.tool.call(
                summary="bad",
                patch=[
                    {"path": "/sink/type", "value": "jdbc"},
                    {"path": "/sink/type", "value": "doris"},
                ],
            )
        )

        self.assertEqual(non_numeric.state, ToolResultState.ERROR)
        self.assertEqual(duplicate.state, ToolResultState.ERROR)
        self.assertEqual(self.proposals, [])

    def test_rejects_too_large_patch(self) -> None:
        chunk = asyncio.run(
            self.tool.call(
                summary="large",
                patch=[{"path": "/sink/type", "value": "x" * (self.form.max_patch_bytes + 1)}],
            )
        )

        self.assertEqual(chunk.state, ToolResultState.ERROR)
        self.assertEqual(self.proposals, [])


if __name__ == "__main__":
    unittest.main()
