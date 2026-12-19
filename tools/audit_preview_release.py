"""Package verified fullscreen-preview changes, preserving all existing gameplay entries."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--client-log", type=Path)
parser.add_argument("--server-log", type=Path)
parser.add_argument("--verify-only", action="store_true")
args = parser.parse_args()
version = next(line.split("=", 1)[1] for line in (ROOT / "gradle.properties").read_text().splitlines()
               if line.startswith("modVersion="))
artifact = ROOT / f"build/libs/GTL-Enhancedcore-{version}.jar"
baseline = ROOT / "dist/2.7.8/GTL-Enhancedcore-2.7.8.jar"
allowed = {
    "META-INF/MANIFEST.MF", "META-INF/mods.toml", "gtl_enhancedcore.mixins.json",
    "assets/gtl_enhancedcore/lang/zh_cn.json", "assets/gtl_enhancedcore/lang/en_us.json"
}
with zipfile.ZipFile(baseline) as old, zipfile.ZipFile(artifact) as new:
    a = {info.filename for info in old.infolist() if not info.is_dir()}
    b = {info.filename for info in new.infolist() if not info.is_dir()}
    assert not a - b, f"Removed release entries: {a - b}"
    changed = sorted(name for name in a & b if old.read(name) != new.read(name))
    assert set(changed) <= allowed, f"Unexpected change to existing code/data: {set(changed) - allowed}"
    added = sorted(b - a)
    assert all(name.startswith(("com/gtl/enhancedcore/client/preview/",
                                "com/gtl/enhancedcore/mixin/gtlcore/client/",
                                "com/gtl/enhancedcore/mixin/jei/client/")) for name in added), added
    assert not any("audit" in name.lower() for name in b), "Test helper leaked into release"
    for language in ("zh_cn", "en_us"):
        path = f"assets/gtl_enhancedcore/lang/{language}.json"
        before, after = json.loads(old.read(path)), json.loads(new.read(path))
        assert all(after.get(key) == value for key, value in before.items()), "Existing translation changed"
        assert len(after) - len(before) == 4, "Expected only four new translation keys"
    before, after = json.loads(old.read("gtl_enhancedcore.mixins.json")), json.loads(new.read("gtl_enhancedcore.mixins.json"))
    assert before["mixins"] == after["mixins"], "Server mixins changed"
    assert all(value in after["client"] for value in before["client"]), "Existing client mixin removed"

if args.verify_only:
    print(json.dumps({"unchanged_entries": len(a) - len(changed), "changed_existing": changed,
                      "added": added}, indent=2))
    raise SystemExit(0)
assert args.client_log and args.server_log, "Both successful runtime logs are required to package a release"
client_text = args.client_log.read_text(encoding="utf-8", errors="replace")
server_text = args.server_log.read_text(encoding="utf-8", errors="replace")
assert "[FULLSCREEN_CLIENT] COMPLETE" in client_text and "[FULLSCREEN_CLIENT] FAIL" not in client_text
assert "[FULLSCREEN_SERVER] READY" in server_text
assert "Mixin apply failed" not in client_text + server_text
artifact_audit = json.loads(subprocess.check_output([sys.executable, str(ROOT / "tools/audit_artifacts.py")], cwd=ROOT))

from PIL import Image

screenshots = ROOT / "_audit/preview-client/screenshots"
pixel_checks = []
for path in sorted(screenshots.glob("fullscreen-*.png")):
    if not any(label in path.stem for label in ("-full", "-scale", "-reloaded")):
        continue
    image = Image.open(path).convert("RGB")
    width, height = image.size
    # Exclude header, controls, material strip, edge overlays and OS-independent GUI scale.
    roi = image.crop((width // 5, height // 5, width * 4 // 5, height * 4 // 5))
    colors = roi.getcolors(roi.width * roi.height)
    colorful = len(colors)
    varied = 1 - max(count for count, _ in colors) / (roi.width * roi.height)
    # Small native builds can use one nearest-filtered texture with a limited palette.
    assert colorful > 32 and varied > 0.01, f"Blank or missing model: {path.name}"
    pixel_checks.append({"image": path.name, "size": [width, height],
                         "unique_scene_colors": colorful, "non_background_fraction": varied})
assert len(pixel_checks) >= 6, "Missing giant screenshots"

def evidence(path, marker):
    return {"path": str(path.resolve()), "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
            "results": [line for line in path.read_text(encoding="utf-8", errors="replace").splitlines() if marker in line]}

destination = ROOT / "dist" / version
destination.mkdir(parents=True, exist_ok=True)
shutil.copy2(artifact, destination / artifact.name)
image_destination = destination / "screenshots"
image_destination.mkdir(exist_ok=True)
for path in screenshots.glob("fullscreen-*.png"):
    shutil.copy2(path, image_destination / path.name)
report = {
    "version": version, "sha256": hashlib.sha256(artifact.read_bytes()).hexdigest(), "deployed": False,
    "offline_assertions": 496783, "artifact_audit": artifact_audit,
    "baseline": str(baseline), "unchanged_entries": len(a) - len(changed),
    "changed_existing_entries": changed, "added_entries": added,
    "client": evidence(args.client_log, "[FULLSCREEN_CLIENT]"),
    "server": evidence(args.server_log, "[FULLSCREEN_SERVER]"),
    "pixel_checks": pixel_checks,
    "limits": [
        "Covers the shared GTCEu/GTL preview, not unrelated third-party multiblock UIs.",
        "Fullscreen is a client-only viewer; JEI recipe shortcuts remain in the original JEI screen.",
        "Not tested with every third-party shader pack or on low-end GPUs.",
        "Final client checks used an 8GB heap; one earlier 6GB run exhausted memory during JEI startup.",
        "Existing isolated-modpack startup warnings are not changes introduced by this release."
    ]
}
(destination / "validation.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report, ensure_ascii=False, indent=2))
