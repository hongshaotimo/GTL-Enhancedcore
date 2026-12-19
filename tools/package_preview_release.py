"""Package only a built, runtime-verified preview release; never deploy to a player instance."""
import argparse
from datetime import datetime
import hashlib
import json
from pathlib import Path
import re
import shutil
import zipfile

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--preview-log", type=Path, required=True)
parser.add_argument("--terminal-log", type=Path, required=True)
parser.add_argument("--baseline-log", type=Path, required=True)
parser.add_argument("--build-log", type=Path, required=True)
args = parser.parse_args()
version = "2.7.5"
jar = ROOT / f"build/libs/GTL-Enhancedcore-{version}.jar"
digest = hashlib.sha256(jar.read_bytes()).hexdigest()
logs = {name: getattr(args, name).read_text(encoding="utf-8", errors="replace")
        for name in ("preview_log", "terminal_log", "baseline_log", "build_log")}
assert "[PREVIEW_CLIENT] COMPLETE" in logs["preview_log"]
assert "LIFECYCLE layers/cancellation/reload/cleanup passed" in logs["preview_log"]
assert "[LAMP_AUDIT] COMPLETE" in logs["terminal_log"]
assert "[PREVIEW_CLIENT] FAIL" not in logs["preview_log"]
assert "[LAMP_AUDIT] FAIL" not in logs["terminal_log"]
assert "Multiblock preview compilation failed" not in logs["preview_log"]
assert "Multiblock preview upload failed" not in logs["preview_log"]
assert "BUILD SUCCESSFUL" in logs["build_log"]
assert re.search(r"Regression suite passed: \d+ assertions", logs["build_log"])
for fixture in ("preview-client", "runtime-20260925"):
    tested = ROOT / "_audit" / fixture / "mods" / jar.name
    assert hashlib.sha256(tested.read_bytes()).hexdigest() == digest, f"Untested final jar: {fixture}"
scope = json.loads((ROOT / "build/reports/preview-scope.json").read_text(encoding="utf-8"))
assert scope["sha256"] == digest
with zipfile.ZipFile(jar) as archive:
    assert not any(name.startswith("com/gtl/enhancedcore/audit/") for name in archive.namelist())
    assert "enhancedcore_audit.mixins.json" not in archive.namelist()

ready = re.compile(r"\[PREVIEW_CLIENT\] READY id=(\S+) pass=(\d+) elapsed_ms=([\d.]+) frames=(\d+) max_frame_ms=([\d.]+)")


def measurements(text):
    return [{"machine": machine, "pass": int(run), "elapsed_ms": float(elapsed),
             "frames": int(frames), "max_frame_ms": float(maximum)}
            for machine, run, elapsed, frames, maximum in ready.findall(text)]


assert len(measurements(logs["preview_log"])) == 8
assert logs["preview_log"].count("[PREVIEW_CLIENT] WORLD_READY") == 2
assert logs["preview_log"].count("[PREVIEW_CLIENT] PICKING rays=8") == 4
report = {
    "version": version,
    "built_at": datetime.now().astimezone().isoformat(),
    "sha256": digest,
    "deployed": False,
    "offline_assertions": int(re.search(r"Regression suite passed: (\d+) assertions", logs["build_log"])[1]),
    "scope": scope,
    "preview_measurements": measurements(logs["preview_log"]),
    "baseline_jei_measurements": measurements(logs["baseline_log"]),
    "baseline_world_preview": "failed: single native buffer exceeded signed 32-bit capacity",
    "baseline_run_completed": "[PREVIEW_CLIENT] COMPLETE" in logs["baseline_log"],
    "runtime_logs": {name: str(getattr(args, name).resolve()) for name in logs},
    "terminal_results": [line for line in logs["terminal_log"].splitlines() if "[LAMP_AUDIT]" in line],
    "world_preview_results": [line for line in logs["preview_log"].splitlines() if "WORLD_" in line],
    "limits": [
        "No persistent disk mesh cache; in-process caches are bounded.",
        "Oversized idle meshes are released and must be recompiled.",
        "Native terminal placement remains synchronous and can stall a large build.",
        "No long-running public multiplayer or low-end GPU load test.",
    ],
}
destination = ROOT / "dist" / version
destination.mkdir(parents=True, exist_ok=True)
shutil.copy2(jar, destination / jar.name)
shutil.copy2(ROOT / "docs/巨构预览与终端优化-2.7.5-20260926.md", destination / "README.md")
(destination / "validation.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(destination / "SHA256.txt").write_text(f"{digest}  {jar.name}\n", encoding="ascii")
images = destination / "screenshots"
images.mkdir(exist_ok=True)
for name in ("preview-0.png", "preview-2.png", "preview-4.png", "preview-6.png",
             "world-preview-0.png", "world-empty-0.png", "lifecycle-layer.png", "lifecycle-reload.png"):
    shutil.copy2(ROOT / "_audit/preview-client/screenshots" / name, images / name)
print(json.dumps({"release": str(destination), "sha256": digest, "deployed": False}, ensure_ascii=False))
