#!/usr/bin/env python3
"""Two-round post-development issue review and concise fix cycle with Git checkpoints."""
import argparse
import datetime as dt
import difflib
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import uuid
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED


AGY = "gemini-4-neon-high"
ASTRA = "gpt-6.2-astra"
SKILL_PATH = ".agents/skills/audit-ticketing-module/SKILL.md"
QUOTA_SKIP_HEADER = "# Astra 本轮跳过（额度不足）"
# Material for reviewing the Android project, including skills, CI, and unstaged files.
INPUTS = [".agents", ".github", "app/src", "UML", "docs", "scripts", "config", "gradle",
          "*.gradle", "*.properties", "gradlew", "AGENTS.md", "requirements.md",
          "corner_case.md", "UseCase.md", ".gitignore", ":(exclude)docs/audits/runs/**",
          ":(exclude)local.properties"]
TEXT = {".java", ".xml", ".md", ".gradle", ".properties", ".puml", ".py", ".sh",
        ".json", ".sql", ".kt", ".kts", ".toml", ".yaml", ".yml", ".txt", ".csv"}
RUBRIC = f"""你是本轮只读审计者（项目 M1~M7 已全部开发完毕，当前为“精简修改 -> 双 Agent 审核仍存在的问题 -> 再精简修改”两轮收口流程）。
请先阅读 `{SKILL_PATH}` 与根目录 `AGENTS.md`，严格执行审计六步法：
1. 记录提交基线，核对 `evidence/changes.patch` 是否彻底解决目标问题且保持代码精简紧凑；
2. 对照 `docs/audits/` 历史报告及 `evidence/` 内前序报告逐条复验，并排查全仓仍存留的缺陷（含前后端/草稿保存与提审校验一致性、表单无损回显防时间截断与防空值被默认值覆盖、可见字段标签、业务时钟自动同步到期清理、退票明细与审计留痕明示）；
3. 穷举同一业务不变式的所有公开入口（构造器、工厂、状态流转、rehydrate）；
4. 验证失败后的对象状态原子性（异常 + 原字段未变）及合法状态持久化往返恢复；
5. 对比新旧测试实际执行的断言，排查测试遮蔽（每个反例仅引入一个非法条件）与断言退化；
6. 严格区分 `已复现`、`源码核对`、`规则待确认` 三类证据（静态推演严禁标为已复现/实测；未敲定的业务口径标为规则待确认），修复建议须保持最小精简改动。
看不到源码须明确报错。以中文 Markdown 输出；无新增问题也须列出已核对范围。
你只负责返回报告，父 coding agent 负责修改、执行门禁和推进工作流。不要递归调用 `scripts/audit_cycle.py`。
完成有效审计后最后一行单独写 AUDIT_COMPLETE。"""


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
                    and not name.startswith((".agents/", ".github/", "UML/", "app/src/"))):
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
    """Inspect provider/CLI error events only; review prose discussing quota never triggers skip."""
    messages = []
    for line in (folder / "stdout.log").read_text(errors="replace").splitlines():
        try:
            item = json.loads(line)
        except ValueError:
            continue
        if isinstance(item, dict) and (
                item.get("type") in {"error", "turn.failed"} or item.get("error")):
            messages.append(json.dumps(item, ensure_ascii=False))
    messages.extend(line for line in (folder / "stderr.log").read_text(errors="replace").splitlines()
                    if re.match(r"^(?:error|fatal)[: ]", line, re.I))
    for message in messages:
        if re.search(r"usage_limit_reached|usage_limit_exceeded|insufficient_quota|quota_exceeded|"
                     r"(?:hit|reached|exceeded) your usage limit|"
                     r"exceeded your current quota|out of (?:usage )?credits",
                     message, re.I):
            return message
    return None


def validate_completed_report(report):
    lines = [line.strip() for line in report.strip().splitlines() if line.strip()]
    return len(lines) >= 2 and lines[-1] == "AUDIT_COMPLETE"


def invoke(root, run, attempt, role, prompt, context):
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
        local_props = root / "local.properties"
        if local_props.is_file() and not local_props.is_symlink():
            shutil.copyfile(local_props, work / "local.properties")
        evidence = work / "evidence"
        evidence.mkdir()
        for name, data in context.items():
            (evidence / name).write_bytes(data)
        # Non-interactive full-permission CLI calls in an isolated disposable workspace.
        if role == "agy":
            cmd = ["agy", "--model", AGY, "--effort", "high", "--dangerously-skip-permissions",
                   "-p", prompt]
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
        report = response.read_text(errors="replace").strip() if response.exists() else ""
        if role == "astra" and proc.returncode:
            reason = quota_error(folder)
            if reason:
                event(run, "astra_quota_skipped", attempt=relative, reason=reason)
                return (f"{QUOTA_SKIP_HEADER}\n\nCLI 错误记录见 {relative}。\n\n"
                        f"{reason}\n").encode()
        if proc.returncode or not validate_completed_report(report):
            event(run, "review_failed", attempt=relative, exit_code=proc.returncode)
            raise ValueError(f"审计未完成，见 {folder}。排除故障后重试 review。")
        event(run, "review_received", attempt=relative, exit_code=0)
        return response.read_bytes()


def review(root, run, state):
    n = state["round"]
    # Retain the exact input snapshot for deterministic retries after CLI failure.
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
        prev_files = ["agy.md", "astra.md", "fixes.md", "gate.log"]
        if (run / "round-1/self-review.md").exists():
            prev_files.append("self-review.md")
        for name in prev_files:
            context["previous-" + name] = (run / "round-1" / name).read_bytes()
    base_prompt = f"审计范围：{state['scope']}。基线 {state['base']}。第 {n}/2 轮。\n" + RUBRIC
    if n == 2:
        base_prompt += "\n逐条复核 evidence/previous-* 中的上一轮报告、自审报告（若有）、处置及门禁结果。"
    for role in ("agy", "astra"):
        path = attempt / (role + ".md")
        prompt = base_prompt
        if role == "astra":
            prompt += "\n阅读 evidence/agy.md，逐条确认、更正或驳回 Gemini 结论，再独立排查遗漏。"
        if not path.exists():
            try:
                data = invoke(root, run, attempt, role, prompt, context)
            except (OSError, ValueError, subprocess.TimeoutExpired, KeyboardInterrupt):
                checkpoint(root, run, f"round {n} {role} incomplete")
                raise
            tmp = path.with_suffix(".tmp")
            tmp.write_bytes(data)
            tmp.replace(path)
        # A retry after a Git error publishes the existing result without recalling the model.
        if git(root, "status", "--porcelain", "--", str(path.relative_to(root))):
            outcome = ("quota skip" if path.read_text(errors="replace").startswith(QUOTA_SKIP_HEADER)
                       else "review")
            checkpoint(root, run, f"round {n} {role} {outcome}")
        context[path.name] = path.read_bytes()
    astra_skipped = (attempt / "astra.md").read_text(errors="replace").startswith(QUOTA_SKIP_HEADER)
    if astra_skipped and not (attempt / "self-review.md").exists():
        state["phase"] = "self-review"
        print(f"Astra 额度不足已跳过。请当前 coding agent 按 {SKILL_PATH} 连同 "
              f"{attempt}/agy.md 独立复审一遍（末行写 AUDIT_COMPLETE），执行 "
              f"self-review {run.name} 提交自审报告后再进入 fix。")
    else:
        state["phase"] = "fix"
        print(f"阅读 {attempt}/agy.md 和 astra.md，由当前 coding agent 处理后执行 fix。")


def self_review(run, state):
    report = sys.stdin.read().strip()
    if not validate_completed_report(report):
        raise ValueError("self-review 需从 stdin 接收完整自审报告，且最后一行单独为 AUDIT_COMPLETE。")
    attempt = run / f"round-{state['round']}"
    folder = attempt / ("self-review-" + stamp())
    folder.mkdir()
    payload = (report + "\n").encode()
    (folder / "response.md").write_bytes(payload)
    tmp = (attempt / "self-review.md").with_suffix(".tmp")
    tmp.write_bytes(payload)
    tmp.replace(attempt / "self-review.md")
    event(run, "self_review_received", attempt=str(folder.relative_to(run)))
    state["phase"] = "fix"
    print(f"自审报告已归档至 {attempt}/self-review.md。请综合 agy.md 与 self-review.md 处理后执行 fix。")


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
    cmd = ["./gradlew", "checkstyle", "testDebugUnitTest", "lintDebug", "--rerun-tasks"]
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
        print("第一轮精简修改与门禁已归档。继续执行 review 进入第二轮问题审核。")
    else:
        state["phase"] = "complete"
        print("两轮问题审核与精简修复已全部归档完成。")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    start = commands.add_parser("start")
    start.add_argument("scope", help="本轮修复说明及仍存留问题审查重点")
    start.add_argument("--base", default="HEAD", help="本轮初始修改前的 Git 基线提交")
    for name in ["review", "self-review", "fix", "status"]:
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
        elif args.command == "self-review":
            self_review(run, state)
        else:
            fix(root, run, state, paths)
        write_json(run / "state.json", state)
        event(run, "transition", **state)
        # Roll phase back if Git rejects the checkpoint: never advance an uncommitted step.
        label = ("round " + str(round_number) + " self-review"
                 if args.command == "self-review"
                 else f"round {round_number} {args.command} handoff")
        try:
            checkpoint(root, run, label, paths)
        except (OSError, subprocess.CalledProcessError):
            state.update(phase=args.command, round=round_number)
            write_json(run / "state.json", state)
            raise


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        sys.exit(str(error))
