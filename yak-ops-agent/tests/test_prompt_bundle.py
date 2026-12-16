"""File-based system prompt bundle: layout, composition and validation."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from yak_agent.agent.prompt import (
    DEFAULT_PROMPT_DIR,
    compose_system_prompt,
    validate_prompt_bundle,
)
from yak_agent.tools.registry import load_operations


def _registry_domains() -> list[str]:
    return sorted({op.get("domain") for op in load_operations() if op.get("domain")})


class PromptBundleTests(unittest.TestCase):
    def test_registry_domains_have_fragments(self) -> None:
        validate_prompt_bundle(DEFAULT_PROMPT_DIR, _registry_domains())
        for domain in _registry_domains():
            with self.subTest(domain=domain):
                self.assertTrue((DEFAULT_PROMPT_DIR / "domains" / f"{domain}.md").is_file())

    def test_core_is_platform_level(self) -> None:
        core = (DEFAULT_PROMPT_DIR / "AGENT.md").read_text(encoding="utf-8")

        self.assertIn("平台智能助手", core)
        self.assertIn("Data Ops 平台智能助手", core)
        self.assertIn("平台能力地图", core)
        self.assertIn("自我介绍", core)
        self.assertIn("能力边界", core)
        self.assertNotIn("数据同步助手", core)

    def test_core_hides_tool_details_from_answer(self) -> None:
        core = (DEFAULT_PROMPT_DIR / "AGENT.md").read_text(encoding="utf-8")

        self.assertIn("## 回答规范", core)
        self.assertIn("内部工具名", core)
        self.assertIn("技能名称", core)
        self.assertIn("过程面板", core)

    def test_answer_rules_allow_requested_technical_content(self) -> None:
        core = (DEFAULT_PROMPT_DIR / "AGENT.md").read_text(encoding="utf-8")

        self.assertIn("除用户明确要求展示实现细节外", core)
        self.assertIn("SQL、YAML/JSON 配置", core)
        self.assertIn("接口参数", core)
        self.assertIn("校验结果", core)

    def test_answer_rules_constrain_domains_and_skills(self) -> None:
        core = (DEFAULT_PROMPT_DIR / "AGENT.md").read_text(encoding="utf-8")

        self.assertIn("本规范约束所有领域说明和技能的最终输出", core)
        self.assertIn("不得覆盖或放宽本规范", core)

    def test_answer_rules_survive_domain_composition(self) -> None:
        prompt = compose_system_prompt(["data-sync"])

        self.assertIn("## 回答规范", prompt)
        self.assertIn("除用户明确要求展示实现细节外", prompt)
        self.assertIn("本规范约束所有领域说明和技能的最终输出", prompt)
        self.assertEqual(prompt.count("本规范约束所有领域说明和技能的最终输出"), 1)

    def test_answer_rules_survive_multiple_domains_and_sections(self) -> None:
        prompt = compose_system_prompt(
            ["data-sync", "datasource"],
            include_ptc=True,
            include_workspace=True,
        )

        self.assertIn("## 回答规范", prompt)
        self.assertIn("本规范约束所有领域说明和技能的最终输出", prompt)
        self.assertIn("SQL、YAML/JSON 配置", prompt)
        self.assertLess(prompt.index("## 回答规范"), prompt.index("# 数据同步领域"))

    def test_page_prompts_keep_global_answer_rules(self) -> None:
        for path in sorted((DEFAULT_PROMPT_DIR / "pages").glob("*.md")):
            with self.subTest(page=path.name):
                prompt = compose_system_prompt([], page_prompt=path.read_text(encoding="utf-8"))
                self.assertIn("## 回答规范", prompt)
                self.assertIn("本规范约束所有领域说明和技能的最终输出", prompt)
                self.assertNotIn("证据：工具", prompt)

    def test_composition_follows_active_domains(self) -> None:
        data_sync_only = compose_system_prompt(["data-sync"])

        self.assertIn("data-sync-create", data_sync_only)
        self.assertIn("data-sync-troubleshooting", data_sync_only)
        self.assertNotIn("数据源目录领域", data_sync_only)

        with_datasource = compose_system_prompt(["data-sync", "datasource"])
        self.assertIn("数据源目录领域", with_datasource)

    def test_optional_sections_are_toggled(self) -> None:
        base = compose_system_prompt(["data-sync"])
        self.assertNotIn("run_analysis_script", base)
        self.assertNotIn("read_workspace_file", base)

        full = compose_system_prompt(
            ["data-sync"],
            include_ptc=True,
            include_workspace=True,
        )
        self.assertIn("run_analysis_script", full)
        self.assertIn("read_workspace_file", full)

    def test_profile_block_is_appended_last(self) -> None:
        block = "## 工作区记忆（用户显式指定，优先于默认角色描述）\n\n- 助手称呼：狗蛋"

        with_profile = compose_system_prompt(["data-sync"], profile=block)
        without = compose_system_prompt(["data-sync"])

        self.assertTrue(with_profile.endswith(block))
        self.assertNotIn("## 工作区记忆", without)

    def test_missing_core_prompt_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(FileNotFoundError):
                compose_system_prompt([], prompt_dir=Path(tmp))

    def test_missing_domain_fragment_fails_closed(self) -> None:
        with self.assertRaises(FileNotFoundError):
            compose_system_prompt(["unknown-domain"])


if __name__ == "__main__":
    unittest.main()
