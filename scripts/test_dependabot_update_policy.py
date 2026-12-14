"""Tests for the Dependabot auto-merge decision policy."""

from __future__ import annotations

import json
import unittest

from dependabot_update_policy import evaluate_update_policy


def metadata(*update_types: str) -> str:
    return json.dumps([{"updateType": update_type} for update_type in update_types])


class DependabotUpdatePolicyTests(unittest.TestCase):
    def test_patch_and_minor_updates_are_eligible(self) -> None:
        for update_type in (
            "version-update:semver-patch",
            "version-update:semver-minor",
        ):
            with self.subTest(update_type=update_type):
                decision = evaluate_update_policy(metadata(update_type), "")
                self.assertEqual("true", decision["eligible"])
                self.assertEqual("version", decision["category"])

    def test_security_patch_and_minor_updates_are_eligible(self) -> None:
        for update_type in (
            "version-update:semver-patch",
            "version-update:semver-minor",
        ):
            for group in ("gradle-security", "actions-security"):
                with self.subTest(update_type=update_type, group=group):
                    decision = evaluate_update_policy(metadata(update_type), group)
                    self.assertEqual("true", decision["eligible"])
                    self.assertEqual("security", decision["category"])

    def test_major_security_and_regular_updates_require_manual_review(self) -> None:
        for group in ("", "gradle-security", "actions-security"):
            with self.subTest(group=group):
                decision = evaluate_update_policy(
                    metadata("version-update:semver-major"), group
                )
                self.assertEqual("false", decision["eligible"])
                self.assertIn("manual review", decision["reason"])

    def test_mixed_group_containing_major_requires_manual_review(self) -> None:
        decision = evaluate_update_policy(
            metadata(
                "version-update:semver-minor",
                "version-update:semver-major",
            ),
            "gradle-security",
        )
        self.assertEqual("false", decision["eligible"])
        self.assertEqual("security", decision["category"])

    def test_unknown_or_invalid_metadata_requires_manual_review(self) -> None:
        for dependencies in (
            "",
            "not-json",
            "{}",
            "[]",
            '[{"updateType":"version-update:semver-pre"}]',
            '[{"name":"missing update type"}]',
            '[null]',
        ):
            with self.subTest(dependencies=dependencies):
                decision = evaluate_update_policy(dependencies, "")
                self.assertEqual("false", decision["eligible"])
                self.assertIn("manual review", decision["reason"].lower())


if __name__ == "__main__":
    unittest.main()
