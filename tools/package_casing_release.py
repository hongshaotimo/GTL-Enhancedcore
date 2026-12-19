"""Package structure palettes only after isolated formation and LDLib client checks."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import zipfile

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
for option in ("server-log", "client-log", "preview-server-log", "build-log"):
    parser.add_argument("--" + option, required=True, type=Path)
args = parser.parse_args()
version = "2.8.2"
artifact = ROOT / f"build/libs/GTL-Enhancedcore-{version}.jar"
baseline = ROOT / "dist/2.7.9/GTL-Enhancedcore-2.7.9.jar"
digest = hashlib.sha256(artifact.read_bytes()).hexdigest()


def text(path):
    raw = path.read_bytes()
    return raw.decode("utf-16" if raw.startswith((b"\xff\xfe", b"\xfe\xff")) else "utf-8-sig",
                      errors="replace")


logs = {key: text(value) for key, value in vars(args).items()}
server, client = logs["server_log"], logs["client_log"]
assert "[CASING_AUDIT] COMPLETE" in server and "[CASING_AUDIT] FAIL" not in server
assert "COMPLETE machines=15 real_world_orientations=60" in server
assert server.count("[STRUCTURE_UPGRADE] PASS ") == 60
assert "[FULLSCREEN_CLIENT] COMPLETE" in client and "[FULLSCREEN_CLIENT] FAIL" not in client
assert client.count("[FULLSCREEN_CLIENT] PASS ") == 7
assert "[FULLSCREEN_SERVER] READY" in logs["preview_server_log"]
assert "BUILD SUCCESSFUL" in logs["build_log"]
for failure in ("Mixin apply failed", "Multiblock preview compilation failed", "Multiblock preview upload failed"):
    assert all(failure not in log for log in logs.values()), failure

with zipfile.ZipFile(baseline) as old, zipfile.ZipFile(artifact) as new:
    before = {i.filename for i in old.infolist() if not i.is_dir()}
    after = {i.filename for i in new.infolist() if not i.is_dir()}
    assert before == after, "Added/removed production entries"
    changed = sorted(name for name in before if old.read(name) != new.read(name))
    expected = {"META-INF/MANIFEST.MF", "META-INF/mods.toml"}
    expected.update("data/gtl_enhancedcore/structures/gtl/" + file
                    for file in ("manifest.json", "upgrades.json", "upgrades_20260927.json"))
    assert set(changed) == expected, changed
    assert not any("audit" in name.lower() for name in after), "Test helper leaked into release"
for fixture in ("preview-client", "runtime-20260925"):
    assert hashlib.sha256((ROOT / "_audit" / fixture / "mods" / artifact.name).read_bytes()).hexdigest() == digest

images = ROOT / "_audit/preview-client/screenshots"
pixel_checks = []
for path in sorted(images.glob("fullscreen-*.png")):
    if not any(label in path.stem for label in ("-full", "-scale", "-reloaded", "-panel")):
        continue
    with Image.open(path) as source:
        image = source.convert("RGB")
    width, height = image.size
    roi = image.crop((width // 5, height // 5, width * 4 // 5, height * 4 // 5))
    colors = roi.getcolors(roi.width * roi.height)
    varied = 1 - max(count for count, _ in colors) / (roi.width * roi.height)
    assert len(colors) > 32 and varied > 0.01, f"Blank scene: {path.name}"
    pixel_checks.append({"image": path.name, "size": [width, height],
                         "colors": len(colors), "non_background_fraction": varied})
assert len(pixel_checks) == 18, "Expected 7 fullscreen, 7 closeup, 3 scale and 1 reload images"

report = {
    "version": version, "sha256": digest, "deployed": False,
    "offline_assertions": int(re.search(r"Regression suite passed: (\d+) assertions", logs["build_log"])[1]),
    "baseline": str(baseline), "changed_entries": changed,
    "production_classes_byte_identical_to_2_7_9": True,
    "runtime_evidence": {
        key: {"path": str(value.resolve()), "sha256": hashlib.sha256(value.read_bytes()).hexdigest(),
              "results": [line for line in logs[key].splitlines()
                          if any(marker in line for marker in
                                 ("[STRUCTURE_UPGRADE]", "[CASING_AUDIT]", "[FULLSCREEN_CLIENT]", "[FULLSCREEN_SERVER]"))]}
        for key, value in vars(args).items()
    },
    "ldlib": json.loads((ROOT / "_audit/ldlib-1.0.33.b-audit.json").read_text(encoding="utf-8")),
    "client_gl_error_lines": [line for line in client.splitlines()
                              if "[GL_AUDIT]" in line or ("OpenGL debug message:" in line and "type=ERROR" in line)],
    "pixel_checks": pixel_checks,
    "limits": [
        "Existing builds need the changed solid casings replaced; no automatic world migration.",
        "Native nano_core renderer/appearanceBlock disagreement is retained.",
        "Player-instance GL invalid-texture messages require a matching reproduction; not presumed fixed.",
        "No long-running public multiplayer, low-end GPU or exhaustive shader-pack validation.",
        "Original schematics, player instance and standalone project were not modified."
    ],
}
destination = ROOT / "dist" / version
destination.mkdir(parents=True, exist_ok=True)
shutil.copy2(artifact, destination / artifact.name)
shutil.copy2(ROOT / "docs/原版结构配色与LDLib核验-2.8.2-20260927.md", destination / "说明.md")
(destination / "screenshots").mkdir(exist_ok=True)
for path in images.glob("fullscreen-*.png"):
    shutil.copy2(path, destination / "screenshots" / path.name)
(destination / "validation.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(destination / "SHA256.txt").write_text(f"{digest}  {artifact.name}\n", encoding="ascii")
print(json.dumps({"release": str(destination), "sha256": digest, "pixel_checks": len(pixel_checks),
                  "gl_error_lines": len(report["client_gl_error_lines"]), "deployed": False}, ensure_ascii=False))
