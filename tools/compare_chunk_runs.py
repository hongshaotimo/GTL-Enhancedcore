"""Aggregate controlled isolated client runs, refusing mixed artifacts or unfinished runs."""
import argparse
import json
import re
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "_audit" / "chunk-performance"


def measurements(name):
    directory = ROOT / name
    receipt = json.loads((directory / "run.json").read_text(encoding="utf-8"))
    result = json.loads((directory / "chunk-results.json").read_text(encoding="utf-8"))
    assert receipt["complete"] and receipt["exit"] == 0, name
    assert result["renderDistance"] == 16 and result["simulationDistance"] == 12 and result["steps"] == 64, name
    text = (directory / "process.log").read_text(encoding="utf-8", errors="replace")
    row = {"run": name}
    for key, pattern in {
        "startupSeconds": r"Game took ([\d.]+) seconds",
        "joinSeconds": r"Time from main menu to in-game was ([\d.]+) seconds",
        "previewWallSeconds": r"\[Preview Build\] END wall_ms=([\d.]+)",
    }.items():
        match = re.search(pattern, text)
        if match:
            row[key] = float(match[1]) / (1000 if key == "previewWallSeconds" else 1)
    phases = {p["phase"]: p for p in result["phases"]}
    for phase in ("new_chunks", "loaded_chunks"):
        p = phases[phase]
        row[phase + ".loadsPerSecond"] = p["loadsPerSecond"]
        row[phase + ".newChunks"] = p["serverNewChunks"]
        row[phase + ".frameP99Ms"] = p["frameMs"]["p99"]
        row[phase + ".tickP95Ms"] = p["tickMs"]["p95"]
        row[phase + ".ticksPerSecond"] = p["tickMs"]["count"] / p["seconds"]
    row["outboundIncludingDrain.newChunks"] = sum(phases[p]["serverNewChunks"] for p in ("new_chunks", "new_drain"))
    row["outboundIncludingDrain.loadsPerSecond"] = (
        sum(phases[p]["serverLoads"] for p in ("new_chunks", "new_drain")) /
        sum(phases[p]["seconds"] for p in ("new_chunks", "new_drain")))
    row["sampledHeapPeakMiB"] = max(s["heapUsedMb"] for s in result["samples"])
    moving = [s for s in result["samples"] if s["phase"] == "new_chunks"]
    row["outbound.meanClientChunks"] = statistics.mean(s["loadedClientChunks"] for s in moving)
    row["outbound.meanGroundReady"] = statistics.mean(s["nearbyGroundSectionsReady"] for s in moving)
    row["finalClientChunks"] = result["samples"][-1]["loadedClientChunks"]
    return receipt, row


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--rounds", type=int, default=3)
    parser.add_argument("--output", type=Path, default=ROOT / "thread-comparison.json")
    args = parser.parse_args()
    groups, artifacts, failures = {}, set(), []
    for mode in ("manual", "auto"):
        rows = []
        for index in range(1, args.rounds + 1):
            base = f"threads-{mode}-final-{index}"
            completed = []
            for path in [ROOT / base, *sorted(ROOT.glob(base + "-retry*"))]:
                if not (path / "run.json").is_file():
                    continue
                attempt = json.loads((path / "run.json").read_text(encoding="utf-8"))
                if attempt["complete"]:
                    completed.append(path.name)
                else:
                    failures.append(attempt)
            assert len(completed) == 1, f"Expected one successful run for {base}, got {completed}"
            receipt, row = measurements(completed[0])
            artifacts.add((receipt["jarSha256"], receipt["auditSha256"], receipt["oreCache"]))
            rows.append(row)
        groups[mode] = {"runs": rows, "statistics": {
            key: {"median": statistics.median(row[key] for row in rows),
                  "min": min(row[key] for row in rows), "max": max(row[key] for row in rows)}
            for key in rows[0] if key != "run"
        }}
    assert len(artifacts) == 1, "A/B artifacts or ore cache differed"
    report = {"artifacts": list(artifacts)[0], "groups": groups, "failedAttempts": failures,
              "limitations": [
                  "Return route contains new chunks; not a pure disk reload benchmark.",
                  "Server tick durations cover Forge START/END events, not a full profiler MSPT.",
                  "Ground-ready count is visibility dependent, not first-pixel latency.",
                  "Only one physical CPU/RAM/GPU combination was measured.",
              ]}
    args.output.write_text(json.dumps(report, indent=2), encoding="utf-8")
    for mode, group in groups.items():
        print(mode, json.dumps(group["statistics"], indent=2))
    print(args.output)


if __name__ == "__main__":
    main()
