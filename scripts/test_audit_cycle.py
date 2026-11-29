"""Exercise the two-round protocol (including Astra quota fallback self-review) in a temp Git repo."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

WORKFLOW = Path(__file__).with_name("audit_cycle.py").resolve()


class AuditCycleTest(unittest.TestCase):
    def test_quota_self_review_retry_and_scoped_commits(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            env = dict(os.environ, PATH=f"{root}/bin:{os.environ['PATH']}")
            (root / "bin").mkdir()
            (root / "scripts").mkdir()
            (root / ".agents/skills/audit-ticketing-module").mkdir(parents=True)
            (root / ".agents/skills/audit-ticketing-module/SKILL.md").write_text("# Skill\n")
            (root / "local.properties").write_text("sdk.dir=/mock/sdk\n")
            source = root / "scripts/test.py"
            source.write_text("before\n")
            (root / "other").write_text("unchanged\n")

            def executable(path, content):
                path.write_text(content)
                path.chmod(0o755)

            executable(root / "gradlew", "#!/bin/sh\ntest ! -f fail-gate\n")
            executable(root / "bin/agy", """#!/bin/sh
test -f evidence/changes.patch || exit 2
test -f .agents/skills/audit-ticketing-module/SKILL.md || exit 3
test -f local.properties || exit 4
test -x gradlew || exit 5
printf 'Gemini finding\\nAUDIT_COMPLETE\\n'
""")
            executable(root / "bin/codex", """#!/usr/bin/env python3
import json, os, pathlib, sys
assert "Gemini finding" in pathlib.Path("evidence/agy.md").read_text()
assert pathlib.Path("local.properties").is_file()
reason = os.environ.get("CLI_ERROR")
if reason == "429":
    print(json.dumps({"type": "turn.failed", "error": {"message": "429 Too Many Requests"}}))
    sys.exit(1)
if reason == "quota":
    print(json.dumps({
        "type": "task_complete",
        "error": {
            "message": "You’ve hit your usage limit.",
            "codex_error_info": "usage_limit_exceeded",
        },
    }))
    sys.exit(1)
assert "额度不足" in pathlib.Path("evidence/previous-astra.md").read_text()
assert "Self fallback finding" in pathlib.Path("evidence/previous-self-review.md").read_text()
assert pathlib.Path("evidence/previous-fixes.md").is_file()
pathlib.Path(sys.argv[sys.argv.index("-o") + 1]).write_text("verified\\nAUDIT_COMPLETE\\n")
""")

            def call(*args, input=None, check=True):
                return subprocess.run(args, cwd=root, env=env, input=input, text=True,
                                      capture_output=True, check=check)

            def workflow(*args, **kwargs):
                return call(sys.executable, str(WORKFLOW), *args, **kwargs)

            call("git", "init", "-q")
            call("git", "config", "user.name", "Tester")
            call("git", "config", "user.email", "test@example.invalid")
            call("git", "add", ".agents", "scripts", "gradlew", "other")
            call("git", "commit", "-qm", "fixture")
            (root / "other").write_text("user staged change\n")
            call("git", "add", "other")

            run_id = workflow("start", "sample").stdout.strip()
            run = root / "docs/audits/runs" / run_id

            # Transient 429 must fail rather than skip.
            env["CLI_ERROR"] = "429"
            self.assertNotEqual(workflow("review", run_id, check=False).returncode, 0)

            # Quota exhaustion skips Astra and requires coding-agent self-review before fix.
            env["CLI_ERROR"] = "quota"
            workflow("review", run_id)
            self.assertEqual(len(list((run / "round-1").glob("agy-*"))), 1)
            self.assertIn("额度不足", (run / "round-1/astra.md").read_text())
            self.assertEqual(json.loads(workflow("status", run_id).stdout)["phase"], "self-review")

            # Cannot jump directly to fix before self-review, nor submit incomplete self-review.
            self.assertNotEqual(
                workflow("fix", run_id, "--no-change", input="premature", check=False).returncode,
                0)
            self.assertNotEqual(
                workflow("self-review", run_id, input="missing marker", check=False).returncode,
                0)
            workflow("self-review", run_id, input="Self fallback finding\nAUDIT_COMPLETE\n")
            self.assertEqual(json.loads(workflow("status", run_id).stdout)["phase"], "fix")

            # Gate failure records checkpoint and stays in fix until gate passes.
            source.write_text("fixed\n")
            (root / "fail-gate").touch()
            args = ["fix", run_id, "--files", "scripts/test.py"]
            self.assertNotEqual(workflow(*args, input="first fix", check=False).returncode, 0)
            (root / "fail-gate").unlink()
            workflow(*args, input="gate recovered")

            # Round 2 runs with Astra recovered and verifies previous-self-review.md is exposed.
            del env["CLI_ERROR"]
            workflow("review", run_id)
            workflow("fix", run_id, "--no-change", input="no remaining findings")

            self.assertEqual(json.loads(workflow("status", run_id).stdout)["phase"], "complete")
            self.assertEqual(call("git", "show", "HEAD:scripts/test.py").stdout, "fixed\n")
            self.assertEqual(call("git", "diff", "--cached", "--name-only").stdout.strip(), "other")
            history = call("git", "log", "--format=%s").stdout
            for label in ["astra incomplete", "astra quota skip", "round 1 self-review",
                          "fix (gate failed)", "round 2 astra review", "round 2 fix handoff"]:
                self.assertIn(label, history)


if __name__ == "__main__":
    unittest.main()
