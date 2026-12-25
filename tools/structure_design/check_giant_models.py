"""Check the actual machine inventory before packaging. No client, GL or third-party imports."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
from pathlib import Path
import re
import struct
import sys

ROOT = Path(__file__).resolve().parents[2]
CATALOG = Path("src/audit/resources/giant-machines.json")
ASSETS = Path("src/main/resources/assets/gtl_enhancedcore")
DATA = Path("src/main/resources/data/gtl_enhancedcore")
JAVA = Path("src/main/java/com/gtl/enhancedcore")
# This is the closed list of pre-existing blueprints without formed art. A new structure,
# including a small one, joins the catalog as "blocks" until it receives an attachment.
# The old gtceu:nano_core has no active layout. Its live successor is nano_forge_series tier 4.
OTHER_PATTERNS = set("""
bxjljzstructure extreme_reactor hadron_catalytic_refinery ivsijiantao l_v_wireless_charger
m_v_wireless_charger ore_plant overlimit_crafting_storage plasma_machine_tool plus_factory
quantum_mass_spectrum_array retired_light_hunter steam_platform superconducting_fusion_assembler
zzkzgc gtl/lucid_etchdreamer_preview_panel gtl/nano_core
""".split())
OTHER_PROGRAMS = {"astral_wings", "wireless_field", "builder_blocks", "celestial_core",
                  "celestial_light", "singularity"}
FORMATS = {b"DCM1", b"SHM1", b"UHM1", b"LF01", b"CAL2", b"ORE2"}
VOLUMES = {b"FCT1", b"CTV1", b"ACV1", b"DCV1", b"IQM1", b"OCV2", b"SHV1"}
ID = re.compile(r"[a-z0-9_]+:[a-z0-9_]+")
KEY = re.compile(r"[a-z0-9_]+")
PATH = re.compile(r"[a-zA-Z0-9_]+(?:/[a-zA-Z0-9_]+)*")


def require(condition, explanation):
    if not condition:
        raise ValueError(explanation)


def names(record, field, *, required=False):
    values = record.get(field, [])
    require(isinstance(values, list) and (not required or values), f"{field}: expected a nonempty array")
    require(all(isinstance(v, str) and KEY.fullmatch(v) for v in values), f"{field}: invalid resource name")
    require(len(values) == len(set(values)), f"{field}: duplicate")
    return values


def load_catalog(root):
    entries = json.loads((root / CATALOG).read_text("utf-8"))
    require(isinstance(entries, list) and entries, "Expected at least one registered machine")
    fields = {"id","route","pattern","externalPattern","renderer","anchor","marker","nativeFallback",
              "models","shaders","optical","collision","lightOnly","levels","variants"}
    paths = set()
    for row in entries:
        require(isinstance(row, dict), "Invalid catalog row")
        rid = row.get("id", "")
        require(not set(row) - fields, f"{rid}: unknown catalog fields {sorted(set(row)-fields)}")
        require(("pattern" in row) != ("externalPattern" in row), f"{rid}: use one source of block geometry")
        require("levels" not in row or "variants" not in row, f"{rid}: ambiguous stage and shape selectors")
        if "nativeFallback" in row:
            require(rid == "gtceu:electric_implosion_compressor" and row["nativeFallback"] == [2,0,4],
                    f"{rid}: native-layout fallback must match the known upstream controller")
        if "lightOnly" in row:
            require(row["lightOnly"] is True, f"{rid}: lightOnly is a boolean opt-in")
        if "variants" in row:
            require(type(row["variants"]) is int and row["variants"] > 1, f"{rid}: invalid shape count")
        require(ID.fullmatch(rid), f"{rid}: expected namespace:path")
        name = rid.split(":")[1]
        require(name not in paths, f"{rid}: duplicate or ambiguous client selector")
        paths.add(name)
    return entries


def mesh_header(path):
    with gzip.open(path, "rb") as stream:
        raw = stream.read(10)
    require(len(raw) == 10 and raw[:4] in FORMATS, f"unrecognised mesh header in {path.name}")
    if raw[:4] == b"SHM1":
        count, fixed, tracks = struct.unpack(">HHH", raw[4:])
        require(0 < count and fixed <= count, f"{path.name}: invalid SHM groups {fixed}/{count}")
        return count
    return 0


def shape(path, anchor, marker):
    with gzip.open(path, "rb") as stream:
        dims = tuple(map(int, stream.readline(80).split()))
        require(len(dims) == 3 and min(dims) > 0, f"invalid blueprint dimensions {dims}")
        require(all(x < n for x, n in zip(anchor, dims)), f"controller {anchor} outside {dims}")
        require(isinstance(marker, str) and len(marker) == 1 and marker.isascii() and not marker.isspace(),
                "marker must be the controller's unique ASCII symbol")
        w, h, d = dims
        x, y, z = anchor
        grid = stream.read()
        # Each pattern is serialized in Z/Y/X order including the literal empty spaces.
        stride = w + 1
        require(len(grid) in (stride*h*d, stride*h*d - 1) and grid.count(b"\n") == len(grid) // stride
                and not grid[w::stride].strip(b"\n"), f"{path.name}: malformed row count or width")
        offset = (z*h+y)*stride + x
        require(grid[offset:offset+1] == marker.encode("ascii") and grid.count(marker.encode("ascii")) == 1,
                f"{path.name}: marker {marker!r} does not identify the GT controller at {anchor}")


def fitting(stream, path, name, levels):
    require(stream.read(32) == hashlib.sha256(path.read_bytes()).digest(),
            f"{name}: solid fitting was generated for a different mesh, run metals/fittings.py")
    def take(fmt):
        return struct.unpack(">" + fmt, stream.read(struct.calcsize(">" + fmt)))
    def skip(size):
        require(len(stream.read(size)) == size, f"{name}: truncated contact data")
    count, = take("H")
    require(0 < count <= 2048, f"{name}: invalid contact zones")
    for _ in range(count):
        stage, air = take("BH")
        require(1 <= stage <= levels, f"{name}: out-of-stage contact")
        skip(air * 6)
        skip(take("B")[0] * 6)
        bodies, = take("H")
        require(0 < bodies <= 512, f"{name}: invalid body count")
        for _ in range(bodies):
            kind, rate, frames = take("BhH")
            require(0 <= kind <= 10 and (2 <= frames <= 4096 if kind in (1, 2, 9, 10) else frames == 0),
                    f"{name}: invalid motion track")
            skip(frames * (48 if kind == 1 else 40 if kind in (9, 10) else 4))
            magic, pages = take("4sH")
            require(magic == b"CTV1" and pages > 0, f"{name}: empty contact volume")
            skip(515 * pages)
    require(not stream.read(1), f"{name}: unexpected trailing data")


def program(shaders, key, optical):
    core = shaders / "core"
    desc = json.loads((core / f"{key}.json").read_text("utf-8"))
    def stage(side, ext):
        other = desc[side].removeprefix("gtl_enhancedcore:")
        require(KEY.fullmatch(other), f"{key}: unsupported {side} {other}")
        return (core / (other + ext)).read_text("utf-8")
    v, f = stage("vertex", ".vsh"), stage("fragment", ".fsh")
    uniforms = {u["name"]: u for u in desc.get("uniforms", [])}
    units = {s["name"] for s in desc.get("samplers", [])}
    require(len(uniforms) == len(desc.get("uniforms", [])) and len(units) == len(desc.get("samplers", [])),
            f"{key}: duplicate uniform or sampler")
    opt = uniforms.get("OpticalSurface")
    uses = bool(re.search(r"uniform\s+float\s+OpticalSurface\s*;", f))
    require(uses == optical and uses == (opt is not None), f"{key}: OpticalSurface mismatch in catalog/JSON/fragment")
    if uses:
        require(opt.get("type") == "float" and opt.get("count") == 1 and opt.get("values") == [1],
                f"{key}: OpticalSurface defaults to 1 outside the machine target")
        require(len(re.findall(r"\bOpticalSurface\b", re.sub(r"//[^\n]*|/\*.*?\*/", "", f, flags=re.S))) >= 2,
                f"{key}: OpticalSurface is never written")
    if "industrial_metal.glsl" in f:
        require({"AlloyEnvironment", "AlloyRelief"} <= units and "FinishReady" in uniforms,
                f"{key}: incomplete shared-metal binding")
        for t, name in (("vec4", "stockPoint"), ("vec3", "stockNormal"), ("vec3", "stockSurface")):
            require(re.search(rf"\bout\s+{t}\s+{name}\b", v) and re.search(rf"\b{name}\s*=", v),
                    f"{key}: no {name} in the vertex stage")
    for inc in re.findall(r"#moj_import\s+<gtl_enhancedcore:([^>]+)>", v + f):
        require((shaders / "include" / inc).is_file(), f"{key}: missing {inc}")
    return {desc["vertex"].split(":")[-1]+".vsh", desc["fragment"].split(":")[-1]+".fsh"}


def validate(root=ROOT):
    entries = load_catalog(root)
    forms = root / ASSETS / "models/formed"
    shaders = root / ASSETS / "shaders"
    collision = root / DATA / "collision"
    patterns = root / DATA / "structures"
    java = root / JAVA / "client/renderer"
    pass_source = (java / "GiantMachinePass.java").read_text("utf-8")
    require("OpticalSurface" in pass_source and "enhanced$beginMachines" in pass_source,
            "GiantMachinePass: missing primary material path")
    owners, patterns_seen, covered = {}, set(), set()
    checked, stages, sizes = {}, set(), {}
    errors = []
    models = {}
    for p in forms.rglob("*.gz"):
        if p.name in ("large_gas_collector.field.gz", "large_gas_collector.pose.gz"):
            continue  # optical and retired pose streams are not rigid meshes
        name = "large_gas_collector_far" if p.name == "large_gas_collector.far.bin.gz" else p.name.split(".")[0]
        require(name not in models, f"ambiguous mesh name {name}")
        models[name] = p
    for row in entries:
        rid = row["id"]
        try:
            route = row["route"]
            require(route in ("blocks", "materials", "uhm", "entity"), f"unknown route {route}")
            anchor = row.get("anchor")
            require(isinstance(anchor, list) and len(anchor) == 3 and all(type(x) is int and x >= 0 for x in anchor),
                    "anchor must contain the real GT center offsets in pattern order")
            if "pattern" in row:
                key = row["pattern"]
                require(PATH.fullmatch(key), "unsafe pattern name")
                shape(patterns / (key + ".pattern.gz"), anchor, row.get("marker"))
                patterns_seen.add(key)
            else:
                require(row.get("externalPattern") == rid.split(":")[0], "no blueprint or explicit externalPattern")
            if "levels" in row:
                require(type(row["levels"]) is int and row["levels"] >= 1, "invalid unlock count")
            meshes = names(row, "models", required=route != "blocks" and not row.get("lightOnly"))
            program_ids = names(row, "shaders", required=route == "materials")
            optical = names(row, "optical")
            require(set(optical) <= set(program_ids), "optical must be a subset of shaders")
            if route == "blocks":
                require(not (meshes or program_ids or row.get("lightOnly") or row.get("collision") or row.get("renderer")),
                        "blocks may not bypass the formed-machine checks")
                continue
            renderer = row["renderer"]
            require(PATH.fullmatch(renderer) and (java / (renderer+".java")).is_file(),
                    f"missing renderer {renderer}")
            if route == "materials":
                lgc_route = rid == "gtceu:large_gas_collector" and renderer == "Lgc1Renderer" and (root / JAVA / "mixin/lgc/Lgc1WorldMixin.java").is_file() and "Lgc1Dispatch.world" in (root / JAVA / "mixin/lgc/Lgc1WorldMixin.java").read_text("utf8")
                require(renderer.split("/")[-1] + "." in pass_source or lgc_route,
                        f"{renderer}: no submission path in GiantMachinePass")
            else:
                require(not program_ids, "use materials for dedicated GLSL")
            for k in meshes:
                require(k in models, f"missing model {k}")
                require(k not in owners, f"{k} already owned by {owners.get(k)}")
                owners[k] = rid
                sizes[k] = mesh_header(models[k])
            require(bool(row.get("lightOnly")) != bool(row.get("collision")),
                    "physical hardware requires collision resources; lightOnly is reserved for effects without meshes")
            if row.get("lightOnly"):
                require(not meshes and route == "materials", "lightOnly cannot hide solid geometry")
            masks = row.get("collision", [])
            require(isinstance(masks, list), "collision must list the actual files")
            expected_fittings = {k+".fit.gz" for k in meshes}
            if any(fn.endswith(".fit.gz") for fn in masks):
                require(set(masks) == expected_fittings, "need exactly one .fit.gz per equipped mesh")
            if len(meshes) > 1 and ("levels" in row or "variants" in row):
                require(len(meshes) == row.get("levels", row.get("variants")), "mesh count differs from stage or variant count")
            for fn in masks:
                require(re.fullmatch(r"[a-z0-9_]+\.[a-z0-9]+\.gz", fn) and fn not in covered,
                        f"unsafe or duplicate collision file {fn}")
                with gzip.open(collision / fn) as stream:
                    signature = stream.read(4)
                    require(signature in VOLUMES or (rid=="gtceu:large_gas_collector" and signature==b"LGC1" and fn=="lgc1.contact.gz"), f"unknown collision format {fn}")
                    require((signature == b"FCT1") == fn.endswith(".fit.gz"), f"{fn}: wrong fitting format")
                    if signature == b"FCT1":
                        fitting(stream, models[fn.split(".")[0]], fn, row.get("levels", 1))
                tracked = re.fullmatch(r"(.+)_moving_(\d+)\.bin\.gz", fn)
                if tracked:
                    require(tracked[1] in meshes and int(tracked[2]) < sizes[tracked[1]], f"invalid group {fn}")
                covered.add(fn)
            for key in program_ids:
                if key not in checked:
                    stages.update(program(shaders, key, key in optical))
                    checked[key] = key in optical
                require(checked[key] == (key in optical), f"{key}: inconsistent shared optical flag")
        except (OSError, ValueError, KeyError, TypeError, EOFError, struct.error) as exc:
            errors.append(f"{rid}: {exc}")
    def unowned(kind, extras):
        if extras:
            errors.append(f"{kind}: unregistered in {CATALOG}: " + ", ".join(sorted(extras)))
    actual = {p.relative_to(patterns).as_posix().removesuffix(".pattern.gz")
              for p in patterns.rglob("*.pattern.gz")
              if p.relative_to(patterns).parts[0] not in ("hollow", "legacy", "native-hollow-cache")}
    unowned("structure", actual - patterns_seen - OTHER_PATTERNS)
    unowned("formed mesh", models.keys() - owners.keys() - {"astral_wings"})
    unowned("unexpected mesh format", {f.name for f in forms.rglob("*")
                                       if f.is_file() and f.suffix not in (".json", ".gz")})
    unowned("collision", {p.name for p in collision.glob("*.gz")} - covered)
    core = shaders / "core"
    unowned("program", {p.stem for p in core.glob("*.json")} - checked.keys() - OTHER_PROGRAMS)
    stage_keys = {k + ext for k in OTHER_PROGRAMS | {"celestial_depth"} for ext in (".vsh", ".fsh")}
    unowned("shader stage", {p.name for p in core.glob("*") if p.suffix in (".vsh",".fsh")} - stages - stage_keys)
    if errors:
        raise ValueError("\n".join(errors))
    print(f"Giant models: {len(entries)} controllers, {len(owners)} meshes, {len(covered)} collision files,"
          f" {len(checked)} programs, {sum(checked.values())} optical. Static checks only.")
    return entries


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--list", action="store_true", help="show the machine IDs and render routes")
    args = parser.parse_args()
    try:
        entries = validate()
        if args.list:
            for row in entries:
                print(row["id"], row["route"])
    except (ValueError, OSError, KeyError, TypeError) as e:
        print("Giant machine contract failed:", e, sep="\n", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
