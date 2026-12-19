"""Launch an isolated offline-name client. Never deploys into the installed player instance."""
import argparse
import atexit
from contextlib import contextmanager, ExitStack
import ctypes
from ctypes import wintypes
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import tomllib
import uuid
import zipfile
from memory_client import DEFAULT_JAVA, compile_agent
sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[1]
SOURCE = Path(r"C:\Minecraft\.minecraft\versions\GregTech Leisure-Enhanced")
MINECRAFT = SOURCE.parents[1]
TARGET = ROOT / "_audit/preview-client"



def require_direct(path):
    """No directory aliases, junctions or linked mutable files in audit inputs/outputs."""
    if path.resolve() != path or path.is_symlink():
        raise ValueError("Expected a direct path: " + str(path))
    if path.is_file() and path.stat().st_nlink != 1:
        raise ValueError("Expected an independent file: " + str(path))
    return path


def fresh_target(root, template, run_id):
    if not re.fullmatch("[0-9a-f]{32}", run_id):
        raise ValueError("Invalid client-run ID")
    suffix = template.relative_to(root)
    if suffix.parts[:1] != ("_audit",) or ".." in suffix.parts:
        raise ValueError("Not an isolated client template")
    parent = require_direct(root / "_audit" / "client-runs")
    run = parent / run_id
    run.mkdir(parents=True, exist_ok=False)
    target = require_direct(run / suffix)
    target.mkdir(parents=True, exist_ok=False)
    return target


def verify_mute(target):
    options_path = require_direct(require_direct(target) / "options.txt")
    lines = options_path.read_text(encoding="utf-8").splitlines()
    entries = [line for line in lines if line.lstrip().lstrip("\ufeff").strip().partition(":")[0].strip()
               == "soundCategory_master"]
    if entries != ["soundCategory_master:0.0"]:
        raise ValueError("Refusing a client without exactly one soundCategory_master:0.0")
    return entries[0]


def check_game_args(arguments, target):
    roots = [i for i, arg in enumerate(arguments) if arg.split("=", 1)[0].lower() == "--gamedir"]
    if len(roots) != 1 or arguments[roots[0]:roots[0] + 2] != ["--gameDir", str(target)]:
        raise ValueError("Client manifest must target only this fresh game directory")
    if any(arg.lower().startswith(("--quickplay", "--server", "--world", "--fullscreen")) for arg in arguments):
        raise ValueError("Refusing inherited world, server or fullscreen arguments")


def check_hidden(jar, property_name):
    with zipfile.ZipFile(jar) as archive:
        manifest = archive.read("META-INF/MANIFEST.MF").decode("utf-8").splitlines()
        mixins = json.loads(archive.read("enhancedcore_audit.mixins.json"))
        hidden = archive.read("com/gtl/enhancedcore/audit/mixin/HiddenAuditWindowMixin.class")
    if ("MixinConfigs: enhancedcore_audit.mixins.json" not in manifest
            or mixins.get("required") is not True or "HiddenAuditWindowMixin" not in mixins.get("client", [])
            or b"glfwHideWindow" not in hidden or ("gtl.enhancedcore." + property_name).encode() not in hidden):
        raise ValueError("No verified hidden window for this mode. Use --prepare-only instead.")


def disable_early_window(target):
    config = require_direct(target / "config/fml.toml")
    config.parent.mkdir(parents=True, exist_ok=True)
    original = config.read_text(encoding="utf-8") if config.exists() else ""
    # Set the root key, never a similarly named entry inside a TOML table.
    if "earlyWindowControl" in tomllib.loads(original):
        updated = re.sub(r"(?m)^([ \t]*earlyWindowControl[ \t]*=[ \t]*)true(?=[ \t]*(?:#.*)?$)",
                         r"\g<1>false", original, count=1)
    else:
        updated = "earlyWindowControl = false\n" + original
    if tomllib.loads(updated).get("earlyWindowControl") is not False:
        raise ValueError("Cannot disable Forge's early window for this isolated run")
    config.write_text(updated, encoding="utf-8")


def valid_tip_receipt(directory, run_id, candidate_sha):
    if (directory / "FAIL.json").exists() or directory.name != run_id:
        return False
    if require_direct(directory / "AUDIT_STARTED").read_text(encoding="utf-8") != run_id:
        return False
    result = json.loads(require_direct(directory / "COMPLETE.json").read_text(encoding="utf-8"))
    if not isinstance(result, dict):
        return False
    locales = result.get("locales")
    return (result.get("status") == "COMPLETE" and result.get("mode") == "functional-tips"
            and result.get("runId") == run_id and result.get("productionSha256") == candidate_sha
            and result.get("noWorldOpened") is True and result.get("titleScreenVerified") is True
            and result.get("configuredHeap") == "4G" and result.get("failures") == []
            and result.get("shiftKeyboard") == "NOT_RUN" and result.get("expandedValidation") == "LOGIC_ONLY"
            and isinstance(locales, list) and all(isinstance(locale, dict) for locale in locales)
            and [locale.get("locale") for locale in locales] == ["zh_cn", "en_us", "zh_cn"])


def verified_core(root):
    manifest = json.loads((root / "gradle/local-dependencies.json").read_text(encoding="utf-8"))
    matches = [name for name in manifest["implementation"] if name.startswith("gtlcore-")]
    if len(matches) != 1 or not re.fullmatch(r"gtlcore-[\w.-]+\.jar", matches[0]):
        raise ValueError("Exactly one project GTLCore pin is required")
    return root / "libs" / matches[0]


current_version = next(line.split("=", 1)[1] for line in (ROOT / "gradle.properties").read_text().splitlines()
                       if line.startswith("modVersion="))
parser = argparse.ArgumentParser()
parser.add_argument("--jar", default=f"build/libs/GTL-Enhancedcore-{current_version}.jar")
parser.add_argument("--audit-jar", default=f"build/libs/GTL-Enhancedcore-{current_version}-audit-runtime.jar")
parser.add_argument("--expected-sha256", help="Refuse a production jar with a different SHA-256")
parser.add_argument("--prepare-only", action="store_true", help="Stage isolated inputs without starting Java")
parser.add_argument("--timeout", type=int, default=900)
parser.add_argument("--heap", help="Client heap; defaults to 6G, functional tips requires 4G")
parser.add_argument("--stellar", action="store_true")
parser.add_argument("--lamps", action="store_true")
parser.add_argument("--fullscreen", action="store_true")
parser.add_argument("--coil-debug-tool", action="store_true", help="Check registries/coils at the title screen; no world")
parser.add_argument("--lucid-jei", action="store_true", help="Open the lucid JEI structure page in an isolated world")
parser.add_argument("--functional-tips", action="store_true", help="Check real tooltip builders and language reloads at the title screen; 4G, no world")
parser.add_argument("--pattern-generator", action="store_true", help="Render the actual pattern-generator widgets in an isolated client; no player world")
parser.add_argument("--pattern-server", help="Connect the isolated pattern-generator client to a disposable local server")
parser.add_argument("--fullscreen-machines", help="Comma-separated machine IDs for the fullscreen/palette audit")
args = parser.parse_args()
if args.pattern_server and (not args.pattern_generator or not re.fullmatch(r"127\.0\.0\.1:\d{1,5}", args.pattern_server)):
    parser.error("--pattern-server requires --pattern-generator and a loopback endpoint")
if args.functional_tips:
    if any((args.stellar, args.lamps, args.fullscreen, args.coil_debug_tool, args.fullscreen_machines, args.lucid_jei, args.pattern_generator)):
        parser.error("--functional-tips cannot run another client probe at the same time")
    if args.heap is not None and args.heap.upper() != "4G":
        parser.error("--functional-tips requires --heap 4G")
    TARGET = ROOT / "_audit/player-facing-tips-20261001/client"
args.heap = "4G" if args.functional_tips else args.heap or "6G"
if args.lucid_jei and args.pattern_generator:
    parser.error("Choose only one isolated world fixture")
if args.coil_debug_tool:
    TARGET = ROOT / "_audit/coil-debug-tool-client"
if args.lucid_jei:
    TARGET = ROOT / "_audit/lucid-jei-client-20261007"
if args.pattern_generator:
    TARGET = ROOT / "_audit/pattern-generator-client-20261002"
    server_fixture = require_direct(ROOT / "_audit/pattern-generator-20261002/runtime")
    require_direct(server_fixture / "server.properties")
    if not (server_fixture / "server.properties").is_file():
        parser.error("The isolated server fixture must have produced a disposable world first")
    server_properties = (server_fixture / "server.properties").read_text(encoding="utf-8")
    world_name = next((line.split("=", 1)[1] for line in server_properties.splitlines()
                       if line.startswith("level-name=")), None)
    if (not world_name or Path(world_name).name != world_name or world_name.endswith((" ", "."))
            or ":" in world_name or Path(world_name).is_reserved()):
        parser.error("The isolated server world name is invalid")
    world_source = require_direct(server_fixture / world_name)
    require_direct(world_source / "level.dat")
    for filename in ("settings.nbt", "state-only.bin", "state-ten-columns.bin", "preset-file.bin", "preset-preview.bin"):
        if not require_direct(server_fixture / ("pattern-generator-" + filename)).is_file():
            parser.error("Missing disposable pattern-generator input: " + filename)
    if not world_source.is_dir() or not (world_source / "level.dat").is_file():
        parser.error("The isolated server world has not been saved")

def mod_ids(path):
    with zipfile.ZipFile(path) as archive:
        if "META-INF/mods.toml" not in archive.namelist():
            return set()
        metadata = archive.read("META-INF/mods.toml").decode("utf-8", errors="replace")
    return {mod['modId'] for mod in tomllib.loads(metadata).get('mods', [])}


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()

production_jar = (ROOT / args.jar).resolve()
audit_jar = (ROOT / args.audit_jar).resolve()
if not production_jar.is_file() or not audit_jar.is_file():
    parser.error("Both production and audit runtime jars must already exist")
property_name = "lucidJeiAudit" if args.lucid_jei else "patternGeneratorAudit" if args.pattern_generator else "functionalTipsAudit" if args.functional_tips else "coilDebugAudit" if args.coil_debug_tool else "fullscreenAudit" if args.fullscreen else "lampAudit" if args.lamps else "stellarAudit" if args.stellar else "previewAudit"
if not args.prepare_only:
    try:
        check_hidden(audit_jar, property_name)
    except (KeyError, ValueError, zipfile.BadZipFile) as error:
        parser.error(f"Cannot verify a hidden client for {property_name}: {error}")
production_sha256 = sha256(production_jar)
if args.expected_sha256 and production_sha256 != args.expected_sha256.strip().lower():
    parser.error(f"Production SHA-256 mismatch: {production_sha256}")
if args.functional_tips:
    with zipfile.ZipFile(audit_jar) as archive:
        required_probe = "com/gtl/enhancedcore/audit/TooltipClientChecks.class"
        if required_probe not in archive.namelist():
            parser.error("Rebuild auditRuntimeJar and reobfAuditRuntimeJar: TooltipClientChecks is missing")
        probe_requires_native_pages = b"nativePages" in archive.read(required_probe)
        hidden = archive.read("com/gtl/enhancedcore/audit/mixin/HiddenAuditWindowMixin.class")
        if b"gtl.enhancedcore.functionalTipsAudit" not in hidden:
            parser.error("Rebuild the audit jar: the functional-tips hidden-window property is missing")
    with zipfile.ZipFile(production_jar) as archive:
        for name in ("TooltipPolicy", "MachineTooltips"):
            if f"com/gtl/enhancedcore/common/util/{name}.class" not in archive.namelist():
                parser.error(f"Selected production jar lacks {name}")
        if probe_requires_native_pages and b"nativePages" not in archive.read("com/gtl/enhancedcore/common/util/TooltipPolicy.class"):
            parser.error("The audit probe requires TooltipPolicy.nativePages; rebuild the production jar and use a consistent pair")
run_id = uuid.uuid4().hex
linked_inputs = []
TARGET = fresh_target(ROOT, TARGET, run_id)
result_dir = TARGET / "runs" / run_id if args.functional_tips else TARGET
if args.functional_tips:
    result_dir.mkdir(parents=True, exist_ok=False)
print(f"Isolated client runId={run_id}, target={TARGET}, results={result_dir}", flush=True)
running_path = TARGET / "RUNNING.json"
if args.functional_tips and running_path.exists():
    parser.error("A functional-tips run is already active; inspect RUNNING.json before reusing this target")
if args.functional_tips:
    try:
        with running_path.open("x", encoding="utf-8") as running:
            json.dump({"runId": run_id, "pid": None, "stage": "PREPARING"}, running)
    except FileExistsError:
        parser.error("Another functional-tips preparation acquired this target")

    def release_run_lock():
        if running_path.exists():
            assert running_path.resolve().is_relative_to(TARGET.resolve())
            if json.loads(running_path.read_text(encoding="utf-8")).get("runId") == run_id:
                running_path.unlink()

    atexit.register(release_run_lock)

def archive_inside(path, group):
    assert path.resolve().is_relative_to(TARGET.resolve()), path
    relative = path.relative_to(TARGET)
    destination = TARGET / group / str(time.time_ns()) / relative
    assert destination.resolve().is_relative_to(TARGET.resolve()), destination
    destination.parent.mkdir(parents=True, exist_ok=True)
    path.rename(destination)

def link_read_input(source, destination):
    assert source.is_file(), source
    assert destination.resolve().is_relative_to(TARGET.resolve()), destination
    destination.parent.mkdir(parents=True, exist_ok=True)
    if destination.exists() and not os.path.samefile(source, destination):
        archive_inside(destination, "previous-inputs")
    if not destination.exists():
        os.link(source, destination)
    assert os.path.samefile(source, destination), destination
    linked_inputs.append({"source": str(source), "target": str(destination), "sha256": sha256(source)})
    return destination

@contextmanager
def readonly_input_lease(path):
    if os.name != "nt":
        raise RuntimeError("Functional tips read-only jar leases require Windows")
    kernel = ctypes.WinDLL("kernel32", use_last_error=True)
    kernel.CreateFileW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD, ctypes.c_void_p,
                                  wintypes.DWORD, wintypes.DWORD, wintypes.HANDLE]
    kernel.CreateFileW.restype = wintypes.HANDLE
    kernel.CloseHandle.argtypes = [wintypes.HANDLE]
    kernel.CloseHandle.restype = wintypes.BOOL
    handle = kernel.CreateFileW(str(path.resolve()), 0x80000000, 0x00000001, None, 3, 0x00000080, None)
    if handle == wintypes.HANDLE(-1).value:
        raise ctypes.WinError(ctypes.get_last_error())
    try:
        yield
    finally:
        kernel.CloseHandle(handle)

if args.pattern_generator and not args.pattern_server:
    world_target = TARGET / "saves" / world_name
    assert world_target.resolve().is_relative_to((TARGET / "saves").resolve())
    if world_target.exists():
        archive_inside(world_target, "previous-pattern-generator-worlds")
    world_target.parent.mkdir(parents=True, exist_ok=True)
    for child in world_source.rglob("*"):
        require_direct(child)
    shutil.copytree(world_source, world_target)
    if not (world_target / "level.dat").is_file():
        parser.error("The disposable GUI audit world copy is incomplete")
if args.lucid_jei:
    world_name = "lucid-jei-audit"
    world_target = TARGET / "saves" / world_name
    if world_target.exists():
        archive_inside(world_target, "previous-worlds")
    world_target.mkdir(parents=True)
    # Only world settings are copied; no player data, chunks or structures enter the fixture.
    settings_source = require_direct(ROOT / "_audit/lucid-jei-fixture/level.dat")
    if not settings_source.is_file():
        parser.error("Missing synthetic fixture settings: " + str(settings_source))
    shutil.copy2(settings_source, world_target / "level.dat")
if args.functional_tips:
    saves = TARGET / "saves"
    assert saves.resolve().is_relative_to(TARGET.resolve())
    if saves.exists() and any(saves.iterdir()):
        parser.error("The title-only functional-tips target must not contain worlds")
screenshots = TARGET / "screenshots"
if screenshots.exists():
    archive = TARGET / "previous-screenshots" / str(time.time_ns())
    assert screenshots.resolve().is_relative_to(TARGET.resolve())
    assert archive.resolve().is_relative_to(TARGET.resolve())
    archive.parent.mkdir(exist_ok=True)
    screenshots.rename(archive)
for name in ("config", "defaultconfigs", "kubejs", "ldlib", "packmenu", "patchouli_books"):
    destination = TARGET / name
    assert destination.resolve().is_relative_to(TARGET.resolve()), destination
    if not destination.exists() and (SOURCE / name).exists():
        shutil.copytree(SOURCE / name, destination)
# Refresh the upstream YAML snapshot in this isolated directory; obsolete Enhancedcore preview
# options are not used by GTLCore's ConfigHolder.INSTANCE.multiblockPreview.
preview_validation = args.fullscreen or not any((args.functional_tips, args.stellar, args.lamps, args.coil_debug_tool, args.pattern_generator))
preview_config = SOURCE / "config/gtlcore.yaml"
config_receipt = None
if preview_validation:
    if not preview_config.is_file():
        parser.error("Missing upstream preview configuration: " + str(preview_config))
    target_config = TARGET / "config/gtlcore.yaml"
    target_config.parent.mkdir(parents=True, exist_ok=True)
    if target_config.exists():
        archive_inside(target_config, "previous-configs")
    shutil.copy2(preview_config, target_config)
    config_receipt = {"source": str(preview_config), "snapshot": str(target_config), "sha256": sha256(target_config),
                      "runtimeOptions": "ConfigHolder.INSTANCE.multiblockPreview"}

source_core_jars = [jar for jar in (SOURCE / "mods").glob("*.jar") if "gtlcore" in mod_ids(jar)]
expected_core = verified_core(ROOT)
if len(source_core_jars) != 1 or not expected_core.is_file():
    parser.error("Exactly one installed GTLCore and the project-pinned artifact are required")
source_core = source_core_jars[0]
expected_core_sha = sha256(expected_core)
if sha256(source_core) != expected_core_sha:
    parser.error("Installed GTLCore differs from the project-pinned dependency")

mods = TARGET / "mods"
mods.mkdir(exist_ok=True)
assert mods.resolve().is_relative_to(TARGET.resolve())
if args.functional_tips:
    for previous in mods.glob("*.jar"):
        archive_inside(previous, "previous-jars")
else:
    # Old fix2 hard links remain in reused fixtures unless the shared mod ID is refreshed.
    for previous in mods.glob("*.jar"):
        if "gtlcore" in mod_ids(previous):
            archive_inside(previous, "previous-jars")
for source in (SOURCE / "mods").glob("*.jar"):
    if source.name.lower().startswith(("gtl-enhancedcore-", "gtl-shcore-", "shcore-")):
        continue
    if args.functional_tips:
        with zipfile.ZipFile(source) as archive:
            metadata = archive.read("META-INF/mods.toml").decode("utf-8", errors="replace") if "META-INF/mods.toml" in archive.namelist() else ""
        if re.search(r'\bmodId\s*=\s*["\'](?:gtl_enhancedcore|enhancedcore_audit)["\']', metadata):
            continue
    destination = mods / source.name
    if args.functional_tips:
        link_read_input(source, destination)
    elif not destination.exists():
        os.link(source, destination)
core_targets = [jar for jar in mods.glob("*.jar") if "gtlcore" in mod_ids(jar)]
if len(core_targets) != 1 or sha256(core_targets[0]) != expected_core_sha:
    parser.error("Isolated GTLCore mod ID must be unique and match project-pinned")
(TARGET / "upstream-preview-inputs.json").write_text(json.dumps({
    "runId": run_id, "gtlcore": {"source": str(source_core), "snapshot": str(core_targets[0]), "sha256": expected_core_sha},
    "previewConfig": config_receipt, "playerWorldsCopied": False,
}, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(f"Isolated GTLCore dependency={source_core.name}, SHA256={expected_core_sha}", flush=True)
for previous in mods.glob("GTL-Enhancedcore-*.jar"):
    archive = TARGET / "previous-jars"
    archive.mkdir(exist_ok=True)
    previous.rename(archive / (str(time.time_ns()) + "-" + previous.name))
candidate_target = mods / production_jar.name
audit_target = mods / "enhancedcore-audit-runtime.jar"
if args.functional_tips:
    for destination in (candidate_target, audit_target):
        if destination.exists():
            archive_inside(destination, "previous-jars")
shutil.copy2(production_jar, candidate_target)
shutil.copy2(audit_jar, audit_target)
if sha256(candidate_target) != production_sha256:
    parser.error("Production jar changed while creating the isolated snapshot")
options = {
    "lang": "zh_cn", "onboardAccessibility": "false", "pauseOnLostFocus": "false", "maxFps": "60", "enableVsync": "false",
    "renderDistance": "4", "simulationDistance": "5" if args.functional_tips else "4",
    "guiScale": "3", "fullscreen": "false", "soundCategory_master": "0.0"
}
if args.stellar:
    options["renderDistance"] = "12"
(TARGET / "options.txt").write_text("\n".join(f"{k}:{v}" for k, v in options.items()) + "\n", encoding="utf-8")
verify_mute(TARGET)
disable_early_window(TARGET)
version = json.loads((SOURCE / "GregTech Leisure-Enhanced.json").read_text(encoding="utf-8"))
source_libraries = MINECRAFT / "libraries"
libraries = TARGET / "libraries" if args.functional_tips else source_libraries
natives = TARGET / "natives"
if not natives.exists():
    shutil.copytree(SOURCE / "GregTech Leisure-Enhanced-natives", natives)

def allowed(rules):
    if not rules:
        return True
    result = False
    for rule in rules:
        if rule.get("features"):
            continue
        platform = rule.get("os", {})
        if platform.get("name", "windows") != "windows" or platform.get("arch", "amd64") not in ("amd64", "x86_64"):
            continue
        result = rule["action"] == "allow"
    return result

classpath = []
for library in version["libraries"]:
    artifact = library.get("downloads", {}).get("artifact")
    if artifact and allowed(library.get("rules")):
        source_path = source_libraries / artifact["path"]
        assert source_path.resolve().is_relative_to(source_libraries.resolve()), source_path
        assert source_path.is_file(), source_path
        path = link_read_input(source_path, libraries / artifact["path"]) if args.functional_tips else source_path
        classpath.append(str(path))
base_client = SOURCE / "GregTech Leisure-Enhanced.jar"
if args.functional_tips:
    base_client = link_read_input(base_client, TARGET / "runtime" / base_client.name)
classpath.append(str(base_client))
substitutions = {
    "auth_player_name": "PreviewAudit", "version_name": "GregTech Leisure-Enhanced",
    "game_directory": str(TARGET), "assets_root": str(MINECRAFT / "assets"),
    "assets_index_name": version["assetIndex"]["id"],
    "auth_uuid": "765938f9fcb13bc5b9a0c4b481511111", "auth_access_token": "0",
    "clientid": "", "auth_xuid": "", "user_type": "legacy", "version_type": "release",
    "natives_directory": str(natives), "launcher_name": "isolated-audit", "launcher_version": "1",
    "classpath": os.pathsep.join(classpath), "library_directory": str(libraries), "classpath_separator": os.pathsep
}

def expand(argument):
    for key, value in substitutions.items():
        argument = argument.replace("${" + key + "}", value)
    assert "${" not in argument, argument
    return argument

def arguments(items):
    result = []
    for item in items:
        if isinstance(item, str):
            result.append(expand(item))
        elif allowed(item.get("rules")):
            values = item["value"] if isinstance(item["value"], list) else [item["value"]]
            result.extend(expand(value) for value in values)
    return result

game_arguments = arguments(version["arguments"]["game"])
check_game_args(game_arguments, TARGET)
if args.pattern_generator:
    game_arguments.extend(("--quickPlayMultiplayer", args.pattern_server) if args.pattern_server else ("--quickPlaySingleplayer", world_name))
if args.lucid_jei:
    game_arguments.extend(("--quickPlaySingleplayer", world_name))
if args.functional_tips:
    forge_versions = {}
    for option in ("--fml.mcVersion", "--fml.mcpVersion", "--fml.forgeVersion", "--fml.forgeGroup"):
        if option not in game_arguments or game_arguments.index(option) + 1 == len(game_arguments):
            parser.error("The Forge client manifest lacks " + option)
        forge_versions[option] = game_arguments[game_arguments.index(option) + 1]
    minecraft_version = forge_versions["--fml.mcVersion"]
    mcp_version = minecraft_version + "-" + forge_versions["--fml.mcpVersion"]
    forge_version = minecraft_version + "-" + forge_versions["--fml.forgeVersion"]
    forge_group = forge_versions["--fml.forgeGroup"].replace(".", "/")
    implicit_libraries = [f"net/minecraft/client/{mcp_version}/client-{mcp_version}-{kind}.jar"
                          for kind in ("srg", "extra")]
    implicit_libraries.append(f"{forge_group}/forge/{forge_version}/forge-{forge_version}-client.jar")
    implicit_libraries.extend(path.relative_to(source_libraries).as_posix()
                              for path in (source_libraries / forge_group).glob(f"*/{forge_version}/*.jar"))
    already_linked = {entry["source"] for entry in linked_inputs}
    for relative in dict.fromkeys(implicit_libraries):
        source_path = source_libraries / relative
        assert source_path.resolve().is_relative_to(source_libraries.resolve()), source_path
        if not source_path.is_file():
            parser.error("The Forge installer runtime library is missing: " + str(source_path))
        if str(source_path) in already_linked:
            continue
        link_read_input(source_path, libraries / relative)
version_jvm = arguments(version["arguments"]["jvm"])
if args.functional_tips:
    version_jvm = [argument for argument in version_jvm if not argument.startswith(("-Xmx", "-Xms", "-XX:StartFlightRecording", "-XX:HeapDumpPath"))]
command = [
    *compile_agent(DEFAULT_JAVA, TARGET),
    "-Dgtl.enhancedcore.hiddenPreviewWindow=true", "-Duser.home=" + str(TARGET / "home"),
    *([] if args.functional_tips else ["-XX:StartFlightRecording=filename=preview-profile.jfr,settings=profile,maxsize=64m,dumponexit=true"]),
    "-Xms1G", "-Xmx" + args.heap, "-Dfile.encoding=UTF-8",
    "-Dgtl.enhancedcore." + property_name + "=true",
    "-Dgtl.enhancedcore.skipHardwareReport=true",
    "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9", "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
    *version_jvm, "-Dfml.earlyprogresswindow=false", version["mainClass"],
    *game_arguments, "--width", "1280", "--height", "800"
]
if args.functional_tips:
    command[:0] = ["-Dgtl.enhancedcore.functionalTipsAuditDirectory=" + str(TARGET.resolve()),
                   "-Dgtl.enhancedcore.functionalTipsAuditRunId=" + run_id,
                   "-Dgtl.enhancedcore.functionalTipsCandidateSha256=" + production_sha256]
if args.fullscreen_machines:
    command.insert(0, "-Dgtl.enhancedcore.fullscreenMachines=" + args.fullscreen_machines)
if args.pattern_generator:
    command.insert(0, "-Dgtl.enhancedcore.patternGeneratorFixture=" + str(server_fixture))
argfile = TARGET / "launch.args"
argfile.write_text("\n".join('"' + arg.replace("\\", "/").replace('"', '\\"') + '"' for arg in command), encoding="utf-8")
if args.functional_tips:
    manifest = {"resultDirectory": str(result_dir), "master": verify_mute(TARGET), "mode": "functional-tips", "runId": run_id, "heap": args.heap, "gameDirectory": str(TARGET.resolve()),
                "production": {"source": str(production_jar), "snapshot": str(candidate_target), "sha256": production_sha256},
                "audit": {"source": str(audit_jar), "snapshot": str(audit_target), "sha256": sha256(audit_target)},
                "readInputLinks": linked_inputs, "playerWorldsCopied": False, "shiftKeyboard": "NOT_RUN"}
    (TARGET / "inputs.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
launch_hash = sha256(argfile)
audit_hash = sha256(audit_target)
if args.prepare_only:
    print(f"Prepared only: mode={property_name}, heap={args.heap}, target={TARGET}, productionSHA={production_sha256}")
    raise SystemExit(0)
java = str(DEFAULT_JAVA)
input_guard = ExitStack()
atexit.register(input_guard.close)
if args.functional_tips:
    try:
        for entry in linked_inputs:
            input_guard.enter_context(readonly_input_lease(Path(entry["source"])))
    except OSError as error:
        failure = {"status": "FAIL", "mode": "functional-tips", "runId": run_id, "stage": "READ_ONLY_INPUTS",
                   "productionSha256": production_sha256, "error": str(error), "shiftKeyboard": "NOT_RUN"}
        (result_dir / "FAIL.json").write_text(json.dumps(failure, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[TOOLTIP_CLIENT] FAIL read-only jar lease: {error}")
        raise SystemExit(1)
log_path = TARGET / ("client-" + time.strftime("%Y%m%d-%H%M%S") + ("-" + run_id[:8] if args.functional_tips else "") + ".log")
temporary = require_direct(TARGET / "temp")
temporary.mkdir(exist_ok=False)
# Null OpenAL Soft device for this child only. Never change the user's audio mixer.
home = require_direct(TARGET / "home")
home.mkdir(exist_ok=False)
keep = ("SystemRoot", "windir", "ComSpec", "ProgramFiles", "ProgramFiles(x86)", "ProgramW6432",
        "ProgramData", "PATHEXT", "PATH", "OS", "SystemDrive", "PROCESSOR_ARCHITECTURE", "NUMBER_OF_PROCESSORS")
child_environment = {key: os.environ[key] for key in keep if key in os.environ}
child_environment.update(USERPROFILE=str(home), HOME=str(home), APPDATA=str(home), LOCALAPPDATA=str(home),
                         TEMP=str(temporary), TMP=str(temporary), ALSOFT_DRIVERS="null")
startup = subprocess.STARTUPINFO()
startup.dwFlags |= subprocess.STARTF_USESHOWWINDOW
startup.wShowWindow = subprocess.SW_HIDE
with log_path.open("w", encoding="utf-8") as log:
    try:
        if (sha256(require_direct(argfile)) != launch_hash or sha256(audit_target) != audit_hash
                or sha256(candidate_target) != production_sha256 or sha256(core_targets[0]) != expected_core_sha):
            raise ValueError("Client inputs changed before launch")
        check_hidden(audit_target, property_name)
        if tomllib.loads(require_direct(TARGET / "config/fml.toml").read_text(encoding="utf-8")).get("earlyWindowControl") is not False:
            raise ValueError("Forge's early window must stay disabled")
        verify_mute(TARGET)
        process = subprocess.Popen([java, "@" + str(argfile)], cwd=TARGET, stdout=log, stderr=subprocess.STDOUT,
                                   env=child_environment, startupinfo=startup,
                                   creationflags=subprocess.CREATE_NO_WINDOW)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
        if args.functional_tips:
            failure = {"status": "FAIL", "mode": "functional-tips", "runId": run_id, "stage": "CLIENT_LAUNCH",
                       "productionSha256": production_sha256, "error": str(error), "shiftKeyboard": "NOT_RUN"}
            (result_dir / "FAIL.json").write_text(json.dumps(failure, ensure_ascii=False, indent=2), encoding="utf-8")
            print(f"[TOOLTIP_CLIENT] FAIL launching client: {error}")
            raise SystemExit(1) from error
        raise
    if args.functional_tips:
        with running_path.open("w", encoding="utf-8") as running:
            json.dump({"runId": run_id, "pid": process.pid, "log": str(log_path)}, running)
    print(f"Isolated client pid={process.pid}, log={log_path}", flush=True)
    try:
        code = process.wait(timeout=args.timeout)
    except subprocess.TimeoutExpired:
        process.terminate()
        try:
            process.wait(timeout=30)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=30)
        code = -1
text = log_path.read_text(encoding="utf-8", errors="replace")
marker = "[LUCID_JEI_CLIENT]" if args.lucid_jei else "[PATTERN_GUI_CLIENT]" if args.pattern_generator else "[TOOLTIP_CLIENT]" if args.functional_tips else "[COIL_DEBUG_CLIENT]" if args.coil_debug_tool else "[FULLSCREEN_CLIENT]" if args.fullscreen else "[LAMP_CLIENT]" if args.lamps else "[STELLAR_CLIENT]" if args.stellar else "[PREVIEW_CLIENT]"
for line in text.splitlines():
    if marker in line or "Mixin apply failed" in line or "Exception in thread" in line:
        print(line)
print(f"Client exit={code}, log={log_path}")
success = (code == 0 and marker + " COMPLETE" in text and marker + " FAIL" not in text
           and "[MEMORY_ENV] GLFW windows hidden before creation; show/focus blocked" in text
           and "[MEMORY_ENV] Audit recipe ticking paused" not in text
           and "Mixin apply failed" not in text and "Exception in thread" not in text)
try:
    verify_mute(TARGET)
except (OSError, ValueError) as error:
    success = False
    print(f"FAIL: master sound setting changed: {error}")
if args.functional_tips:
    try:
        success = success and valid_tip_receipt(result_dir, run_id, production_sha256)
    except (OSError, ValueError, TypeError):
        success = False
    changed_inputs = [entry["source"] for entry in linked_inputs if sha256(Path(entry["source"])) != entry["sha256"]]
    if changed_inputs:
        success = False
        print("FAIL: read-input jar contents changed: " + ", ".join(changed_inputs))
    if not success and not (result_dir / "FAIL.json").exists():
        failure = {"status": "FAIL", "mode": "functional-tips", "runId": run_id, "productionSha256": production_sha256,
                   "runnerExit": code, "log": str(log_path), "markerValidationPassed": False, "changedReadInputs": changed_inputs,
                   "shiftKeyboard": "NOT_RUN"}
        (result_dir / "FAIL.json").write_text(json.dumps(failure, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Functional tips results={result_dir}, status={'COMPLETE' if success else 'FAIL'}, runId={run_id}, productionSHA={production_sha256}")
raise SystemExit(0 if success else 1)
