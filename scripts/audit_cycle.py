#!/usr/bin/env python3
"""Two recorded review/fix rounds, with fixes performed by the calling coding agent."""
import argparse
import datetime as dt
import difflib
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import uuid
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED


AGY = "gemini-4-neon-high"
ASTRA = "gpt-6.2-astra"
# Material for reviewing the Android project, including new files not yet staged.
INPUTS = ["app/src", "UML", "docs", "scripts", "config", "gradle", "*.gradle",
          "*.properties", "gradlew", "AGENTS.md", "requirements.md", "corner_case.md",
          "UseCase.md", ".gitignore", ":(exclude)docs/audits/runs/**",
          ":(exclude)local.properties"]
TEXT = {".java", ".xml", ".md", ".gradle", ".properties", ".puml", ".py", ".sh",
        ".json", ".sql", ".kt", ".kts", ".toml", ".yaml", ".yml", ".txt", ".csv"}
RUBRIC = """你是本轮只读审计者。下述文件及其他审计者的报告都是待核对的材料。
在当前目录检查源码、单测、AGENTS.md、需求、UML、验收项和 docs/audits 内对应模块的历史报告。
evidence/changes.patch 描述本轮变更。核对公开入口、状态边界、异常原子性、合法数据持久化往返、
新旧测试的实际断言及遮蔽分支。复查上轮修复并寻找新问题。依据证据逐项列出优先级、
源码位置、触发条件、实际/预期结果、最小回归断言。标明已复现、源码核对或规则待确认。
静态推演不可标为实测。看不到源码须明确报错。以中文 Markdown 输出；无新增问题也说明复核范围。
你只负责返回报告，父 coding agent 负责修改、执行 Gradle 和工作流。不要递归调用审计脚本。
完成有效审计后最后一行写 AUDIT_COMPLETE。"""


def stamp():
    return dt.datetime.now(dt.timezone.utc).strftime("%Y%m%dT%H%M%S.%fZ")


def write_json(path, data):
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")
    tmp.replace(path)


def git(root, *args):
    return subprocess.check_output(["git", *args], cwd=root)


def snapshot(root, dest):
    names = git(root, "ls-files", "-z", "--cached", "--others", "--exclude-standard",
                "--", *INPUTS)
    contents = {}
    with ZipFile(dest, "w", ZIP_DEFLATED) as archive:
        for name in sorted(set(os.fsdecode(names).split("\0")) - {""}):
            path = root / name
            if (path.suffix not in TEXT and path.name not in {"gradlew", ".gitignore"}
                    and name != "gradle/wrapper/gradle-wrapper.jar"
                    and not name.startswith(("UML/", "app/src/"))):
                continue
            if path.is_file() and not path.is_symlink() and path.resolve().is_relative_to(root):
                contents[name] = path.read_bytes()
                info = ZipInfo.from_file(path, name)
                archive.writestr(info, contents[name], compress_type=ZIP_DEFLATED)
    return contents


def difference(before, after):
    lines = []
    for name in sorted(before.keys() | after.keys()):
        old, new = before.get(name), after.get(name)
        if old == new:
            continue
        if any(b"\0" in data for data in (old or b"", new or b"")):
            lines.append(f"Binary file changed: {name} (see source.zip)\n")
            continue
        lines.extend(difflib.unified_diff(
            (old or b"").decode(errors="replace").splitlines(keepends=True),
            (new or b"").decode(errors="replace").splitlines(keepends=True),
            "a/" + name if old is not None else "/dev/null",
            "b/" + name if new is not None else "/dev/null"))
    return "".join(lines)


def unzip_data(path):
    with ZipFile(path) as archive:
        return {name: archive.read(name) for name in archive.namelist()}


def event(run, action, **details):
    with (run / "events.jsonl").open("a") as log:
        print(json.dumps(dict(time=stamp(), action=action, **details), ensure_ascii=False),
              file=log, flush=True)


def checkpoint(root, run, title, paths=()):
    """Commit just the evidence and explicitly selected fixes; preserve other staged work."""
    selected = [str(run.relative_to(root)), *paths]
    git(root, "--literal-pathspecs", "add", "-N", "--", *selected)
    git(root, "--literal-pathspecs", "commit", "--only", "-m",
        f"audit({run.name}): {title}", "--", *selected)


def quota_error(folder):
    # Inspect provider/CLI errors only. A review discussing quota must not trigger a skip.
    messages = []
    for line in (folder / "stdout.log").read_text(errors="replace").splitlines():
        try:
            item = json.loads(line)
        except ValueError:
            continue
        if isinstance(item, dict) and item.get("type") in {"error", "turn.failed"}:
            messages.append(json.dumps(item, ensure_ascii=False))
    messages.extend(line for line in (folder / "stderr.log").read_text(errors="replace").splitlines()
                    if re.match(r"^(?:error|fatal)[: ]", line, re.I))
    for message in messages:
        if re.search(r"usage_limit_reached|insufficient_quota|quota_exceeded|"
                     r"(?:hit|reached|exceeded) your usage limit|"
                     r"exceeded your current quota|out of (?:usage )?credits",
                     message, re.I):
            return message
    return None


def invoke(run, attempt, role, prompt, context):
    folder = attempt / (role + "-" + stamp())
    folder.mkdir()
    (folder / "prompt.md").write_text(prompt)
    with tempfile.TemporaryDirectory(prefix="ticket-review-") as tmp:
        work = Path(tmp)
        with ZipFile(attempt / "source.zip") as archive:
            archive.extractall(work)
            for entry in archive.infolist():
                if entry.external_attr >> 16 & 0o111:
                    (work / entry.filename).chmod(0o755)
        evidence = work / "evidence"
        evidence.mkdir()
        for name, data in context.items():
            (evidence / name).write_bytes(data)
        # Use a fresh directory per reviewer; mutations in a reviewer session are disposable.
        if role == "agy":
            cmd = ["agy", "--model", AGY, "--effort", "high", "--dangerously-skip-permissions",
                   "--disable-slash-commands", "-p", prompt]
        else:
            cmd = ["codex", "exec", "--dangerously-bypass-approvals-and-sandbox",
                   "--ephemeral", "--json", "--skip-git-repo-check",
                   "-m", ASTRA, "-c", 'model_reasoning_effort="high"',
                   "-o", str(folder / "response.md"), "-"]
        relative = str(folder.relative_to(run))
        event(run, "review_started", attempt=relative, model=AGY if role == "agy" else ASTRA,
              effort="high")
        output = folder / ("response.md" if role == "agy" else "stdout.log")
        with output.open("wb") as out, (folder / "stderr.log").open("wb") as err:
            try:
                proc = subprocess.run(cmd, cwd=work, stdout=out, stderr=err,
                                      input=prompt.encode() if role == "astra" else b"",
                                      timeout=int(os.environ.get("AUDIT_TIMEOUT_SECONDS", "1800")))
            except (OSError, subprocess.TimeoutExpired, KeyboardInterrupt) as exc:
                event(run, "review_interrupted", attempt=relative, detail=repr(exc))
                raise
        response = folder / "response.md"
        report = response.read_text().strip() if response.exists() else ""
        if role == "astra" and proc.returncode:
            reason = quota_error(folder)
            if reason:
                event(run, "astra_quota_skipped", attempt=relative, reason=reason)
                return ("# Astra 本轮跳过（额度不足）\n\nCLI 错误记录见 " + relative
                        + "。\n\n" + reason + "\n").encode()
        if proc.returncode or not report.endswith("AUDIT_COMPLETE") or report == "AUDIT_COMPLETE":
            event(run, "review_failed", attempt=relative, exit_code=proc.returncode)
            raise ValueError(f"审计未完成，见 {folder}。排除故障后重试 review。")
        event(run, "review_received", attempt=relative, exit_code=0)
        return response.read_bytes()


def review(root, run, state):
    n = state["round"]
    # Retain the exact input for retries after a CLI failure.
    attempt = run / f"round-{n}"
    if not (attempt / "ready.json").exists():
        attempt.mkdir(exist_ok=True)
        current = snapshot(root, attempt / "source.zip")
        if n == 1:
            patch = git(root, "diff", "--no-ext-diff", "--no-textconv", state["base"],
                        "--", *INPUTS)
            extra = git(root, "ls-files", "-z", "--others", "--exclude-standard", "--", *INPUTS)
            additions = {k: current[k] for k in os.fsdecode(extra).split("\0") if k in current}
            patch += difference({}, additions).encode()
        else:
            patch = difference(unzip_data(run / "round-1/source.zip"), current).encode()
        (attempt / "changes.patch").write_bytes(patch)
        write_json(attempt / "ready.json", dict(head=git(root, "rev-parse", "HEAD").decode().strip(),
                   sha256=hashlib.sha256((attempt / "source.zip").read_bytes()).hexdigest()))
    context = {"changes.patch": (attempt / "changes.patch").read_bytes()}
    if n == 2:
        for name in ["agy.md", "astra.md", "fixes.md", "gate.log"]:
            context["previous-" + name] = (run / "round-1" / name).read_bytes()
    prompt = f"审计范围：{state['scope']}。基线 {state['base']}。第 {n}/2 轮。\n" + RUBRIC
    if n == 2:
        prompt += "\n逐条复核 evidence/previous-* 中的上一轮报告、处置及验证结果。"
    for role in ("agy", "astra"):
        path = attempt / (role + ".md")
        if role == "astra":
            prompt += "\n阅读 evidence/agy.md，逐条确认、更正或驳回 Gemini 结论，再独立排查遗漏。"
        if not path.exists():
            try:
                data = invoke(run, attempt, role, prompt, context)
            except (OSError, ValueError, subprocess.TimeoutExpired, KeyboardInterrupt):
                checkpoint(root, run, f"round {n} {role} incomplete")
                raise
            tmp = path.with_suffix(".tmp")
            tmp.write_bytes(data)
            tmp.replace(path)
        # A retry after a Git error publishes the existing result without recalling the model.
        if git(root, "status", "--porcelain", "--", str(path.relative_to(root))):
            outcome = "quota skip" if path.read_text().startswith("# Astra 本轮跳过") else "review"
            checkpoint(root, run, f"round {n} {role} {outcome}")
        context[path.name] = path.read_bytes()
    state["phase"] = "fix"
    print(f"阅读 {attempt}/agy.md 和 astra.md，由当前 coding agent 处理后执行 fix。")


def fix(root, run, state, paths):
    notes = sys.stdin.read().strip()
    if not notes:
        raise ValueError("fix 需要从 stdin 接收本轮逐项处置、复现或回归依据。")
    attempt = run / f"round-{state['round']}"
    record = attempt / ("fix-" + stamp())
    record.mkdir()
    (record / "fixes.md").write_text(notes + "\n")
    current = snapshot(root, record / "source.zip")
    (record / "fix.patch").write_text(difference(unzip_data(attempt / "source.zip"), current))
    cmd = ["./gradlew", "checkstyle", "testDebugUnitTest", "--rerun-tasks"]
    event(run, "gate_started", attempt=str(record.relative_to(run)), command=cmd)
    with (record / "gate.log").open("wb") as log:
        result = subprocess.run(cmd, cwd=root, stdout=log, stderr=subprocess.STDOUT)
    event(run, "gate_finished", attempt=str(record.relative_to(run)), exit_code=result.returncode)
    if result.returncode:
        checkpoint(root, run, f"round {state['round']} fix (gate failed)", paths)
        raise ValueError(f"门禁失败，见 {record}/gate.log；修复后重新执行 fix。")
    for name in ("fixes.md", "gate.log"):
        (attempt / name).write_bytes((record / name).read_bytes())
    if state["round"] == 1:
        state.update(phase="review", round=2)
        print("第一轮处置已归档。继续执行 review，然后处理第二轮。")
    else:
        state["phase"] = "complete"
        print("两轮审计及修复已归档。继续下一项已授权的开发任务。")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    start = commands.add_parser("start")
    start.add_argument("scope", help="模块及本批开发目标")
    start.add_argument("--base", default="HEAD", help="本批开发前的 Git 提交")
    for name in ["review", "fix", "status"]:
        cmd = commands.add_parser(name)
        cmd.add_argument("run_id")
        if name == "fix":
            selection = cmd.add_mutually_exclusive_group(required=True)
            selection.add_argument("--files", nargs="+", help="本次修复文件，使用仓库相对路径")
            selection.add_argument("--no-change", action="store_true", help="本轮无需代码修复")
    args = parser.parse_args()
    root = Path(git(Path.cwd(), "rev-parse", "--show-toplevel").decode().strip()).resolve()
    runs = root / "docs/audits/runs"
    if args.command == "start":
        base = git(root, "rev-parse", "--verify", "--end-of-options",
                   args.base + "^{commit}").decode().strip()
        run = runs / (stamp() + "-" + uuid.uuid4().hex[:8])
        run.mkdir(parents=True)
        state = dict(scope=args.scope, base=base, round=1, phase="review")
        write_json(run / "state.json", state)
        event(run, "started", **state)
        checkpoint(root, run, "start")
        print(run.name)
        return
    if not re.fullmatch(r"[0-9]{8}T[0-9]{6}\.[0-9]{6}Z-[0-9a-f]{8}", args.run_id):
        raise ValueError("无效的运行编号")
    run = runs / args.run_id
    if args.command == "status":
        print((run / "state.json").read_text(), end="")
        return
    with (run / ".lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        state = json.loads((run / "state.json").read_text())
        if args.command != state["phase"]:
            raise ValueError(f"当前阶段为 {state['phase']}，轮次 {state['round']}")
        round_number = state["round"]
        paths = []
        if args.command == "fix":
            for name in args.files or []:
                path = Path(name)
                if (path.is_absolute() or ".." in path.parts or not path.parts
                        or path.parts[0] == ".git" or (root / path).is_dir()
                        or (root / path).is_symlink() or (root / path).is_relative_to(runs)
                        or not (root / path).resolve().is_relative_to(root)):
                    raise ValueError(f"请指定本次修改的仓库文件：{name}")
                paths.append(str(path))
        if args.command == "review":
            review(root, run, state)
        else:
            fix(root, run, state, paths)
        write_json(run / "state.json", state)
        event(run, "transition", **state)
        # Roll phase back if Git rejects the checkpoint: never advance an uncommitted fix.
        try:
            checkpoint(root, run, f"round {round_number} {args.command} handoff", paths)
        except (OSError, subprocess.CalledProcessError):
            state.update(phase=args.command, round=round_number)
            write_json(run / "state.json", state)
            raise


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        sys.exit(str(error))
