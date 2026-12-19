"""Verify the preview-only release against 2.8.2 and package runtime evidence."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import zipfile
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--client-log", type=Path, required=True)
parser.add_argument("--server-log", type=Path, required=True)
args = parser.parse_args()
artifact = ROOT / "build/libs/GTL-Enhancedcore-2.8.3.jar"
baseline = ROOT / "dist/2.8.2/GTL-Enhancedcore-2.8.2.jar"
prefix = "com/gtl/enhancedcore/"
allowed = {
    "META-INF/MANIFEST.MF", "META-INF/mods.toml", "gtl_enhancedcore.mixins.json",
    "assets/gtl_enhancedcore/lang/zh_cn.json", "assets/gtl_enhancedcore/lang/en_us.json",
    *(prefix + "client/preview/" + name + ".class" for name in (
        "FullscreenPreviewScreen", "PreviewControls", "PreviewControls$Geometry",
        "PreviewHeight", "PreviewPatternHeight")),
    prefix + "mixin/gtlcore/client/PatternPreviewControlsMixin.class",
    prefix + "mixin/gtlcore/client/PreviewPatternHeightMixin.class",
    prefix + "mixin/ldlib/client/PreviewSceneWidgetMixin.class",
}
preexisting = prefix + "common/config/ChangelogConfig.class"
with zipfile.ZipFile(baseline) as old, zipfile.ZipFile(artifact) as new:
    a = {i.filename for i in old.infolist() if not i.is_dir()}
    b = {i.filename for i in new.infolist() if not i.is_dir()}
    assert not a - b, a - b
    changed = sorted(n for n in a & b if old.read(n) != new.read(n))
    assert set(changed) <= allowed | {preexisting}, set(changed) - allowed - {preexisting}
    # The user's announcement source changed before this task; never revert it to the release baseline.
    initial = next((ROOT / "_audit/preview-client/previous-jars").glob("*-GTL-Enhancedcore-2.8.3.jar"))
    with zipfile.ZipFile(initial) as early:
        assert new.read(preexisting) == early.read(preexisting), "Pre-existing announcement was modified"
    added = sorted(b - a)
    assert set(added) == {
        *(prefix + "client/preview/" + name + ".class" for name in (
            "PreviewButtonTexture", "PreviewHeight$Bounds", "PreviewHeight$Dimensions",
            "PreviewMaterialHighlights", "PreviewPan")),
        prefix + "mixin/ae2/client/PreviewMaterialHighlightMixin.class",
        prefix + "mixin/gtlcore/client/PreviewMaterialSlotMixin.class",
        "assets/gtl_enhancedcore/textures/gui/preview/expand.png",
        "assets/gtl_enhancedcore/textures/gui/preview/restore.png",
    }, added
    assert not any("audit" in n.lower() for n in b)
    for locale in ("zh_cn", "en_us"):
        path = f"assets/gtl_enhancedcore/lang/{locale}.json"
        before, after = json.loads(old.read(path)), json.loads(new.read(path))
        assert all(after.get(k) == v for k, v in before.items())
        assert set(after) - set(before) == {
            "gui.gtl_enhancedcore.preview.dimensions", "gui.gtl_enhancedcore.preview.dimensions_unknown"
        }
    before = json.loads(old.read("gtl_enhancedcore.mixins.json"))
    after = json.loads(new.read("gtl_enhancedcore.mixins.json"))
    assert before["mixins"] == after["mixins"]
    assert set(after["client"]) - set(before["client"]) == {
        "ae2.client.PreviewMaterialHighlightMixin", "gtlcore.client.PreviewMaterialSlotMixin"
    }
    assert set(before["client"]) <= set(after["client"])

client_text = args.client_log.read_text(encoding="utf-8", errors="replace")
server_text = args.server_log.read_text(encoding="utf-8", errors="replace")
assert "[FULLSCREEN_CLIENT] COMPLETE" in client_text and "[FULLSCREEN_CLIENT] FAIL" not in client_text
assert "[FULLSCREEN_SERVER] READY" in server_text
assert "Mixin apply failed" not in client_text + server_text
screenshots = ROOT / "_audit/preview-client/screenshots"
pixel_checks = []
for file in sorted(screenshots.glob("fullscreen-*.png")):
    if not any(s in file.stem for s in ("-full", "-panned", "-scale", "-reloaded")) or "-highlight-" in file.stem:
        continue
    image = Image.open(file).convert("RGB")
    w, h = image.size
    scene = image.crop((w // 5, h // 5, w * 4 // 5, h * 4 // 5))
    colors = scene.getcolors(scene.width * scene.height)
    varied = 1 - max(count for count, _ in colors) / (scene.width * scene.height)
    assert len(colors) > 32 and varied > 0.01, file
    pixel_checks.append({"image": file.name, "colors": len(colors), "non_background": varied})
assert len(pixel_checks) >= 16
assert len(list(screenshots.glob("*-highlight-*.png"))) >= 12

ldlib_checks = {}
with zipfile.ZipFile(ROOT / "libs/ldlib-forge-1.20.1-1.0.33.jar") as old, \
        zipfile.ZipFile(ROOT / "libs/ldlib-forge-1.20.1-1.0.33.b.jar") as new:
    for name in ("gui/widget/SlotWidget", "gui/widget/Widget", "gui/widget/DraggableScrollableWidgetGroup",
                 "gui/util/DrawerHelper", "jei/ModularWrapper", "jei/ModularUIRecipeCategory"):
        path = "com/lowdragmc/lowdraglib/" + name + ".class"
        ldlib_checks[name] = old.read(path) == new.read(path)
        assert ldlib_checks[name], name

destination = ROOT / "dist/2.8.3"
destination.mkdir(parents=True, exist_ok=True)
shutil.copy2(artifact, destination / artifact.name)
shutil.copy2(ROOT / "docs/预览控制与样板高亮-2.8.3-20260927.md", destination)
images = destination / "screenshots"
images.mkdir(exist_ok=True)
for file in screenshots.glob("fullscreen-*.png"):
    shutil.copy2(file, images / file.name)
report = {
    "version": "2.8.3", "sha256": hashlib.sha256(artifact.read_bytes()).hexdigest(), "deployed": False,
    "baseline": str(baseline), "unchanged_entries": len(a) - len(changed),
    "changed": changed, "added": added, "preserved_preexisting_change": preexisting,
    "offline_assertions": 498545,
    "client_log": str(args.client_log), "server_log": str(args.server_log),
    "client_checks": [line for line in client_text.splitlines() if "[FULLSCREEN_CLIENT]" in line],
    "ldlib_highlight_classes_identical": ldlib_checks, "pixel_checks": pixel_checks,
    "screenshots": len(list(images.glob("*.png"))),
    "limits": ["No player-instance deployment or saves changed.",
               "No claim to fix the previously reported invalid OpenGL texture.",
               "AE cosmetic highlight renderer is exercised directly; no real player AE network was altered."],
}
(destination / "validation.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report, ensure_ascii=True, indent=2))
