"""Package 2.7.8 only with completed native server, JEI client and terminal regressions."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--server", type=Path, required=True)
parser.add_argument("--client", type=Path, required=True)
parser.add_argument("--terminal", type=Path, required=True)
parser.add_argument("--build", type=Path, required=True)
args = parser.parse_args()
paths = {"server": args.server, "client": args.client, "terminal": args.terminal, "build": args.build}
logs = {name: path.read_text(encoding="utf-8", errors="replace") for name, path in paths.items()}
assert "[STEAM_LAMP_AUDIT] server_checks=PASS" in logs["server"]
assert logs["server"].count("partial_stale_simulate_capacity_disabled=OK") == 3
assert logs["server"].count("zero_one_two_maintenance_energy_requirement=OK") == 2
assert "[LAMP_CLIENT] COMPLETE" in logs["client"]
assert "focused_recipe_lookups=256" in logs["client"]
assert "materials=gtl_enhancedcore:infinity_singularity_compressor" in logs["client"]
assert "materials=gtl_enhancedcore:dragon_field_proliferation_core" in logs["client"]
assert "[LAMP_AUDIT] COMPLETE" in logs["terminal"]
assert "actual_lamp_placements=1280" in logs["terminal"]
assert "BUILD SUCCESSFUL" in logs["build"]
for text in logs.values():
    assert not re.search(r"\[(?:STEAM_LAMP_AUDIT|LAMP_CLIENT|LAMP_AUDIT)\] FAIL", text)
    assert "Mixin apply failed" not in text
for name in ("server", "terminal"):
    assert "Stopping server" in logs[name]
jar = ROOT / "build/libs/GTL-Enhancedcore-2.7.8.jar"
digest = hashlib.sha256(jar.read_bytes()).hexdigest()
audit = json.loads((ROOT / "build/reports/artifact-audit.json").read_text(encoding="utf-8"))
assert audit["sha256"] == digest
for fixture in ("runtime-20260925", "preview-client"):
    assert hashlib.sha256((ROOT / "_audit" / fixture / "mods" / jar.name).read_bytes()).hexdigest() == digest
destination = ROOT / "dist/2.7.8"
destination.mkdir(parents=True, exist_ok=True)
report = {
    "version": "2.7.8", "sha256": digest, "deployed": False,
    "offline_assertions": int(re.search(r"Regression suite passed: (\d+) assertions", logs["build"])[1]),
    "artifact_audit": audit,
    "validation": {
        "lamp_registered_color_border_items": 32,
        "lamp_configurations_per_item": 8,
        "jei_focused_recipe_lookups": 256,
        "native_terminal_placements": 1280,
        "steam_stocking_routes": 3,
        "full_production_elevators": 2,
    },
    "logs": {name: {
        "path": str(path.resolve()), "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
        "results": [line for line in logs[name].splitlines()
                    if re.search(r"\[(?:STEAM_LAMP_AUDIT|LAMP_CLIENT|LAMP_AUDIT)\]", line)]
    } for name, path in paths.items()},
    "limits": [
        "The ME extraction audit attaches real native hatch handlers to the steam controller explicitly.",
        "JEI and AE pattern checks use runtime APIs; not a manual mouse-driven test of every third-party screen.",
        "Steam persistence tested by block-entity NBT save/load, not a long-running public server soak.",
        "No global AE NBT equality changes or automatic rewriting of old lamp patterns.",
        "The upstream partial-recipe handler is not globally replaced for other machines.",
    ],
}
shutil.copy2(jar, destination / jar.name)
shutil.copy2(ROOT / "docs/蒸汽灯NBT与太空电梯-2.7.8-20260927.md", destination / "README.md")
(destination / "SHA256.txt").write_text(f"{digest}  {jar.name}\n", encoding="ascii")
(destination / "validation.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({"release": str(destination), "sha256": digest, "deployed": False}))
