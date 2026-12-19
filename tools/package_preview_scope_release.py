"""Package the automatic-scope preview release after isolated runtime verification."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import zipfile

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--preview-log", type=Path, required=True)
parser.add_argument("--server-log", type=Path, required=True)
parser.add_argument("--build-log", type=Path, required=True)
args = parser.parse_args()
version = "2.7.6"
jar = root / f"build/libs/GTL-Enhancedcore-{version}.jar"
digest = hashlib.sha256(jar.read_bytes()).hexdigest()
client = args.preview_log.read_text(encoding="utf-8", errors="replace")
server = args.server_log.read_text(encoding="utf-8", errors="replace")
build = args.build_log.read_text(encoding="utf-8", errors="replace")
assert "[PREVIEW_CLIENT] COMPLETE" in client
assert "[PREVIEW_CLIENT] FAIL" not in client
assert "LIFECYCLE layers/cancellation/reload/cleanup passed" in client
assert "SCOPE_DEFINITIONS future_namespace/threshold/invalidation/disabled passed" in client
assert "SCOPE_DISCOVERY noncontroller_skipped/controller_preserved passed" in client
assert "SCOPE_NULL_PAGES preserved" in client
assert "[PREVIEW_SERVER] READY" in server and "[PREVIEW_SERVER] FAIL" not in server
assert "Stopping server" in server
assert "BUILD SUCCESSFUL" in build
for failure in ("Multiblock preview compilation failed", "Multiblock preview upload failed", "Mixin apply failed"):
    assert failure not in client and failure not in server
assert client.count("[PREVIEW_CLIENT] READY id=") == 16
assert client.count("[PREVIEW_CLIENT] WORLD_READY") == 6
assert client.count("[PREVIEW_CLIENT] PICKING rays=8") == 8
assert "[PREVIEW_CLIENT] SCOPE id=gtceu:coke_oven path=native_small" in client
for machine in ("gtladditions:nexus_satellite_factory_mk1", "gtceu:luv_compressed_fusion_reactor",
                "gtladditions:subspace_corridor_nexus_industrial_array"):
    assert f"[PREVIEW_CLIENT] SCOPE id={machine} path=bounded_parallel" in client
assert "[PREVIEW_CLIENT] MODULES host=gtladditions:subspace_corridor_nexus_industrial_array" in client
for fixture in ("preview-client", "runtime-20260925"):
    assert hashlib.sha256((root / "_audit" / fixture / "mods" / jar.name).read_bytes()).hexdigest() == digest
scope = json.loads((root / "build/reports/preview-scope.json").read_text(encoding="utf-8"))
assert scope["sha256"] == digest
assert all(name.startswith(("META-INF/", "com/gtl/enhancedcore/client/",
                           "com/gtl/enhancedcore/mixin/gtceu/client/",
                           "com/gtl/enhancedcore/mixin/gtlcore/client/"))
           for name in scope["changed_entries"])
with zipfile.ZipFile(jar) as archive:
    assert not any(name.startswith("com/gtl/enhancedcore/audit/") for name in archive.namelist())
    assert "enhancedcore_audit.mixins.json" not in archive.namelist()
report = {
    "version": version, "sha256": digest, "deployed": False,
    "offline_assertions": int(re.search(r"Regression suite passed: (\d+) assertions", build)[1]),
    "scope": scope,
    "runtime_logs": {name: str(getattr(args, name).resolve()) for name in ("preview_log", "server_log", "build_log")},
    "client_results": [line for line in client.splitlines() if "[PREVIEW_CLIENT]" in line],
    "terminal_code_unchanged": True,
    "limits": [
        "Only the shared GTCEu/GTL preview and terminal pipelines; not independent third-party engines.",
        "Small views and unsupported custom rendering contexts use the original renderer.",
        "In-process cache only; terminal placement remains synchronous.",
        "No long-running public multiplayer or low-end GPU load test."
    ]
}
destination = root / "dist" / version
destination.mkdir(parents=True, exist_ok=True)
shutil.copy2(jar, destination / jar.name)
shutil.copy2(root / "docs/通用大型多方块预览-2.7.6-20260926.md", destination / "README.md")
(destination / "validation.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(destination / "SHA256.txt").write_text(f"{digest}  {jar.name}\n", encoding="ascii")
images = destination / "screenshots"
images.mkdir(exist_ok=True)
for name in ("preview-0.png", "preview-8.png", "preview-10.png", "preview-12.png", "preview-14.png", "preview-15.png",
             "world-preview-2.png", "world-preview-4.png", "lifecycle-layer.png", "lifecycle-reload.png"):
    shutil.copy2(root / "_audit/preview-client/screenshots" / name, images / name)
print(json.dumps({"release": str(destination), "sha256": digest, "deployed": False}, ensure_ascii=False))
