#!/usr/bin/env python3
"""Count hand-written Java lines of code (excluding XML, build scripts, and generated files)."""

from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parent.parent
MAIN_JAVA = ROOT / "app" / "src" / "main" / "java"
TEST_JAVA = ROOT / "app" / "src" / "test" / "java"


def count_java_dir(directory: Path) -> tuple[int, int, int]:
    """Return (file_count, total_lines, effective_code_lines) for .java files."""
    if not directory.exists():
        return 0, 0, 0
    files = sorted(directory.rglob("*.java"))
    total_lines = 0
    code_lines = 0
    for path in files:
        in_block_comment = False
        lines = path.read_text(encoding="utf-8").splitlines()
        total_lines += len(lines)
        for raw in lines:
            stripped = raw.strip()
            if not stripped:
                continue
            if in_block_comment:
                if "*/" in stripped:
                    in_block_comment = False
                continue
            if stripped.startswith("/*"):
                if "*/" not in stripped[2:]:
                    in_block_comment = True
                continue
            if stripped.startswith("//"):
                continue
            code_lines += 1
    return len(files), total_lines, code_lines


def main() -> int:
    main_files, main_total, main_code = count_java_dir(MAIN_JAVA)
    test_files, test_total, test_code = count_java_dir(TEST_JAVA)
    all_files = main_files + test_files
    all_total = main_total + test_total
    all_code = main_code + test_code

    print("=== Hand-Written Java LOC Report (Excludes XML & Generated Code) ===")
    print(f"Main Java (app/src/main/java): {main_files:3d} files | "
          f"{main_total:5d} physical lines | {main_code:5d} effective LOC")
    print(f"Test Java (app/src/test/java): {test_files:3d} files | "
          f"{test_total:5d} physical lines | {test_code:5d} effective LOC")
    print("-" * 68)
    print(f"Total Hand-Written Java      : {all_files:3d} files | "
          f"{all_total:5d} physical lines | {all_code:5d} effective LOC")
    print("Requirement target (Main effective LOC > 1500): "
          f"{'MET' if main_code > 1500 else f'PENDING ({main_code}/1500)'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
