"""Summarize local benchmark/JFR evidence without uploading profiles."""
import argparse
import json
from pathlib import Path
import re
import subprocess

JAVA = Path(r"C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin\java.exe")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    parser.add_argument("--profile", action="store_true")
    args = parser.parse_args()
    root = args.directory.resolve()
    log = (root / "process.log").read_text(encoding="utf-8", errors="replace")
    results = json.loads((root / "chunk-results.json").read_text(encoding="utf-8"))
    report = {"run": root.name, "phases": results["phases"]}
    for key, pattern in {
        "startupSeconds": r"Game took ([\d.]+) seconds",
        "joinSeconds": r"Time from main menu to in-game was ([\d.]+) seconds",
        "jeiSeconds": r"Starting JEI took ([\d.]+) seconds",
        "previewWallMs": r"\[Preview Build\] END wall_ms=([\d.]+)",
    }.items():
        match = re.search(pattern, log)
        report[key] = float(match[1]) if match else None
    report["phaseSamples"] = {}
    for phase in ("warmup", "new_chunks", "new_drain", "loaded_chunks", "reload_drain"):
        samples = [s for s in results["samples"] if s["phase"] == phase]
        if samples:
            report["phaseSamples"][phase] = {
                "clientChunksMin": min(s["loadedClientChunks"] for s in samples),
                "clientChunksMax": max(s["loadedClientChunks"] for s in samples),
                "groundReadyMin": min(s["nearbyGroundSectionsReady"] for s in samples),
                "groundReadyMean": sum(s["nearbyGroundSectionsReady"] for s in samples) / len(samples),
                "heapMaxMb": max(s["heapUsedMb"] for s in samples),
                "lastRenderer": samples[-1]["renderer"],
            }
    if args.profile:
        source = Path(__file__).parent / "fixtures/audit/ChunkProfileSummary.java"
        with (root / "profile-summary.txt").open("w", encoding="utf-8") as output:
            subprocess.run([str(JAVA), "--source", "21", str(source), str(root)], stdout=output, check=True)
        report["profileSummary"] = str(root / "profile-summary.txt")
    (root / "summary.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({k: v for k, v in report.items() if k != "profile"}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
