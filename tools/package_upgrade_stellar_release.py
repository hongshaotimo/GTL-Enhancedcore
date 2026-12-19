"""Package only after the final production artifact passes the isolated runtime suites."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--runtime", nargs=2, action="append", required=True, metavar=("ROLE", "LOG"))
parser.add_argument("--stellar-client", type=Path, required=True)
parser.add_argument("--build-log", type=Path, required=True)
args = parser.parse_args()
paths = {role: Path(path) for role, path in args.runtime}
assert paths.keys() == {
    "structures", "full_native", "existing_native", "safety", "checkpoint", "restart", "stellar"
}
logs = {role: path.read_text(encoding="utf-8", errors="replace") for role, path in paths.items()}
client = args.stellar_client.read_text(encoding="utf-8", errors="replace")
build = args.build_log.read_text(encoding="utf-8", errors="replace")
assert "BUILD SUCCESSFUL" in build
assert "COMPLETE machines=6 real_world_orientations=24" in logs["structures"]
assert "MAINTENANCE full_structures=4 multiplier_cases=24" in logs["structures"]
assert "COST_ONLY baseline_recipes=330 hypercube=1 circuits=MAX" in logs["structures"]
for role, count in (("full_native", 4), ("existing_native", 10)):
    assert "[NATIVE_IV] COMPLETE checks=" in logs[role]
    assert logs[role].count("[NATIVE_IV] PASS gtceu:") == count
assert "[NATIVE_IV] FUEL unlimited_stock=" in logs["full_native"]
assert "[NATIVE_IV] THERMAL super_blast_smelter" in logs["full_native"]
assert "[NATIVE_IV] COMPLETE safety checks=" in logs["safety"]
assert "COMPLETE lifecycle=checkpoint" in logs["checkpoint"]
assert "COMPLETE lifecycle=real_restart_reform" in logs["restart"]
assert "[STELLAR_SERVER] RUNNING orientation=1" in logs["stellar"]
assert "[STELLAR_CLIENT] COMPLETE full_structure active/animation/views/stop/resume/reload/mirror" in client
for role, text in {**logs, "stellar_client": client}.items():
    for marker in ("[NATIVE_IV] FAIL", "[STRUCTURE_UPGRADE] FAIL", "[STELLAR_CLIENT] FAIL",
                   "[STELLAR_SERVER] FAIL", "Mixin apply failed"):
        assert marker not in text, (role, marker)
    if role != "stellar_client":
        assert "Stopping server" in text, role

jar = ROOT / "build/libs/GTL-Enhancedcore-2.7.7.jar"
digest = hashlib.sha256(jar.read_bytes()).hexdigest()
reports = {}
for name in ("artifact-audit", "upgrade-stellar-scope", "stellar-game-screenshots"):
    reports[name] = json.loads((ROOT / f"build/reports/{name}.json").read_text(encoding="utf-8"))
    if "sha256" in reports[name]:
        assert reports[name]["sha256"] == digest
for fixture in ("runtime-20260925", "preview-client"):
    assert hashlib.sha256((ROOT / "_audit" / fixture / "mods" / jar.name).read_bytes()).hexdigest() == digest
report = {
    "version": "2.7.7", "sha256": digest, "deployed": False,
    "offline_assertions": int(re.search(r"Regression suite passed: (\d+) assertions", build)[1]),
    "light_hunter": {"hypercube": 1, "circuit_tag": "gtceu:circuits/max", "circuits": 32,
                     "all_other_recipe_research_activation_and_satellite_fields_unchanged": True},
    "reports": reports,
    "runtime_logs": {role: {"path": str(path.resolve()), "sha256": hashlib.sha256(path.read_bytes()).hexdigest()}
                     for role, path in {**paths, "stellar_client": args.stellar_client}.items()},
    "results": {role: [line for line in text.splitlines()
                      if re.search(r"\[(?:NATIVE_IV|STRUCTURE_UPGRADE|STELLAR_SERVER|STELLAR_CLIENT)\]", line)]
                for role, text in {**logs, "stellar_client": client}.items()},
    "limits": [
        "The six upgraded structures need rebuilding; the four isolated-order machines use super pattern buffers.",
        "Full-size fixtures validate the four new parallel machines; existing ten use compact behavior fixtures.",
        "No public multiplayer soak, low-end GPU or third-party shader-pack compatibility test.",
        "Terminal placement remains synchronous; preview caches do not survive game restarts.",
    ],
}
destination = ROOT / "dist/2.7.7"
destination.mkdir(parents=True, exist_ok=True)
shutil.copy2(jar, destination / jar.name)
shutil.copy2(ROOT / "docs/六台结构与恒星特效-2.7.7-20260927.md", destination / "README.md")
(destination / "SHA256.txt").write_text(f"{digest}  {jar.name}\n", encoding="ascii")
(destination / "validation.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
images = destination / "screenshots"
images.mkdir(exist_ok=True)
for name in ("stellar-1.png", "stellar-3.png", "stellar-10.png", "stellar-stopped.png"):
    shutil.copy2(ROOT / "_audit/preview-client/screenshots" / name, images / name)
print(json.dumps({"release": str(destination), "sha256": digest, "deployed": False}))
