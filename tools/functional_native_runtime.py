import argparse
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import shutil
import socket
import subprocess
import sys
import threading
import time
import tomllib
import uuid
import zipfile


ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "_audit" / "functional-native-recovery-20260930"
FIXTURE_ID = "functional-native-recovery-20260930"
GAME = Path(r"C:\Minecraft\.minecraft\versions\GregTech Leisure-Enhanced")
SERVER = ROOT / "服务端" / "增强版2.2" / "增强版2.2服务端"
EULA = ROOT / "_audit" / "functional-chunk-unload-20260930" / "eula.txt"
FORGE_ARGS = Path("libraries/net/minecraftforge/forge/1.20.1-47.4.16/win_args.txt")
SCRIPT = "zzz_iv_native_recovery.js"
RESULT = "iv_native_recovery_result.json"
CHECKPOINT = "iv_native_recovery_checkpoint.json"
HOST = "127.0.0.1"
PORT = 25580
MARKER = "[NATIVE_RECOVERY]"
ACTOR = "gtceu:advanced_vacuum_drying_furnace"
MACHINES = {
    "gtceu:" + name for name in (
        "advanced_vacuum_drying_furnace", "cooling_tower", "crystalline_infinity",
        "dimensional_focus_engraving_array", "field_extruder_factory", "holy_separator",
        "mega_distillery", "mega_extractor", "mega_presser", "suprachronal_assembly_line",
    )
}
DIAGNOSTICS = (
    "loading", "buffer", "threads", "voltage", "temperature", "data", "modifier",
    "startup", "working", "power", "wireless_offline", "wireless_energy", "output",
    "fault", "research_hatch", "research_missing",
)
NO_WINDOW = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0


class ValidationError(RuntimeError):
    pass


def require(success, message):
    if not success:
        raise ValidationError(message)


def stamp():
    return time.strftime("%Y%m%d-%H%M%S") + "-" + uuid.uuid4().hex[:8]


def owned(path):
    path = Path(path)
    resolved = path.resolve()
    expected = ROOT.resolve() / "_audit" / FIXTURE_ID
    require(FIXTURE.resolve() == expected, "Fixture root must not be a link or junction")
    require(resolved.is_relative_to(expected), f"Destination escapes the native fixture: {path}")
    return path


def external_source(path):
    path = Path(path)
    require("_probe" not in {part.lower() for part in path.resolve().parts},
            f"Shared _probe sources are forbidden: {path}")
    require(not path.is_symlink() and not path.is_junction(), f"Linked source is forbidden: {path}")
    return path


def digest(path):
    with Path(path).open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def write_json(path, value):
    path = owned(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8-sig"))


def preserve(path, archive):
    path = owned(path)
    if path.exists():
        require(path.is_file(), f"Refusing to move a non-file: {path}")
        destination = owned(archive / path.relative_to(FIXTURE))
        destination.parent.mkdir(parents=True, exist_ok=True)
        require(not destination.exists(), f"Backup already exists: {destination}")
        path.replace(destination)


def copy_file(source, destination, archive):
    source = external_source(source)
    destination = owned(destination)
    require(source.is_file(), f"Source file missing: {source}")
    if destination.exists() and digest(source) == digest(destination):
        return
    preserve(destination, archive)
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, destination)
    require(digest(source) == digest(destination), f"Copy hash mismatch: {destination}")


def copy_tree(source, destination, archive):
    source = external_source(source)
    require(source.is_dir(), f"Source directory missing: {source}")
    copied = 0
    for directory, subdirectories, filenames in os.walk(source, followlinks=False):
        for name in subdirectories:
            external_source(Path(directory) / name)
        for name in filenames:
            source_file = Path(directory) / name
            copy_file(source_file, destination / source_file.relative_to(source), archive)
            copied += 1
    return copied


def ensure_fixture():
    owned(FIXTURE)
    marker = FIXTURE / "fixture.json"
    if FIXTURE.exists():
        require(marker.is_file(), "Existing directory is not an owned native recovery fixture")
        require(read_json(marker).get("id") == FIXTURE_ID, "Fixture ownership marker mismatch")
    else:
        FIXTURE.mkdir(parents=True)
        write_json(marker, {"id": FIXTURE_ID, "workspace": str(ROOT), "isolated": True})


class FixtureLock:
    def __init__(self, mode):
        self.path = owned(FIXTURE / "native-runner.lock")
        self.mode = mode

    def __enter__(self):
        try:
            with self.path.open("x", encoding="utf-8") as lock:
                json.dump({"pid": os.getpid(), "mode": self.mode, "created": stamp()}, lock)
        except FileExistsError as failure:
            raise ValidationError(f"Fixture is locked; inspect {self.path}") from failure
        return self

    def __exit__(self, error_type, error, traceback):
        owned(self.path).unlink()


def module_ids(path):
    with zipfile.ZipFile(path) as archive:
        if "META-INF/mods.toml" not in archive.namelist():
            return set()
        metadata = tomllib.loads(archive.read("META-INF/mods.toml").decode("utf-8-sig"))
        return {entry["modId"] for entry in metadata.get("mods", [])}


def validate_libraries():
    arguments = owned(FIXTURE / FORGE_ARGS)
    require(arguments.is_file(), f"Forge argument file missing: {arguments}")
    content = arguments.read_text(encoding="utf-8")
    require("--launchTarget forgeserver" in content, "Forge arguments are not dedicated-server arguments")
    referenced = set(re.findall(r"libraries/[^\s;\"]+", content))
    missing = [name for name in referenced if not owned(FIXTURE / name).exists()]
    require(not missing, "Missing cached Forge dependencies: " + ", ".join(sorted(missing)))
    return len(referenced)


def read_properties():
    result = {}
    for line in (FIXTURE / "server.properties").read_text(encoding="utf-8").splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            key, value = line.split("=", 1)
            result[key] = value.replace("\\:", ":").replace("\\=", "=")
    return result


def write_properties(world):
    owned(FIXTURE / world)
    properties = {
        "server-ip": HOST, "server-port": str(PORT), "level-name": world,
        "level-type": "minecraft:flat", "online-mode": "false", "allow-flight": "true",
        "view-distance": "2", "simulation-distance": "2", "sync-chunk-writes": "true",
        "enable-rcon": "false", "enable-query": "false", "enable-command-block": "false",
        "max-players": "1", "spawn-protection": "0", "spawn-animals": "false",
        "spawn-monsters": "false", "spawn-npcs": "false", "generate-structures": "false",
        "motd": "Isolated native recovery audit",
        "generator-settings": json.dumps({"biome": "minecraft:plains", "features": False,
            "lakes": False, "layers": [{"block": "minecraft:bedrock", "height": 1},
                {"block": "minecraft:dirt", "height": 2}, {"block": "minecraft:grass_block", "height": 1}],
            "structure_overrides": []}, separators=(",", ":")),
    }
    owned(FIXTURE / "server.properties").write_text(
        "".join(f"{key}={value}\n" for key, value in properties.items()), encoding="utf-8")


def install_script(archive):
    copy_file(ROOT / "tools" / "iv_native_recovery.js",
              FIXTURE / "kubejs" / "server_scripts" / SCRIPT, archive)
    write_json(FIXTURE / "kubejs" / "iv_native_recovery_guard.json",
               {"isolated": True, "freshWorld": True, "test": "iv_native_recovery"})


def prepare(args):
    archive = FIXTURE / "preserved" / ("prepare-" + stamp())
    server = external_source(args.server_source)
    game = external_source(args.game_source)
    accepted = external_source(args.eula_source)
    eula_lines = accepted.read_text(encoding="utf-8-sig").splitlines()
    require(any(line.strip().lower() == "eula=true" for line in eula_lines),
            "An already accepted EULA file is required; the runner never accepts it automatically")
    count = copy_tree(server / "libraries", FIXTURE / "libraries", archive)
    copy_file(accepted, FIXTURE / "eula.txt", archive)
    selected = []
    for source in sorted((server / "mods").glob("*.jar")):
        identities = module_ids(source)
        if identities.intersection({"gtl_enhancedcore", "enhancedcore_audit"}):
            continue
        if source.name.startswith(("gtlcore-", "gtladditions-")):
            continue
        current = game / "mods" / source.name
        require(current.is_file(), f"Published server mod is absent from the player mod set: {source.name}")
        copy_file(current, FIXTURE / "mods" / current.name, archive)
        selected.append(current.name)
    require(selected, "No server-compatible mods were copied")
    dependencies = read_json(ROOT / "gradle" / "local-dependencies.json")
    for name in dependencies["implementation"]:
        if not name.startswith(("gtlcore-", "gtladditions-")):
            continue
        prefix = name.split("-", 1)[0] + "-"
        for stale in (FIXTURE / "mods").glob(prefix + "*.jar"):
            if stale.name != name:
                preserve(stale, archive)
        copy_file(ROOT / "libs" / name, FIXTURE / "mods" / name, archive)
    for name in ("config", "defaultconfigs"):
        copy_tree(game / name, FIXTURE / name, archive)
    for name in ("assets", "config", "data", "server_scripts", "startup_scripts"):
        source = game / "kubejs" / name
        if source.is_dir():
            copy_tree(source, FIXTURE / "kubejs" / name, archive)
    for name in ("skyblockbuilder", "quests_structures"):
        source = game / name
        if source.is_dir():
            copy_tree(source, FIXTURE / name, archive)
    rhino = game / "rhino.local.properties"
    if rhino.is_file():
        copy_file(rhino, FIXTURE / rhino.name, archive)
    install_script(archive)
    if not (FIXTURE / "server.properties").exists():
        write_properties("native-not-started")
    references = validate_libraries()
    mods = {path.name: digest(path) for path in sorted((FIXTURE / "mods").glob("*.jar"))}
    write_json(FIXTURE / "preparation.json", {
        "status": "PREPARED", "forgeStarted": False, "fixture": str(FIXTURE),
        "host": HOST, "port": PORT, "maxHeap": "4G", "librariesSource": str(server / "libraries"),
        "libraryFiles": count, "referencedLibraries": references, "eulaSource": str(accepted),
        "serverModAllowlist": str(server / "mods"), "readOnlyGameSource": str(game),
        "mods": mods,
        "script": SCRIPT, "scriptSha256": digest(FIXTURE / "kubejs" / "server_scripts" / SCRIPT),
        "candidateRequired": True,
    })
    print(f"Prepared {FIXTURE}: {len(mods)} server mods, {count} library files; Forge NOT started", flush=True)


def validate_candidates(core, audit, expected_sha):
    require(core.is_file() and audit.is_file(), "Both production and audit-runtime candidate jars are required")
    require("gtl_enhancedcore" in module_ids(core), "Production candidate has the wrong mod ID")
    require("enhancedcore_audit" in module_ids(audit), "Audit candidate has the wrong mod ID")
    if expected_sha:
        require(re.fullmatch(r"[0-9a-fA-F]{64}", expected_sha) is not None, "Expected SHA256 must contain all 64 hex digits")
        require(digest(core) == expected_sha.lower(), "Production candidate SHA256 differs from the authorized build")
    with zipfile.ZipFile(core) as archive:
        require("com/gtl/enhancedcore/common/recipe/iv/IvNativeRecoveryState.class" in archive.namelist(),
                "Production candidate predates the native recovery implementation")
        require(not any(name.startswith("com/gtl/enhancedcore/audit/") for name in archive.namelist()),
                "Audit-only classes leaked into the production jar")
        for language in ("zh_cn", "en_us"):
            translations = json.loads(archive.read(f"assets/gtl_enhancedcore/lang/{language}.json"))
            missing = [key for key in DIAGNOSTICS if "gtl_enhancedcore.diagnostic.iv_native_" + key not in translations]
            require(not missing, f"Native diagnostic keys missing in {language}: {missing}")
    with zipfile.ZipFile(audit) as archive:
        for helper in ("IvNativeFixture", "IvNativeRecoveryChecks"):
            require(f"com/gtl/enhancedcore/audit/{helper}.class" in archive.namelist(), f"Audit helper missing: {helper}")


def frozen_inputs():
    result = {"mods/" + path.name: digest(path) for path in (FIXTURE / "mods").glob("*.jar")}
    for relative in (FORGE_ARGS, Path("kubejs/server_scripts") / SCRIPT,
                     Path("kubejs/iv_native_recovery_guard.json"), Path("eula.txt")):
        result[str(relative)] = digest(FIXTURE / relative)
    properties = read_properties()
    result["server-settings"] = json.dumps({key: properties.get(key) for key in (
        "server-ip", "server-port", "level-name", "level-type", "online-mode", "enable-rcon", "enable-query")}, sort_keys=True)
    return result


def validate_result(payload, expected, returncode, complete, checkpoint_marker, timed_out, checkpoint, restart):
    require(not timed_out, "Runtime exceeded its deadline or failed to stop gracefully")
    require(returncode == 0, f"Server exit code is {returncode}, not 0")
    require(isinstance(payload, dict), "Result JSON is absent or is not an object")
    require(payload.get("status") == expected, f"Expected {expected}, got {payload.get('status')}")
    require(type(payload.get("checks")) is int and payload["checks"] > 0, "Result has no executed checks")
    if expected == "AWAIT_RESTART":
        require(checkpoint_marker, "Checkpoint JSON lacks its execution log marker")
        require(isinstance(checkpoint, dict) and checkpoint.get("phase") == "await_restart", "Restart checkpoint is missing")
        records = checkpoint.get("records")
        require(isinstance(records, list) and len(records) == len(MACHINES), "Checkpoint machine count is wrong")
        require({record.get("machine") for record in records} == MACHINES, "Checkpoint machine identities are wrong")
        for record in records:
            drive = record.get("drive")
            require(isinstance(drive, list) and len(drive) == 3 and all(type(coordinate) is int for coordinate in drive),
                    "Checkpoint lost the persisted AE drive position")
            try:
                uuid.UUID(record["id"])
                valid = int(record["parallel"]) > 0 and int(record["remaining"]) >= 0 and int(record["energyLeft"]) >= 0
            except (KeyError, ValueError, TypeError) as failure:
                raise ValidationError("Invalid committed checkpoint ledger") from failure
            require(valid and type(record.get("elapsed")) is int and record["elapsed"] >= 1,
                    "Checkpoint does not contain a paid active batch")
            require(isinstance(record.get("completion"), str) and record["completion"] not in ("", "[]"),
                    "Checkpoint lost committed products")
            if record["machine"] == ACTOR:
                require(record.get("emptyLockRecovery") is True and record.get("haltedOrderIsolation") is True,
                        "Checkpoint lost native lock/fault test evidence")
        return
    require(complete, "PASS JSON lacks the completion log marker")
    require(payload.get("physicalHatchRecovery") is True, "Physical energy hatch recovery was not exercised")
    require(payload.get("realServerRestart") is restart, "Real restart evidence differs from the requested round")
    require(type(payload.get("ticks")) is int and 0 < payload["ticks"] <= 12000, "Invalid runtime tick count")
    machines = payload.get("machines")
    require(isinstance(machines, list) and len(machines) == len(MACHINES), "PASS machine count is wrong")
    require({machine.get("machine") for machine in machines} == MACHINES, "PASS machine identities are wrong")
    for machine in machines:
        require(type(machine.get("jobs")) is int and machine["jobs"] == 0, "Accepted native orders did not retire")
        require(str(machine.get("outputs")) == ("75" if machine["machine"] == ACTOR else "72"),
                f"Output conservation failed: {machine['machine']}")
        if machine["machine"] == ACTOR:
            require(machine.get("emptyLockRecovery") is True and machine.get("haltedOrderIsolation") is True,
                    "Native lock or fault isolation regression was not exercised")
    if restart:
        require(isinstance(checkpoint, dict) and checkpoint.get("phase") == "complete", "Restart checkpoint did not complete")


def supervise(directory, phase, command, timeout, stop_grace=45):
    directory = owned(directory)
    phase = owned(phase)
    phase.mkdir(parents=True, exist_ok=True)
    temporary = owned(directory / "tmp")
    temporary.mkdir(parents=True, exist_ok=True)
    result_path = directory / "kubejs" / RESULT
    checkpoint_path = directory / "kubejs" / CHECKPOINT
    started = time.monotonic()
    deadline = None
    stopping = False
    timed_out = False
    complete = False
    checkpoint_marker = False
    log_failure = False
    lines = queue.Queue(maxsize=4096)
    process = subprocess.Popen(command, cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace", creationflags=NO_WINDOW,
        env=dict(os.environ, TEMP=str(temporary), TMP=str(temporary)))
    write_json(phase / "process.json", {"pid": process.pid, "command": command, "cwd": str(directory)})

    def drain():
        try:
            for line in process.stdout:
                lines.put(line)
        finally:
            lines.put(None)

    def stop():
        nonlocal stopping, deadline
        if stopping:
            return
        stopping = True
        deadline = time.monotonic() + stop_grace
        try:
            process.stdin.write("stop\n")
            process.stdin.flush()
        except (BrokenPipeError, OSError):
            pass

    reader = threading.Thread(target=drain, daemon=True)
    reader.start()
    try:
        with (phase / "console.log").open("w", encoding="utf-8") as log:
            while True:
                now = time.monotonic()
                if now - started > timeout and not timed_out:
                    timed_out = True
                    stop()
                if deadline is not None and now > deadline and process.poll() is None:
                    timed_out = True
                    process.terminate()
                    try:
                        process.wait(timeout=5)
                    except subprocess.TimeoutExpired:
                        process.kill()
                        process.wait(timeout=5)
                try:
                    line = lines.get(timeout=0.1)
                except queue.Empty:
                    line = ""
                if line is None:
                    break
                if line:
                    log.write(line)
                    log.flush()
                    if MARKER in line or "Mixin apply failed" in line or "Failed to start" in line:
                        print(line.rstrip(), flush=True)
                    if MARKER + " COMPLETE" in line:
                        complete = True
                        stop()
                    if MARKER + " CHECKPOINT" in line:
                        checkpoint_marker = True
                        if deadline is None:
                            deadline = now + stop_grace
                    if MARKER + " FAIL" in line or "Mixin apply failed" in line or "Failed to start the minecraft server" in line:
                        log_failure = True
                        stop()
                if result_path.is_file():
                    try:
                        current = read_json(result_path)
                    except (OSError, ValueError):
                        current = {}
                    if not isinstance(current, dict):
                        current = {}
                    if current.get("status") in ("PASS", "FAIL"):
                        stop()
                    elif current.get("status") == "AWAIT_RESTART" and deadline is None:
                        deadline = now + stop_grace
            try:
                process.wait(timeout=stop_grace)
            except subprocess.TimeoutExpired:
                timed_out = True
                process.kill()
                process.wait(timeout=5)
    finally:
        if process.poll() is None:
            stop()
            try:
                process.wait(timeout=stop_grace)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=5)
        reader.join(timeout=2)
        process.stdin.close()
        process.stdout.close()
    payload = read_json(result_path) if result_path.is_file() else None
    checkpoint = read_json(checkpoint_path) if checkpoint_path.is_file() else None
    if payload is not None:
        write_json(phase / RESULT, payload)
    if checkpoint is not None:
        write_json(phase / CHECKPOINT, checkpoint)
    native_log = Path(directory) / "logs" / "gtl-enhancedcore" / "iv-tasks.jsonl"
    if native_log.is_file():
        copy_file(native_log, phase / "iv-tasks.jsonl", phase / "preserved")
    outcome = {"processId": process.pid, "returncode": process.returncode, "complete": complete, "checkpointMarker": checkpoint_marker,
        "timedOut": timed_out, "logFailure": log_failure, "seconds": round(time.monotonic() - started, 3),
        "result": payload, "checkpoint": checkpoint}
    write_json(phase / "outcome.json", outcome)
    return outcome


def accept(outcome, expected, restart):
    require(not outcome["logFailure"], "Runtime emitted an explicit failure marker")
    validate_result(outcome["result"], expected, outcome["returncode"], outcome["complete"],
                    outcome["checkpointMarker"], outcome["timedOut"], outcome["checkpoint"], restart)


def run_round(args):
    require((FIXTURE / "preparation.json").is_file(), "Run prepare before starting Forge")
    require(args.timeout > 0, "Runtime deadline must be positive")
    validate_libraries()
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
        try:
            probe.bind((HOST, PORT))
        except OSError as failure:
            raise ValidationError(f"Port {HOST}:{PORT} is busy; no process was stopped") from failure
    core, audit = external_source(args.jar), external_source(args.audit_jar)
    validate_candidates(core, audit, args.expected_sha256)
    core_sha, audit_sha = digest(core), digest(audit)
    run_id = args.mode + "-" + stamp()
    run = owned(FIXTURE / "runs" / run_id)
    run.mkdir(parents=True)
    archive = FIXTURE / "preserved" / run_id
    for candidate in list((FIXTURE / "mods").glob("*.jar")):
        if module_ids(candidate).intersection({"gtl_enhancedcore", "enhancedcore_audit"}):
            preserve(candidate, archive)
    copy_file(core, FIXTURE / "mods" / core.name, archive)
    copy_file(audit, FIXTURE / "mods" / "enhancedcore-audit-runtime.jar", archive)
    require(digest(FIXTURE / "mods" / core.name) == core_sha
            and digest(FIXTURE / "mods" / "enhancedcore-audit-runtime.jar") == audit_sha,
            "Candidate changed while it was being installed")
    install_script(archive)
    for name in (RESULT, CHECKPOINT):
        preserve(FIXTURE / "kubejs" / name, archive)
    world = "native-" + run_id
    require(not (FIXTURE / world).exists(), "Fresh world path already exists")
    preserve(FIXTURE / "server.properties", archive)
    write_properties(world)
    properties = read_properties()
    require(properties["server-ip"] == HOST and properties["server-port"] == str(PORT), "Loopback port guard failed")
    restart = args.mode == "restart"
    java = shutil.which(args.java)
    require(java is not None, f"Java executable missing: {args.java}")
    command = [java, "-Dfile.encoding=UTF-8", "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
        "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9", "-Djava.net.useSystemProxies=false",
        "-Dgtl.enhancedcore.nativeRecovery=true", "-Xms512M", "-Xmx4G"]
    if restart:
        command.append("-Dgtl.enhancedcore.nativeRecoveryCheckpoint=true")
    command += ["@" + FORGE_ARGS.as_posix(), "nogui"]
    frozen = frozen_inputs()
    script_sha = digest(FIXTURE / "kubejs" / "server_scripts" / SCRIPT)
    write_json(run / "inputs.json", {"world": world, "mode": args.mode, "coreSource": str(core),
        "auditSource": str(audit), "frozenInputs": frozen, "command": command, "host": HOST, "port": PORT})
    write_json(run / "summary.json", {"status": "RUNNING", "mode": args.mode, "world": world,
        "candidateSha256": core_sha, "auditSha256": audit_sha, "scriptSha256": script_sha})
    try:
        first = supervise(FIXTURE, run / "phase-1", command, args.timeout)
        accept(first, "AWAIT_RESTART" if restart else "PASS", False)
        outcomes = [first]
        if restart:
            require(frozen_inputs() == frozen, "Candidate jars, script, guard or world settings changed before restart")
            require((FIXTURE / world / "level.dat").is_file(), "Server checkpoint did not persist the original world")
            preserve(FIXTURE / "kubejs" / RESULT, run / "phase-1" / "preserved")
            second = supervise(FIXTURE, run / "phase-2", command, args.timeout)
            accept(second, "PASS", True)
            outcomes.append(second)
        summary = {"status": "PASS", "mode": args.mode, "world": world, "realServerRestart": restart,
            "checks": sum(outcome["result"]["checks"] for outcome in outcomes),
            "phases": len(outcomes), "processIds": [outcome["processId"] for outcome in outcomes],
            "candidateSha256": core_sha, "auditSha256": audit_sha, "scriptSha256": script_sha, "result": outcomes[-1]["result"]}
        write_json(run / "summary.json", summary)
        write_json(FIXTURE / "latest.json", {"run": run_id, **summary})
        print(f"Native {args.mode} PASS: {summary['checks']} checks, {len(outcomes)} process phase(s); {run}", flush=True)
    except BaseException as failure:
        write_json(run / "summary.json", {"status": "FAIL", "mode": args.mode, "world": world, "error": str(failure),
            "candidateSha256": core_sha, "auditSha256": audit_sha, "scriptSha256": script_sha})
        raise


def sample_pass(restart=False):
    return {"status": "PASS", "checks": 300, "ticks": 123, "realServerRestart": restart,
        "physicalHatchRecovery": True, "machines": [
            {"machine": name, "jobs": 0, "outputs": "75" if name == ACTOR else "72",
             "emptyLockRecovery": name == ACTOR, "haltedOrderIsolation": name == ACTOR}
            for name in sorted(MACHINES)]}


def self_test():
    checks = 0

    def verify(payload, should_pass, **overrides):
        nonlocal checks
        arguments = {"expected": "PASS", "returncode": 0, "complete": True, "checkpoint_marker": False,
                     "timed_out": False, "checkpoint": None, "restart": False, **overrides}
        try:
            validate_result(payload, **arguments)
            passed = True
        except ValidationError:
            passed = False
        require(passed == should_pass, "JSON acceptance self-test failed")
        checks += 1

    verify(sample_pass(), True)
    verify(sample_pass(True), True, restart=True, checkpoint={"phase": "complete"})
    verify(sample_pass(), False, returncode=7)
    verify(None, False)
    verify(sample_pass(), False, complete=False)
    verify(sample_pass(), False, timed_out=True)
    verify(sample_pass(), False, restart=True, checkpoint={"phase": "complete"})
    for field, value in (("checks", 0), ("checks", True), ("ticks", 0), ("physicalHatchRecovery", False), ("status", "RUNNING")):
        payload = sample_pass()
        payload[field] = value
        verify(payload, False)
    for field, value in (("jobs", 1), ("outputs", "73"), ("emptyLockRecovery", False), ("haltedOrderIsolation", False)):
        payload = sample_pass()
        actor = next(machine for machine in payload["machines"] if machine["machine"] == ACTOR)
        actor[field] = value
        verify(payload, False)
    payload = sample_pass()
    payload["machines"][-1] = payload["machines"][0]
    verify(payload, False)
    checkpoint = {"phase": "await_restart", "records": [
        {"machine": name, "id": str(uuid.uuid4()), "parallel": "72", "remaining": "0",
         "energyLeft": "123", "elapsed": 1, "completion": "[retained_products]",
         "drive": [index * 8, 121, -4],
         "emptyLockRecovery": name == ACTOR, "haltedOrderIsolation": name == ACTOR}
        for index, name in enumerate(sorted(MACHINES))]}
    awaiting = {"status": "AWAIT_RESTART", "checks": 300}
    verify(awaiting, True, expected="AWAIT_RESTART", checkpoint_marker=True, checkpoint=checkpoint)
    verify(awaiting, False, expected="AWAIT_RESTART", checkpoint_marker=False, checkpoint=checkpoint)
    invalid = json.loads(json.dumps(checkpoint))
    invalid["records"][0]["parallel"] = "0"
    verify(awaiting, False, expected="AWAIT_RESTART", checkpoint_marker=True, checkpoint=invalid)
    invalid = json.loads(json.dumps(checkpoint))
    del invalid["records"][0]["drive"]
    verify(awaiting, False, expected="AWAIT_RESTART", checkpoint_marker=True, checkpoint=invalid)
    for drive in (None, [], [0, 121], [0, 121, -4, 0], [True, 121, -4], [0, 121, "-4"], [0, 121, -4.0]):
        invalid = json.loads(json.dumps(checkpoint))
        invalid["records"][0]["drive"] = drive
        verify(awaiting, False, expected="AWAIT_RESTART", checkpoint_marker=True, checkpoint=invalid)
    test_root = owned(FIXTURE / "self-tests" / stamp())
    fake = "\n".join((
        "import sys, time", "from pathlib import Path",
        "result = Path(sys.argv[1]); kind = sys.argv[3]",
        "if kind == 'timeout':",
        "    while True: print('continuous mock output', flush=True); time.sleep(0.005)",
        "if kind != 'missing': result.write_text(sys.argv[2], encoding='utf-8')",
        "if kind == 'checkpoint':",
        "    Path(sys.argv[4]).write_text(sys.argv[5], encoding='utf-8')",
        "    print('[NATIVE_RECOVERY] CHECKPOINT mock saved', flush=True); sys.exit(0)",
        "print('[NATIVE_RECOVERY] COMPLETE mock process', flush=True)",
        "for line in sys.stdin:",
        "    if line.strip() == 'stop': sys.exit(7 if kind == 'bad-exit' else 0)",
    ))
    for kind in ("pass", "bad-exit", "missing", "timeout", "checkpoint"):
        directory = owned(test_root / kind)
        (directory / "kubejs").mkdir(parents=True)
        payload = awaiting if kind == "checkpoint" else sample_pass()
        command = [sys.executable, "-u", "-c", fake, str(directory / "kubejs" / RESULT), json.dumps(payload), kind,
                   str(directory / "kubejs" / CHECKPOINT), json.dumps(checkpoint)]
        outcome = supervise(directory, directory / "phase", command, 0.5 if kind == "timeout" else 5, stop_grace=0.5)
        try:
            accept(outcome, "AWAIT_RESTART" if kind == "checkpoint" else "PASS", False)
            passed = True
        except ValidationError:
            passed = False
        require(passed == (kind in ("pass", "checkpoint")), f"Process supervision self-test failed: {kind}")
        checks += 1
    write_json(test_root / "summary.json", {"status": "PASS", "checks": checks, "forgeStarted": False,
                                            "scope": "runner JSON acceptance and subprocess supervision only"})
    print(f"Runner self-test PASS: {checks} checks; Forge NOT started; {test_root}", flush=True)


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="Dedicated native recovery Forge sidecar; never runs in the player instance or _probe")
    parser.add_argument("mode", choices=("prepare", "self-test", "fresh", "restart"))
    parser.add_argument("--server-source", type=Path, default=SERVER)
    parser.add_argument("--game-source", type=Path, default=GAME)
    parser.add_argument("--eula-source", type=Path, default=EULA)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--audit-jar", type=Path)
    parser.add_argument("--expected-sha256")
    parser.add_argument("--java", default="java")
    parser.add_argument("--timeout", type=float, default=1200)
    args = parser.parse_args()
    try:
        ensure_fixture()
        with FixtureLock(args.mode):
            if args.mode == "prepare":
                prepare(args)
            elif args.mode == "self-test":
                self_test()
            else:
                require(args.jar is not None and args.audit_jar is not None, "Explicit --jar and --audit-jar are required to start Forge")
                run_round(args)
        return 0
    except KeyboardInterrupt:
        print("Native runner interrupted; subprocess stopped and evidence preserved", file=sys.stderr)
        return 130
    except (ValidationError, OSError, ValueError, zipfile.BadZipFile) as failure:
        print(f"Native runner FAIL: {failure}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
