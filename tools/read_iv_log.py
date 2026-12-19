"""Summarize and filter the four IV machines' task logs, including rolled gzip files.

Examples:
  python tools/read_iv_log.py "C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced/logs/gtl-enhancedcore"
  python tools/read_iv_log.py PATH --task UUID --detail
"""
from __future__ import annotations
import argparse
from collections import Counter, deque
import gzip
import json
from pathlib import Path
import sys

def read(path: Path):
    paths = [path] if path.is_file() else sorted(path.glob("iv-tasks*.jsonl*"), key=lambda p: p.stat().st_mtime_ns)
    for file in paths:
        opener = gzip.open if file.suffix == ".gz" else open
        with opener(file, "rt", encoding="utf-8-sig", errors="replace") as stream:
            for number, line in enumerate(stream, 1):
                try:
                    event = json.loads(line)
                    event["source"] = f"{file.name}:{number}"
                    yield event
                except json.JSONDecodeError:
                    print(f"Unreadable/incomplete record: {file}:{number}", file=sys.stderr)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("path", type=Path)
    parser.add_argument("--task")
    parser.add_argument("--cpu", help="Filter scoped transfinite CPU lifecycle records by UUID")
    parser.add_argument("--detail", action="store_true")
    args = parser.parse_args()
    steps = Counter()
    tasks = {}
    problems = deque(maxlen=2000)
    count = 0
    for event in read(args.path):
        if args.task and event.get("task") != args.task:
            continue
        if args.cpu and event.get("cpu") != args.cpu:
            continue
        count += 1
        steps[event["step"], event["result"]] += 1
        if "task" in event:
            task = tasks.setdefault(event["task"], {"paidEUInAvailableLog": 0, "completionsInAvailableLog": 0})
            if "last" not in task or event.get("time", "") >= task["last"].get("time", ""):
                task["last"] = event
                task["recipe"] = event.get("recipe")
                task["buffer"] = event.get("buffer")
            if event["step"] == "ADVANCE":
                task["paidEUInAvailableLog"] += event.get("paidEU", 0)
            if event["step"] in {"COMPLETE", "BATCH_COMPLETE"}:
                task["completionsInAvailableLog"] += 1
        if event["result"] in {"ERROR", "QUARANTINED", "NO_INPUT_ACCEPTED", "PAUSED"}:
            problems.append(event)
        if args.detail:
            print(json.dumps(event, ensure_ascii=False))
    summary = {"records": count, "steps": {f"{k[0]}/{k[1]}": v for k,v in sorted(steps.items())},
               "tasks": tasks, "recentProblems": list(problems)}
    print(json.dumps(summary, ensure_ascii=False, indent=2))

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    main()
