"""Decide whether verified Dependabot metadata is eligible for auto-merge."""

from __future__ import annotations

import json
import os
from pathlib import Path
from typing import Any


ALLOWED_UPDATE_TYPES = {
    "version-update:semver-minor",
    "version-update:semver-patch",
}
SECURITY_GROUPS = {"gradle-security", "actions-security"}


def evaluate_update_policy(
    dependencies_json: str,
    dependency_group: str,
) -> dict[str, str]:
    """Fail closed unless every dependency is a supported patch or minor update."""
    try:
        dependencies: Any = json.loads(dependencies_json)
    except (TypeError, json.JSONDecodeError):
        return {
            "eligible": "false",
            "category": "unknown",
            "reason": "Dependabot metadata is missing or invalid. Manual review is required.",
        }

    if not isinstance(dependencies, list) or not dependencies:
        return {
            "eligible": "false",
            "category": "unknown",
            "reason": "Dependabot metadata has no dependency updates. Manual review is required.",
        }

    update_types = [
        dependency.get("updateType") if isinstance(dependency, dict) else None
        for dependency in dependencies
    ]
    if any(update_type == "version-update:semver-major" for update_type in update_types):
        category = "security" if dependency_group in SECURITY_GROUPS else "version"
        return {
            "eligible": "false",
            "category": category,
            "reason": f"Major {category} updates require manual review.",
        }

    if all(update_type in ALLOWED_UPDATE_TYPES for update_type in update_types):
        category = "security" if dependency_group in SECURITY_GROUPS else "version"
        return {
            "eligible": "true",
            "category": category,
            "reason": "",
        }

    return {
        "eligible": "false",
        "category": "unknown",
        "reason": "Dependabot metadata contains an unsupported update type. Manual review is required.",
    }


def main() -> None:
    decision = evaluate_update_policy(
        os.environ.get("DEPENDENCIES_JSON", ""),
        os.environ.get("DEPENDENCY_GROUP", ""),
    )
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
        for name, value in decision.items():
            output.write(f"{name}={value}\n")


if __name__ == "__main__":
    main()
