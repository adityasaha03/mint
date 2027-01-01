"""Validate G8 GitHub Actions workflow security, pinning, and shell scripts locally."""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
WORKFLOW = ROOT / ".github" / "workflows" / "mint-ci.yml"
SCRIPTS = [
    ROOT / "tools" / "ci" / "g8" / "build-verify-apks.sh",
    ROOT / "tools" / "ci" / "g8" / "run-probes.sh",
]


def main() -> None:
    text = WORKFLOW.read_text(encoding="utf-8")

    # 1. Required triggers and security boundaries
    assert "pull_request:" in text, "Missing pull_request trigger"
    assert "push:" in text, "Missing push trigger"
    assert "workflow_dispatch:" in text, "Missing workflow_dispatch trigger"
    assert "pull_request_target" not in text, "pull_request_target is forbidden"
    assert re.search(r"(?m)^permissions:\s*\n\s+contents:\s*read\s*$", text), (
        "Top-level permissions must be contents: read"
    )
    assert "concurrency:" in text and "cancel-in-progress:" in text, (
        "Missing concurrency cancellation configuration"
    )

    # 2. Every uses: action must be pinned to a 40-char lowercase hex commit SHA
    uses = re.findall(r"^\s*uses:\s*([^\s#]+)", text, flags=re.M)
    assert uses, "Expected pinned third-party actions"
    pin_re = re.compile(r"^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+@[0-9a-f]{40}$")
    for action in uses:
        assert pin_re.match(action), f"Action is not pinned to an immutable 40-hex SHA: {action}"

    # 3. Required jobs, timeouts, and APK artifact gating
    for job in ("desktop-and-jvm:", "android-debug-pair:", "linux-probes:"):
        assert job in text, f"Missing expected job {job}"
    timeouts = re.findall(r"timeout-minutes:\s*(\d+)", text)
    assert len(timeouts) >= 3, f"Expected timeout-minutes on all 3 jobs, found {timeouts}"
    assert "probes/verify_apks.py" in text or "build-verify-apks.sh" in text
    assert "github.event_name == 'push' || github.event_name == 'workflow_dispatch'" in text, (
        "Debug APK artifact upload must be restricted to trusted push/manual runs"
    )

    # 4. Never cache signing keys or trust stores
    assert "debug.keystore" not in text, "Workflow must not cache debug.keystore"
    assert "MINT_KEYSTORE" not in text, "Workflow must not reference private release signing secrets"

    # 5. Optional PyYAML parse if installed
    try:
        import yaml  # type: ignore

        parsed = yaml.safe_load(text)
        assert isinstance(parsed, dict) and "jobs" in parsed
        assert set(parsed["jobs"].keys()) == {
            "desktop-and-jvm",
            "android-debug-pair",
            "linux-probes",
        }
        print("PASS PyYAML parsed workflow cleanly with 3 jobs")
    except ImportError:
        print("INFO PyYAML not installed; verified workflow structure with regex checks")

    # 6. Bash syntax check if bash is available
    git_bash = Path(r"C:\Program Files\Git\usr\bin\bash.exe")
    bash_bin = str(git_bash) if git_bash.is_file() else "bash"
    for script in SCRIPTS:
        assert script.is_file(), f"Missing script {script}"
        content = script.read_text(encoding="utf-8")
        assert "\r\n" not in content, f"Shell script must use LF line endings: {script}"
        assert "set -euo pipefail" in content, f"Missing strict mode in {script}"
        try:
            rel = script.relative_to(ROOT).as_posix()
            subprocess.run([bash_bin, "-n", rel], cwd=ROOT, check=True, capture_output=True, text=True)
            print(f"PASS bash -n {rel}")
        except FileNotFoundError:
            print(f"INFO bash unavailable; skipped bash -n for {script.relative_to(ROOT)}")

    print(
        f"PASS validate_workflow: {len(uses)} pinned 40-hex actions, 3 jobs with timeouts, "
        "least-privilege permissions, concurrency cancel, trusted-only APK upload"
    )


if __name__ == "__main__":
    main()
