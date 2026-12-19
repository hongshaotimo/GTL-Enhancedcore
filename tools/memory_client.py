"""Isolated hidden client memory probe; consumes a closed world snapshot or backup.

Run with --prepare-only first. All mutable runtime files and reports remain under the explicitly
selected _audit target. The immutable player JAR inputs are leased read-only while Java runs.
"""
import argparse
import atexit
from contextlib import ExitStack, contextmanager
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

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_SOURCE = Path(r"C:\Minecraft\.minecraft\versions\GregTech Leisure-Enhanced")
DEFAULT_JAVA = Path(r"C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin\java.exe")
AUDIT = ROOT / "_audit/late-game-memory-20261015"
sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def mod_ids(path):
    with zipfile.ZipFile(path) as archive:
        if "META-INF/mods.toml" not in archive.namelist():
            return set()
        metadata = archive.read("META-INF/mods.toml").decode("utf-8", errors="replace")
        return {entry["modId"] for entry in tomllib.loads(metadata).get("mods", [])}


def allowed(rules):
    if not rules:
        return True
    result = False
    for rule in rules:
        if rule.get("features"):
            continue
        platform = rule.get("os", {})
        if platform.get("name", "windows") != "windows":
            continue
        if platform.get("arch", "amd64") not in ("amd64", "x86_64"):
            continue
        result = rule["action"] == "allow"
    return result


@contextmanager
def read_lease(path, exclusive=False):
    kernel = ctypes.WinDLL("kernel32", use_last_error=True)
    kernel.CreateFileW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD, ctypes.c_void_p,
                                  wintypes.DWORD, wintypes.DWORD, wintypes.HANDLE]
    kernel.CreateFileW.restype = wintypes.HANDLE
    kernel.CloseHandle.argtypes = [wintypes.HANDLE]
    handle = kernel.CreateFileW(str(path.resolve()), 0x80000000, 0 if exclusive else 0x00000001,
                               None, 3, 0x00000080, None)
    if handle == wintypes.HANDLE(-1).value:
        raise ctypes.WinError(ctypes.get_last_error())
    try:
        yield
    finally:
        kernel.CloseHandle(handle)


class ProcessMemory:
    """Read only the child PID through the documented Windows process-memory API."""
    class Counters(ctypes.Structure):
        _fields_ = [("cb", wintypes.DWORD), ("PageFaultCount", wintypes.DWORD),
                    ("PeakWorkingSetSize", ctypes.c_size_t), ("WorkingSetSize", ctypes.c_size_t),
                    ("QuotaPeakPagedPoolUsage", ctypes.c_size_t), ("QuotaPagedPoolUsage", ctypes.c_size_t),
                    ("QuotaPeakNonPagedPoolUsage", ctypes.c_size_t), ("QuotaNonPagedPoolUsage", ctypes.c_size_t),
                    ("PagefileUsage", ctypes.c_size_t), ("PeakPagefileUsage", ctypes.c_size_t),
                    ("PrivateUsage", ctypes.c_size_t)]

    def __init__(self, pid):
        self.kernel = ctypes.WinDLL("kernel32", use_last_error=True)
        self.kernel.OpenProcess.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
        self.kernel.OpenProcess.restype = wintypes.HANDLE
        self.kernel.CloseHandle.argtypes = [wintypes.HANDLE]
        self.psapi = ctypes.WinDLL("psapi", use_last_error=True)
        self.psapi.GetProcessMemoryInfo.argtypes = [wintypes.HANDLE, ctypes.c_void_p, wintypes.DWORD]
        self.psapi.GetProcessMemoryInfo.restype = wintypes.BOOL
        self.handle = self.kernel.OpenProcess(0x0400 | 0x0010, False, pid)
        if not self.handle:
            raise ctypes.WinError(ctypes.get_last_error())

    def sample(self):
        counters = self.Counters()
        counters.cb = ctypes.sizeof(counters)
        if not self.psapi.GetProcessMemoryInfo(self.handle, ctypes.byref(counters), counters.cb):
            raise ctypes.WinError(ctypes.get_last_error())
        return {"workingSetBytes": counters.WorkingSetSize, "peakWorkingSetBytes": counters.PeakWorkingSetSize,
                "privateBytes": counters.PrivateUsage, "pagefileBytes": counters.PagefileUsage,
                "peakPagefileBytes": counters.PeakPagefileUsage}

    def close(self):
        if self.handle:
            self.kernel.CloseHandle(self.handle)
            self.handle = None


def compile_agent(java, output):
    directory = output / "environment-agent"
    directory.mkdir(parents=True, exist_ok=True)
    source = ROOT / "src/audit/memory-runtime/java/com/gtl/enhancedcore/audit/memory/MemoryAuditEnvironmentAgent.java"
    export = "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED"
    with (directory / "compile.log").open("w", encoding="utf-8") as log:
        subprocess.run([str(java.with_name("javac.exe")), "-encoding", "UTF-8", "--add-exports", export,
                        "-d", str(directory), str(source)], check=True, stdout=log, stderr=subprocess.STDOUT)
    manifest = directory / "agent.mf"
    manifest.write_text("Manifest-Version: 1.0\nPremain-Class: com.gtl.enhancedcore.audit.memory.MemoryAuditEnvironmentAgent\n\n",
                        encoding="ascii")
    jar = directory / "memory-environment-agent.jar"
    subprocess.run([str(java.with_name("jar.exe")), "--create", "--file", str(jar), "--manifest", str(manifest),
                    "-C", str(directory), "com"], check=True, stdout=subprocess.DEVNULL)
    return ["--add-exports=" + export, "-javaagent:" + str(jar)]


def extract_backup(backup, world):
    with zipfile.ZipFile(backup) as archive:
        levels = [entry.filename for entry in archive.infolist()
                  if entry.filename == "level.dat" or entry.filename.endswith("/level.dat")]
        if len(levels) != 1:
            raise ValueError("The FTB backup must contain exactly one level.dat")
        prefix = levels[0][:-len("level.dat")]
        inventory = []
        for entry in archive.infolist():
            if not entry.filename.startswith(prefix) or entry.is_dir():
                continue
            relative = Path(entry.filename[len(prefix):])
            destination = (world / relative).resolve()
            if not destination.is_relative_to(world.resolve()) or relative.is_absolute() or ".." in relative.parts:
                raise ValueError("Unsafe backup entry: " + entry.filename)
            if destination.name == "session.lock":
                continue
            destination.parent.mkdir(parents=True, exist_ok=True)
            with archive.open(entry) as source, destination.open("wb") as target:
                shutil.copyfileobj(source, target)
            inventory.append({"path": relative.as_posix(), "bytes": entry.file_size})
        return {"backup": str(backup), "sha256": sha256(backup), "archiveWorldPrefix": prefix,
                "files": len(inventory), "expandedBytes": sum(entry["bytes"] for entry in inventory)}


def assert_source_closed(source):
    """Read Java process metadata only; never signal or attach to a player's process."""
    script = "Get-CimInstance Win32_Process -Filter \"Name='java.exe' OR Name='javaw.exe'\" | Select-Object ProcessId,CommandLine | ConvertTo-Json -Compress"
    result = subprocess.run(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script],
                            check=True, capture_output=True, text=True, encoding="utf-8", errors="replace")
    processes = json.loads(result.stdout) if result.stdout.strip() else []
    if isinstance(processes, dict):
        processes = [processes]
    source_text = str(source.resolve()).replace("\\", "/").lower()
    active = [p["ProcessId"] for p in processes
              if source_text in (p.get("CommandLine") or "").replace("\\", "/").lower()]
    if active:
        raise ValueError("Source game directory is still used by Java PID(s): " + str(active))


def world_inventory(world):
    inventory = []
    for directory, subdirs, files in os.walk(world, followlinks=False):
        for name in subdirs + files:
            path = Path(directory) / name
            if path.is_symlink() or path.stat().st_file_attributes & 0x400:
                raise ValueError("World snapshot contains a reparse point: " + str(path))
        for name in files:
            path = Path(directory) / name
            if name == "session.lock":
                continue
            stat = path.stat()
            inventory.append({"path": path.relative_to(world).as_posix(), "bytes": stat.st_size,
                              "mtimeNs": stat.st_mtime_ns})
    return sorted(inventory, key=lambda entry: entry["path"])


def copy_closed_world(source, world, source_instance):
    source = source.resolve()
    if not source.is_dir() or not (source / "level.dat").is_file():
        raise ValueError("--world-dir must contain level.dat")
    if source.stat().st_file_attributes & 0x400:
        raise ValueError("World root cannot be a reparse point")
    if world.resolve().is_relative_to(source) or source.is_relative_to(world.resolve()):
        raise ValueError("World source and destination must be separate trees")
    assert_source_closed(source_instance)
    with ExitStack() as locks:
        if (source / "session.lock").exists():
            locks.enter_context(read_lease(source / "session.lock", exclusive=True))
        before = world_inventory(source)
        level_sha = sha256(source / "level.dat")
        shutil.copytree(source, world, dirs_exist_ok=True, ignore=lambda directory, names: ["session.lock"])
        after = world_inventory(source)
        assert_source_closed(source_instance)
        if before != after or level_sha != sha256(source / "level.dat"):
            raise ValueError("World changed during copying; discard this isolated target")
        copied = world_inventory(world)
        if [(e["path"], e["bytes"]) for e in copied] != [(e["path"], e["bytes"]) for e in before]:
            raise ValueError("World copy inventory differs from source")
        if sha256(world / "level.dat") != level_sha:
            raise ValueError("Copied level.dat hash differs")
    inventory_sha = hashlib.sha256(json.dumps(before, sort_keys=True).encode()).hexdigest()
    return {"worldDirectory": str(source), "sha256": level_sha, "sha256Scope": "level.dat only",
            "inventorySha256": inventory_sha, "files": len(before), "expandedBytes": sum(e["bytes"] for e in before),
            "sourceClosedChecked": True, "sourceStatInventoryStable": True,
            "sessionLockLease": (source / "session.lock").exists(), "allFileContentHashesChecked": False}


def prepare(args, target):
    source = args.source.resolve()
    minecraft = source.parents[1]
    core = args.core.resolve() if args.core else None
    if core is None:
        candidates = [jar for jar in (source / "mods").glob("*.jar") if "gtl_enhancedcore" in mod_ids(jar)]
        if len(candidates) != 1:
            raise ValueError("Baseline source must contain exactly one Enhancedcore mod ID")
        core = candidates[0]
    helper = (args.helper or AUDIT / "helper" / ("memory-audit-fixed-runtime.jar" if args.mode == "fixed"
                                               else "memory-audit-runtime.jar")).resolve()
    if not core.is_file() or not helper.is_file():
        raise ValueError("Both selected core and helper JARs must exist")
    with zipfile.ZipFile(helper) as archive:
        scenario_class = "LateGameMemoryChecks" if args.gameplay_scenario else "MemoryClientChecks"
        if "com/gtl/enhancedcore/audit/" + scenario_class + ".class" not in archive.namelist():
            raise ValueError("Helper is missing " + scenario_class + "; build the dedicated helper first")
        required = []
        if args.crafting_tree_checks:
            required.append("com/gtl/enhancedcore/audit/CraftingTreeMemoryChecks.class")
        if args.lazy_preview_audit:
            required.extend(("com/gtl/enhancedcore/audit/LazyPreviewMemoryChecks.class",
                             "com/gtl/enhancedcore/audit/PreviewJeiAudit.class"))
        if args.client_cache_checks:
            required.append("com/gtl/enhancedcore/audit/ClientWorldCacheChecks.class")
        missing = [name for name in required if name not in archive.namelist()]
        if missing:
            raise ValueError("Helper is missing enabled probes: " + ", ".join(missing))
    backup = None if args.world_dir else (args.backup.resolve() if args.backup else
             max((source / "backups").glob("*.zip"), key=lambda p: p.stat().st_mtime))
    if backup and (not backup.is_file() or backup.suffix.lower() != ".zip"):
        raise ValueError("Select a closed FTB .zip backup")
    assert_source_closed(source)
    if target.exists():
        raise ValueError("Run target already exists; select a fresh --name to preserve evidence")
    target.mkdir(parents=True)
    for directory in ("config", "defaultconfigs", "kubejs", "ldlib", "packmenu", "patchouli_books", "resourcepacks"):
        if (source / directory).exists():
            shutil.copytree(source / directory, target / directory,
                            ignore=lambda path, names: ["schematics"] if Path(path).name == "worldedit" else [])
    (target / "mods").mkdir()
    read_inputs = []
    for jar in (source / "mods").glob("*.jar"):
        if mod_ids(jar) & {"gtl_enhancedcore", "enhancedcore_audit"}:
            continue
        destination = target / "mods" / jar.name
        os.link(jar, destination)
        read_inputs.append({"source": str(jar), "target": str(destination), "sha256": sha256(jar)})
    shutil.copy2(core, target / "mods" / core.name)
    shutil.copy2(helper, target / "mods/enhancedcore-audit-runtime.jar")
    world = target / "saves/memory-audit"
    world.mkdir(parents=True)
    backup_receipt = (copy_closed_world(args.world_dir, world, source) if args.world_dir
                      else extract_backup(backup, world))
    players = [path.stem for path in (world / "playerdata").glob("*.dat") if re.fullmatch(r"[0-9a-fA-F-]{36}", path.stem)]
    player_uuid = args.player_uuid or (players[0] if len(players) == 1 else None)
    if not player_uuid:
        raise ValueError("Use --player-uuid if the backup has multiple player identities")
    player_uuid = str(uuid.UUID(player_uuid))
    player_name = args.player_name
    if not player_name and (source / "usercache.json").is_file():
        usercache = json.loads((source / "usercache.json").read_text(encoding="utf-8-sig"))
        matches = [entry["name"] for entry in usercache
                   if str(entry.get("uuid", "")).lower() == player_uuid.lower()]
        if len(set(matches)) == 1:
            player_name = matches[0]
    if not player_name:
        raise ValueError("No source usercache name matches the selected UUID; provide --player-name")
    if not re.fullmatch(r"[A-Za-z0-9_]{1,16}", player_name):
        raise ValueError("Use the original Minecraft profile name (1..16 ASCII letters/digits/underscore)")
    # Preserve actual packs, view distance and GUI settings; isolate focus/window behavior only.
    source_options = source / "options.txt"
    options = dict(line.split(":", 1) for line in source_options.read_text(encoding="utf-8").splitlines()
                   if ":" in line) if source_options.is_file() else {"lang": "zh_cn"}
    options.update(pauseOnLostFocus="false", fullscreen="false")
    if args.max_fps is not None:
        options["maxFps"] = str(args.max_fps)
    (target / "options.txt").write_text("\n".join(f"{key}:{value}" for key, value in options.items()) + "\n", encoding="utf-8")
    natives = target / "natives"
    shutil.copytree(source / (source.name + "-natives"), natives)
    version = json.loads((source / (source.name + ".json")).read_text(encoding="utf-8"))
    libraries = minecraft / "libraries"
    classpath = []
    for library in version["libraries"]:
        artifact = library.get("downloads", {}).get("artifact")
        if artifact and allowed(library.get("rules")):
            path = libraries / artifact["path"]
            if not path.is_file():
                raise ValueError("Missing runtime library: " + str(path))
            classpath.append(str(path))
    base_client = source / (source.name + ".jar")
    classpath.append(str(base_client))
    substitutions = {"auth_player_name": player_name, "version_name": source.name, "game_directory": str(target),
                     "assets_root": str(minecraft / "assets"), "assets_index_name": version["assetIndex"]["id"],
                     "auth_uuid": player_uuid.replace("-", ""), "auth_access_token": "0", "clientid": "", "auth_xuid": "",
                     "user_type": "legacy", "version_type": "release", "natives_directory": str(natives),
                     "launcher_name": "isolated-memory-audit", "launcher_version": "1", "classpath": os.pathsep.join(classpath),
                     "library_directory": str(libraries), "classpath_separator": os.pathsep}
    def expand(value):
        for key, replacement in substitutions.items():
            value = value.replace("${" + key + "}", replacement)
        if "${" in value:
            raise ValueError("Unresolved launch argument: " + value)
        return value
    def arguments(items):
        result = []
        for item in items:
            if isinstance(item, str):
                result.append(expand(item))
            elif allowed(item.get("rules")):
                result.extend(expand(value) for value in (item["value"] if isinstance(item["value"], list) else [item["value"]]))
        return result
    jvm = [value for value in arguments(version["arguments"]["jvm"])
           if not value.startswith(("-Xmx", "-Xms", "-XX:HeapDumpPath", "-XX:G1", "-XX:MaxGCPauseMillis",
                                     "-XX:NativeMemoryTracking", "-XX:StartFlightRecording", "-XX:+UseG1GC"))]
    actual_jvm = json.loads(args.jvm_args_file.read_text(encoding="utf-8-sig")) if args.jvm_args_file else [
        "-XX:-OmitStackTraceInFastThrow", "-XX:+UnlockExperimentalVMOptions", "-XX:+UseG1GC",
        "-XX:G1NewSizePercent=20", "-XX:G1ReservePercent=20", "-XX:G1HeapRegionSize=32M",
        "-XX:MaxGCPauseMillis=50", "-XX:+PerfDisableSharedMem", "-XX:MinHeapFreeRatio=25", "-XX:MaxHeapFreeRatio=40"]
    if not isinstance(actual_jvm, list) or not all(isinstance(value, str) for value in actual_jvm):
        raise ValueError("--jvm-args-file must contain a JSON string array of JVM flags")
    if any(not value.startswith(("-XX:", "-Xms", "-Xmx")) for value in actual_jvm):
        raise ValueError("Captured JVM flags may contain only -XX:, -Xms, -Xmx entries")
    actual_jvm = [value for value in actual_jvm if not value.startswith(("-Xmx", "-XX:HeapDumpPath",
                  "-XX:NativeMemoryTracking", "-XX:StartFlightRecording"))]
    if args.young_percent is not None:
        actual_jvm = [value for value in actual_jvm if not value.startswith("-XX:G1NewSizePercent=")]
        actual_jvm.append("-XX:G1NewSizePercent=" + str(args.young_percent))
    diagnostics = []
    if args.diagnostics in ("nmt", "full"):
        diagnostics.append("-XX:NativeMemoryTracking=summary")
    if args.diagnostics == "full":
        diagnostics.append("-XX:StartFlightRecording=name=memory,filename=memory-profile.jfr,settings=default,maxsize=128m,dumponexit=true,jdk.OldObjectSample#enabled=true,jdk.ObjectAllocationSample#throttle=50/s")
    agent = compile_agent(args.java, target)
    command = [*agent, *actual_jvm, "-Xmx" + args.heap, *diagnostics,
               "-XX:HeapDumpPath=oom.hprof",
               "-Xlog:gc*,safepoint:file=gc.log:time,uptime,level,tags:filecount=3,filesize=16M",
               "-Dfile.encoding=UTF-8", "-Dfml.earlyprogresswindow=false", "-Dgtl.enhancedcore.memoryAudit=true",
               "-Dgtl.enhancedcore.memoryAuditDirectory=" + str(target),
               "-Dgtl.enhancedcore.memoryAuditCycles=" + str(args.cycles),
               "-Dgtl.enhancedcore.memoryAuditDimensions=" + args.dimensions,
               "-Dgtl.enhancedcore.memoryAuditHoldSeconds=" + str(args.hold_after_cycles),
               "-Dgtl.enhancedcore.memoryAuditHoldAfterTitleSeconds=" + str(args.hold_after_title),
               "-Dgtl.enhancedcore.skipHardwareReport=true", "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
               "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9", *jvm, version["mainClass"],
               *arguments(version["arguments"]["game"]), "--quickPlaySingleplayer", "memory-audit", "--width", "960", "--height", "600"]
    if args.production_ticks:
        command.insert(0, "-Dgtl.enhancedcore.memoryAuditProductionTicks=true")
    if args.gameplay_scenario:
        command[:0] = ["-Dgtl.enhancedcore.lateGameMemoryAudit=true",
                       "-Dgtl.enhancedcore.lateGameSeconds=" + str(args.scenario_seconds),
                       "-Dgtl.enhancedcore.memoryAuditNaturalGc=true"]
    if args.scenario_properties:
        properties = json.loads(args.scenario_properties.read_text(encoding="utf-8-sig"))
        if not isinstance(properties, dict) or any(not key.startswith("gtl.enhancedcore.lateGame")
                                                 for key in properties):
            raise ValueError("Scenario properties must be an object with gtl.enhancedcore.lateGame* keys")
        command[:0] = ["-D" + key + "=" + str(value).lower() if isinstance(value, bool)
                       else "-D" + key + "=" + str(value) for key, value in properties.items()]
    if args.lazy_preview_audit:
        command[:0] = ["-Dgtl.enhancedcore.lazyPreviewAudit=true"]
        if args.lazy_preview_machines:
            command.insert(1, "-Dgtl.enhancedcore.lazyPreviewMachines=" + args.lazy_preview_machines)
    if args.client_cache_checks:
        command[:0] = ["-Dgtl.enhancedcore.clientCacheAudit=true",
                       "-Dgtl.enhancedcore.clientCacheAuditOutput=" + str(target / "client-world-cache-checks.json")]
    if args.crafting_tree_checks:
        command[:0] = ["-Dgtl.enhancedcore.craftingTreeAudit=true",
                       "-Dgtl.enhancedcore.craftingTreeAuditOutput=" + str(target / "crafting-tree-memory-checks.json")]
    (target / "launch.args").write_text("\n".join('"' + value.replace("\\", "/").replace('"', '\\"') + '"' for value in command), encoding="utf-8")
    (target / "memory-audit.marker").write_text("isolated-closed-backup\n", encoding="ascii")
    receipt = {"mode": args.mode, "name": args.name, "gameDirectory": str(target),
               "sourceInstance": str(source), "heap": args.heap,
               "core": {"source": str(core), "snapshot": str(target / "mods" / core.name), "sha256": sha256(core)},
               "helper": {"source": str(helper), "snapshot": str(target / "mods/enhancedcore-audit-runtime.jar"),
                          "sha256": sha256(helper)}, "backup": backup_receipt,
               "playerUuid": player_uuid, "playerName": player_name,
               "playerWorldsRead": bool(args.world_dir), "playerInstanceMutated": False,
               "readInputLinks": read_inputs, "dimensions": args.dimensions, "cycles": args.cycles,
               "holdAfterCyclesSeconds": args.hold_after_cycles,
               "machineProcessing": "NORMAL" if args.production_ticks else "AUDIT_AGENT_PAUSED",
               "gameplayScenario": args.gameplay_scenario, "scenarioSeconds": args.scenario_seconds,
               "diagnostics": args.diagnostics, "rootDiagnostics": args.root_diagnostics,
               "jvmFlags": actual_jvm + ["-Xmx" + args.heap],
               "jvmFlagsOrigin": str(args.jvm_args_file) if args.jvm_args_file else "2026-10-15 observed player flags",
               "optionsSourceSha256": sha256(source_options) if source_options.is_file() else None,
               "optionsOverrides": {key: options[key] for key in ("pauseOnLostFocus", "fullscreen")},
               "maxFpsOverride": args.max_fps, "preservedResourcePacks": options.get("resourcePacks"),
               "holdAfterTitleSeconds": args.hold_after_title,
               "dumpTitleHeap": args.dump_title_heap,
               "lazyPreviewAudit": args.lazy_preview_audit,
               "lazyPreviewMachines": args.lazy_preview_machines,
               "clientCacheChecks": args.client_cache_checks,
               "craftingTreeChecks": args.crafting_tree_checks,
               "java": str(args.java), "command": [str(args.java), "@" + str(target / "launch.args")],
               "launchArgsSha256": sha256(target / "launch.args"),
               "preparedAtEpoch": time.time()}
    (target / "inputs.json").write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return receipt


def jcmd(java, pid, output, label, arguments, timeout=30):
    try:
        result = subprocess.run([str(java.with_name("jcmd.exe")), str(pid), *arguments], timeout=timeout,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
        (output / (label + ".txt")).write_text(result.stdout, encoding="utf-8")
        return result.returncode
    except subprocess.TimeoutExpired as error:
        (output / (label + ".txt")).write_text("JCMD_TIMEOUT\n" + str(error), encoding="utf-8")
        return -1


def gameplay_validation(path):
    try:
        report = json.loads(path.read_text(encoding="utf-8"))
        lifecycle_complete = report.get("status") == "COMPLETE" and "failure" in report and report["failure"] is None
        coverage = report.get("coverage") or {}
        orders = report.get("orders") or []
        events = report.get("events") or []
        probe_errors = [order for order in orders if order.get("status") == "CALCULATION_FAILED"]
        local_errors = max(int(coverage.get("localCalculationErrors", 0)), len(probe_errors))
        submitted = int(coverage.get("submittedRealOrders", 0))
        craftables = max(int(coverage.get(key, 0)) for key in
                         ("discoveredCraftableKeys", "availableCraftableKeys", "craftableKeys"))
        discovery_observed = "aeNetworkFound" in coverage or "discoveredCraftableKeys" in coverage
        for event in events:
            if event.get("event") in ("AE_DISCOVERY", "AE_UNAVAILABLE", "AE_CANDIDATES"):
                discovery_observed = True
            craftables = max(craftables, int(event.get("availableCraftableKeys", 0)),
                             sum(int(network.get("craftableKeys", 0)) for network in event.get("networks", [])))
        if local_errors:
            ae_coverage = "LOCAL_PROBE_ERRORS"
        elif submitted:
            ae_coverage = "ACCEPTED_REAL_ORDERS"
        elif craftables:
            ae_coverage = "PARTIAL_NO_ACCEPTED_ORDER"
        elif discovery_observed:
            ae_coverage = "SKIPPED_NO_CRAFTABLE_NETWORK"
        else:
            ae_coverage = "UNVERIFIED"
        ae_passed = ae_coverage in ("ACCEPTED_REAL_ORDERS", "SKIPPED_NO_CRAFTABLE_NETWORK")
        return {"passed": lifecycle_complete and ae_passed, "lifecycleComplete": lifecycle_complete,
                "status": report.get("status"), "failure": report.get("failure"),
                "aeCoverage": ae_coverage, "localCalculationErrors": local_errors,
                "discoveredCraftableKeys": craftables, "coverage": coverage,
                "probeErrors": [{key: order.get(key) for key in ("index", "key", "status", "error")}
                                for order in probe_errors],
                "limits": ["Accepted order count does not itself prove production completion.",
                           "All real missing-ingredient rejections are partial coverage; no materials are manufactured."]}
    except (OSError, ValueError, AttributeError, TypeError) as failure:
        return {"passed": False, "failure": "Scenario report could not be validated: " + str(failure)}


def run(args, target, receipt):
    if any((target / name).exists() for name in ("RUNNING.json", "run.json", "client.log")):
        raise ValueError("Prepared target has already started; use a fresh run name to preserve its world and evidence")
    assert_source_closed(Path(receipt.get("sourceInstance", args.source)))
    started = time.monotonic()
    samples = []
    title_heap = {"requested": bool(receipt.get("dumpTitleHeap"))}
    guard = ExitStack()
    atexit.register(guard.close)
    for entry in receipt["readInputLinks"]:
        guard.enter_context(read_lease(Path(entry["source"])))
    child_environment = dict(os.environ)
    temporary = target / "temp"
    temporary.mkdir(exist_ok=True)
    child_environment.update(TEMP=str(temporary), TMP=str(temporary))
    for key in ("_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS"):
        child_environment.pop(key, None)
    with (target / "client.log").open("w", encoding="utf-8") as log:
        process = subprocess.Popen([str(args.java), "@" + str(target / "launch.args")], cwd=target,
                                   stdout=log, stderr=subprocess.STDOUT, env=child_environment,
                                   creationflags=subprocess.CREATE_NO_WINDOW)
        memory = ProcessMemory(process.pid)
        running = {"pid": process.pid, "target": str(target), "mode": args.mode, "startedAtEpoch": time.time()}
        (target / "RUNNING.json").write_text(json.dumps(running, indent=2), encoding="utf-8")
        print(json.dumps({"stage": "RUNNING", **running}, ensure_ascii=False), flush=True)
        next_diagnostic = 30
        cycle_diagnostics = False
        title_diagnostics = False
        deadline = started + args.timeout
        try:
            while process.poll() is None:
                elapsed = time.monotonic() - started
                try:
                    samples.append({"elapsedSeconds": elapsed, "sampledAtEpoch": time.time(), **memory.sample()})
                except OSError:
                    if process.poll() is not None:
                        break
                    raise
                if elapsed >= next_diagnostic:
                    stamp = "periodic-" + str(int(elapsed))
                    jcmd(args.java, process.pid, target, stamp + "-heap", ["GC.heap_info"])
                    if receipt.get("diagnostics", "full") in ("nmt", "full"):
                        jcmd(args.java, process.pid, target, stamp + "-nmt", ["VM.native_memory", "summary", "scale=MB"])
                    next_diagnostic = elapsed + 60
                if not cycle_diagnostics and (target / "CYCLES_COMPLETE.json").is_file():
                    cycle_diagnostics = True
                    print(json.dumps({"stage": "CYCLES_COMPLETE", "pid": process.pid, "target": str(target)}, ensure_ascii=False), flush=True)
                    if receipt.get("rootDiagnostics", False):
                        jcmd(args.java, process.pid, target, "cycles-histogram", ["GC.class_histogram"])
                    if receipt.get("diagnostics", "full") in ("nmt", "full"):
                        jcmd(args.java, process.pid, target, "cycles-nmt", ["VM.native_memory", "summary", "scale=MB"])
                    if receipt.get("diagnostics", "full") == "full":
                        jcmd(args.java, process.pid, target, "cycles-jfr-dump",
                              ["JFR.dump", "name=memory", "filename=" + str(target / "cycles-profile.jfr"),
                               "path-to-gc-roots=" + str(receipt.get("rootDiagnostics", False)).lower()])
                if not title_diagnostics and (target / "TITLE_COMPLETE.json").is_file():
                    title_diagnostics = True
                    print(json.dumps({"stage": "TITLE_COMPLETE", "pid": process.pid, "target": str(target)}, ensure_ascii=False), flush=True)
                    if title_heap["requested"]:
                        dump = target / "title-live.hprof.gz"
                        dump_started = time.monotonic()
                        print(json.dumps({"stage": "TITLE_HEAP_DUMP_STARTED", "pid": process.pid,
                                          "path": str(dump)}, ensure_ascii=False), flush=True)
                        dump_code = jcmd(args.java, process.pid, target, "title-heap-dump",
                                          ["GC.heap_dump", "-gz=1", str(dump)], timeout=240)
                        title_heap.update(commandExitCode=dump_code, path=str(dump),
                                          logicalBytes=dump.stat().st_size if dump.is_file() else 0,
                                          seconds=time.monotonic() - dump_started)
                        title_heap["complete"] = dump_code == 0 and title_heap["logicalBytes"] > 0
                        print(json.dumps({"stage": "TITLE_HEAP_DUMP_FINISHED", **title_heap}, ensure_ascii=False), flush=True)
                    if receipt.get("rootDiagnostics", False):
                        jcmd(args.java, process.pid, target, "title-histogram", ["GC.class_histogram"])
                    if receipt.get("diagnostics", "full") in ("nmt", "full"):
                        jcmd(args.java, process.pid, target, "title-nmt", ["VM.native_memory", "summary", "scale=MB"])
                    if receipt.get("diagnostics", "full") == "full":
                        jcmd(args.java, process.pid, target, "title-jfr-dump",
                              ["JFR.dump", "name=memory", "filename=" + str(target / "title-profile.jfr"),
                               "path-to-gc-roots=" + str(receipt.get("rootDiagnostics", False)).lower()])
                if time.monotonic() >= deadline:
                    print("[MEMORY_LAUNCHER] TIMEOUT; terminating only its own isolated child", flush=True)
                    process.terminate()
                    try:
                        process.wait(timeout=30)
                    except subprocess.TimeoutExpired:
                        process.kill()
                        process.wait(timeout=30)
                    break
                time.sleep(1)
        finally:
            memory.close()
            guard.close()
    code = process.returncode
    marker = target / "CYCLES_COMPLETE.json"
    boundary_epoch = marker.stat().st_mtime if marker.is_file() else None
    performance_samples = [sample for sample in samples
                           if boundary_epoch is not None and sample["sampledAtEpoch"] < boundary_epoch]
    timeline = {"pid": process.pid, "samples": samples, "peakSampledPrivateBytes": max((sample["privateBytes"] for sample in samples), default=0),
                "peakSampledWorkingSetBytes": max((sample["workingSetBytes"] for sample in samples), default=0),
                "performanceEndEpoch": boundary_epoch,
                "preDiagnosticPeakPrivateBytes": max((s["privateBytes"] for s in performance_samples), default=None),
                "preDiagnosticPeakWorkingSetBytes": max((s["workingSetBytes"] for s in performance_samples), default=None)}
    (target / "process-timeline.json").write_text(json.dumps(timeline, indent=2), encoding="utf-8")
    text = (target / "client.log").read_text(encoding="utf-8", errors="replace")
    complete = code == 0 and "[MEMORY_CLIENT] COMPLETE" in text and (target / "memory-audit.json").is_file()
    gameplay = None
    if receipt.get("gameplayScenario", False):
        gameplay = gameplay_validation(target / "memory-audit.json")
        complete = complete and gameplay["passed"]
    if title_heap["requested"]:
        complete = complete and title_heap.get("complete") is True
    crafting_tree = None
    if receipt.get("craftingTreeChecks"):
        try:
            crafting_tree = json.loads((target / "crafting-tree-memory-checks.json").read_text(encoding="utf-8"))
            complete = complete and crafting_tree.get("passed") is True
        except (OSError, ValueError):
            complete = False
    lazy_preview = None
    if receipt.get("lazyPreviewAudit"):
        try:
            lazy_preview = json.loads((target / "lazy-preview-memory-checks.json").read_text(encoding="utf-8"))
            complete = complete and lazy_preview.get("passed") is True
        except (OSError, ValueError):
            complete = False
    client_cache = None
    if receipt.get("clientCacheChecks"):
        try:
            client_cache = json.loads((target / "client-world-cache-checks.json").read_text(encoding="utf-8"))
            complete = complete and client_cache.get("passed") is True
        except (OSError, ValueError):
            complete = False
    result = {"mode": args.mode, "complete": complete, "exitCode": code, "wallSeconds": time.monotonic() - started,
              "coreSha256": receipt["core"]["sha256"], "backupSha256": receipt["backup"]["sha256"],
              "peakSampledPrivateBytes": timeline["peakSampledPrivateBytes"],
              "peakSampledWorkingSetBytes": timeline["peakSampledWorkingSetBytes"],
              "craftingTreeChecks": crafting_tree, "lazyPreviewAudit": lazy_preview,
              "clientCacheChecks": client_cache, "titleHeapDump": title_heap,
              "gameplayValidation": gameplay}
    result.update(gameplayScenario=receipt.get("gameplayScenario", False),
                  machineProcessing=receipt.get("machineProcessing"), diagnostics=receipt.get("diagnostics"),
                  rootDiagnostics=receipt.get("rootDiagnostics", False),
                  backupSha256Scope=receipt["backup"].get("sha256Scope", "entire ZIP"),
                  wholeRunPeaksIncludePostScenarioDiagnostics=True,
                  performanceEndEpoch=boundary_epoch,
                  preDiagnosticPeakPrivateBytes=timeline["preDiagnosticPeakPrivateBytes"],
                  preDiagnosticPeakWorkingSetBytes=timeline["preDiagnosticPeakWorkingSetBytes"])
    (target / "run.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
    (target / "RUNNING.json").rename(target / "FINISHED.json")
    for line in text.splitlines():
        if "[MEMORY_CLIENT]" in line or "[MEMORY_ENV]" in line or "Mixin apply failed" in line or "OutOfMemoryError" in line:
            print(line, flush=True)
    print(json.dumps(result, ensure_ascii=False), flush=True)
    return 0 if complete else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mode", required=True, choices=("baseline", "fixed"))
    parser.add_argument("--name", required=True, help="Unique run name under this investigation runtime directory")
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE)
    parser.add_argument("--core", type=Path, help="Required for fixed; baseline defaults to installed core snapshot")
    parser.add_argument("--helper", type=Path, help="Explicit audit helper; defaults to matching baseline/fixed helper")
    worlds = parser.add_mutually_exclusive_group()
    worlds.add_argument("--backup", type=Path, help="Closed FTB ZIP; defaults to latest by mtime")
    worlds.add_argument("--world-dir", type=Path, help="Closed world directory; copied with lock/stat/level.dat validation")
    parser.add_argument("--audit-root", type=Path, default=AUDIT, help="Output root strictly inside project _audit")
    parser.add_argument("--production-ticks", action="store_true", help="Keep real recipe serverTick; automatic for gameplay")
    parser.add_argument("--gameplay-scenario", action="store_true", help="Use LateGameMemoryChecks instead of transition/GC probe")
    parser.add_argument("--scenario-seconds", type=int, default=600)
    parser.add_argument("--scenario-properties", type=Path, help="JSON object of gtl.enhancedcore.lateGame* properties")
    parser.add_argument("--jvm-args-file", type=Path, help="JSON array of captured -XX/-Xms/-Xmx flags")
    parser.add_argument("--young-percent", type=int, choices=(5, 20), help="Change only G1NewSizePercent; heap cap stays unchanged")
    parser.add_argument("--diagnostics", choices=("passive", "nmt", "full"), default="passive",
                        help="passive=process+GC log/heap_info; nmt=add NMT; full=also low-rate JFR")
    parser.add_argument("--root-diagnostics", action="store_true", help="After scenario only: live histogram and JFR root traversal")
    parser.add_argument("--max-fps", type=int, help="Optional explicit isolated FPS cap; default preserves player option")
    parser.add_argument("--player-uuid")
    parser.add_argument("--player-name", help="Original local profile name; defaults to selected UUID in source usercache")
    parser.add_argument("--java", type=Path, default=DEFAULT_JAVA)
    parser.add_argument("--heap", default="12G")
    parser.add_argument("--cycles", type=int, default=2)
    parser.add_argument("--dimensions", default="minecraft:the_nether,minecraft:the_end,minecraft:overworld")
    parser.add_argument("--hold-after-cycles", type=int, default=300)
    parser.add_argument("--hold-after-title", type=int, default=0,
                        help="Seconds to keep the title screen after the post-world GC sample for jcmd dumps")
    parser.add_argument("--dump-title-heap", action="store_true",
                        help="At TITLE_COMPLETE, capture title-live.hprof.gz with jcmd; requires a title hold >=60 seconds")
    parser.add_argument("--crafting-tree-checks", action="store_true", help="Fixed candidate only: run real AE2CT memory-boundary probes")
    parser.add_argument("--lazy-preview-audit", action="store_true",
                        help="Pass the audit-only lazy preview probe property to the isolated client")
    parser.add_argument("--lazy-preview-machines", help="Optional comma-separated IDs for lazy preview audit")
    parser.add_argument("--client-cache-checks", action="store_true",
                        help="Fixed candidate only: seed and verify JEI/Jade caches during actual world changes")
    parser.add_argument("--timeout", type=int, default=1200)
    parser.add_argument("--prepare-only", action="store_true")
    parser.add_argument("--run-prepared", action="store_true", help="Run a previously prepared target after validating its inputs")
    args = parser.parse_args()
    if args.gameplay_scenario:
        args.production_ticks = True
    if os.name != "nt":
        parser.error("This runner is Windows only")
    if not 60 <= args.scenario_seconds <= 3600 or (args.max_fps is not None and not 10 <= args.max_fps <= 260):
        parser.error("Scenario seconds must be 60..3600 and an optional FPS cap 10..260")
    if args.gameplay_scenario and args.heap.lower() not in ("12g", "12288m"):
        parser.error("Late-game A/B keeps the player's 12 GiB heap cap")
    if args.dump_title_heap and not args.root_diagnostics:
        parser.error("--dump-title-heap requires --root-diagnostics to make intrusive diagnostics explicit")
    if not re.fullmatch(r"[a-zA-Z0-9_-]+", args.name) or not re.fullmatch(r"[1-9][0-9]*[mMgG]", args.heap):
        parser.error("Use a simple run name and positive M/G heap")
    if (not 1 <= args.cycles <= 8 or not 0 <= args.hold_after_cycles <= 3600
            or not 0 <= args.hold_after_title <= 3600 or args.timeout < 60):
        parser.error("Cycles 1..8, holds 0..3600 and timeout >=60 are required")
    if args.mode == "fixed" and not args.core and not args.run_prepared:
        parser.error("--mode fixed requires --core")
    if args.crafting_tree_checks and args.mode != "fixed":
        parser.error("--crafting-tree-checks requires the fixed candidate")
    if args.lazy_preview_audit and args.mode != "fixed":
        parser.error("--lazy-preview-audit requires the fixed candidate")
    if args.client_cache_checks and args.mode != "fixed":
        parser.error("--client-cache-checks requires the fixed candidate")
    audit_root = args.audit_root.resolve()
    if not audit_root.is_relative_to((ROOT / "_audit").resolve()):
        parser.error("Audit root must remain inside this project's _audit directory")
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root):
        parser.error("Run target escaped the investigation directory")
    if args.run_prepared:
        receipt = json.loads((target / "inputs.json").read_text(encoding="utf-8"))
        helper_snapshot = Path(receipt["helper"].get("snapshot", str(target / "mods/enhancedcore-audit-runtime.jar")))
        if (receipt["mode"] != args.mode or sha256(Path(receipt["core"]["snapshot"])) != receipt["core"]["sha256"]
                or sha256(helper_snapshot) != receipt["helper"]["sha256"]):
            parser.error("Prepared inputs differ from requested mode, core SHA, or helper SHA")
        if receipt.get("launchArgsSha256") != sha256(target / "launch.args"):
            parser.error("Prepared launch arguments changed; prepare a fresh run")
        for entry in receipt["readInputLinks"]:
            if sha256(Path(entry["source"])) != entry["sha256"] or sha256(Path(entry["target"])) != entry["sha256"]:
                parser.error("Prepared mod input changed: " + str(Path(entry["source"]).name))
        args.heap = receipt["heap"]
        if args.dump_title_heap:
            if receipt.get("holdAfterTitleSeconds", 0) < 60:
                parser.error("Prepared --dump-title-heap requires a title hold >=60; prepare a fresh run with --hold-after-title 300")
            receipt["dumpTitleHeap"] = True
            (target / "inputs.json").write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    else:
        if args.dump_title_heap and args.hold_after_title < 60:
            parser.error("--dump-title-heap requires --hold-after-title >=60; 300 is recommended for a large heap")
        receipt = prepare(args, target)
    if receipt.get("dumpTitleHeap") and receipt.get("holdAfterTitleSeconds", 0) < 60:
        parser.error("Prepared --dump-title-heap requires a title hold >=60; prepare a fresh run with --hold-after-title 300")
    print(json.dumps({"stage": "PREPARED", "target": str(target), "mode": args.mode,
                      "coreSha256": receipt["core"]["sha256"], "backup": receipt["backup"]}, ensure_ascii=False), flush=True)
    if args.prepare_only:
        return 0
    return run(args, target, receipt)


if __name__ == "__main__":
    raise SystemExit(main())
