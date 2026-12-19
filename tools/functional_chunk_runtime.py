"""Prepare and run an isolated chunk-unload probe without touching a player instance."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import time
import tomllib
from datetime import datetime, timedelta, timezone
import zipfile

ROOT = Path(__file__).resolve().parents[1]
AUDIT = ROOT / "_audit"
SOURCE = ROOT / "_probe" / "iv-runtime-20260918"
DEFAULT_FIXTURE = AUDIT / "functional-chunk-unload-20260930"
KIND = "enhancedcore-functional-chunk-unload"
FORGE_ARGS = Path("libraries/net/minecraftforge/forge/1.20.1-47.4.16/win_args.txt")
RESULT = Path("kubejs/functional_chunk_unload_results.json")
WINDOWLESS = getattr(subprocess, "CREATE_NO_WINDOW", 0)


def stamp():
    return datetime.now(timezone(timedelta(hours=8))).strftime("%Y%m%d-%H%M%S-%f")


def digest(path):
    hasher = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            hasher.update(chunk)
    return hasher.hexdigest()


def jar_info(path):
    with zipfile.ZipFile(path) as archive:
        names = set(archive.namelist())
        data = (tomllib.loads(archive.read("META-INF/mods.toml").decode("utf-8-sig"))
                if "META-INF/mods.toml" in names else {})
    mods = data.get("mods", [])
    return {"name": path.name, "sha256": digest(path),
            "ids": [mod["modId"] for mod in mods],
            "versions": {mod["modId"]: str(mod.get("version", "")) for mod in mods}}


def free_port(port):
    if not 1024 <= port <= 65535:
        raise ValueError("The fixture port must be between 1024 and 65535")
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
        if hasattr(socket, "SO_EXCLUSIVEADDRUSE"):
            listener.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
        listener.bind(("127.0.0.1", port))


class Fixture:
    def __init__(self, path):
        audit = AUDIT.resolve()
        if not audit.is_relative_to(ROOT.resolve()):
            raise ValueError("The workspace _audit directory must not redirect outside the workspace")
        self.path = path.resolve()
        if self.path == audit or not self.path.is_relative_to(audit):
            raise ValueError("The fixture must resolve strictly inside the workspace _audit directory")
        self.archive = self.path / "preserved" / stamp()
        self.lock = None

    def mutable(self, path):
        resolved = path.resolve()
        if not resolved.is_relative_to(self.path):
            raise ValueError(f"Refusing to write outside this fixture: {resolved}")
        return resolved

    def mkdir(self, path):
        path = self.mutable(path)
        path.mkdir(parents=True, exist_ok=True)
        return path

    def preserve(self, path):
        path = self.mutable(path)
        if not path.exists():
            return None
        if not path.is_file():
            raise ValueError(f"Only individual fixture files can be moved to preservation: {path}")
        destination = self.mutable(self.archive / path.relative_to(self.path))
        self.mkdir(destination.parent)
        if destination.exists():
            destination = self.mutable(destination.with_name(stamp() + "-" + destination.name))
        path.rename(destination)
        return str(destination.relative_to(self.path))

    def copy(self, source, destination):
        source = source.resolve(strict=True)
        destination = self.mutable(destination)
        expected = digest(source)
        if destination.is_file() and digest(destination) == expected:
            return expected
        self.preserve(destination)
        self.mkdir(destination.parent)
        shutil.copy2(source, destination)
        if digest(destination) != expected:
            raise RuntimeError(f"Copy verification failed: {source} -> {destination}")
        return expected

    def write(self, destination, text):
        destination = self.mutable(destination)
        if destination.is_file() and destination.read_text(encoding="utf-8") == text:
            return
        self.preserve(destination)
        self.mkdir(destination.parent)
        destination.write_text(text, encoding="utf-8", newline="\n")

    def write_json(self, destination, data):
        self.write(destination, json.dumps(data, ensure_ascii=False, indent=2) + "\n")

    def inventory(self):
        return [jar_info(self.mutable(path)) for path in sorted((self.path / "mods").glob("*.jar"))]

    def install_jar(self, source):
        source = source.resolve(strict=True)
        incoming = jar_info(source)
        if not incoming["ids"]:
            raise ValueError(f"A standalone mod is required, not a mapped compile-only library: {source}")
        destination = self.mutable(self.path / "mods" / source.name)
        incoming_ids = set(incoming["ids"])
        for current in sorted((self.path / "mods").glob("*.jar")):
            current = self.mutable(current)
            info = jar_info(current)
            if incoming_ids.intersection(info["ids"]):
                if current == destination and info["sha256"] == incoming["sha256"]:
                    continue
                if current == source:
                    raise ValueError("The staging source cannot be moved while replacing itself")
                self.preserve(current)
        self.copy(source, destination)
        return incoming

    def __enter__(self):
        owner = self.path / "fixture.json"
        if self.path.exists() and not owner.is_file():
            raise ValueError("Refusing to modify an existing directory without this fixture's ownership marker")
        self.mkdir(self.path)
        if owner.is_file():
            data = json.loads(self.mutable(owner).read_text(encoding="utf-8"))
            if data.get("kind") != KIND or data.get("source") != str(SOURCE.resolve()):
                raise ValueError("The fixture ownership marker does not match this launcher/source")
        lock_path = self.mutable(self.path / "launcher.lock")
        self.lock = lock_path.open("a+b")
        if lock_path.stat().st_size == 0:
            self.lock.write(b"\0")
            self.lock.flush()
        self.lock.seek(0)
        if os.name == "nt":
            import msvcrt
            msvcrt.locking(self.lock.fileno(), msvcrt.LK_NBLCK, 1)
        else:
            import fcntl
            fcntl.flock(self.lock.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        return self

    def __exit__(self, exception_type, exception, traceback):
        if self.lock is not None:
            self.lock.close()


def libraries_link(fixture):
    source = (SOURCE / "libraries").resolve(strict=True)
    destination = fixture.path / "libraries"
    if destination.exists():
        if destination.resolve() != source:
            raise ValueError("The fixture libraries must reference the approved read-only source libraries")
        return
    fixture.mutable(destination)
    if os.name == "nt":
        quoted_destination = "'" + str(destination).replace("'", "''") + "'"
        quoted_source = "'" + str(source).replace("'", "''") + "'"
        command = ("$ErrorActionPreference='Stop'; New-Item -ItemType Junction -Path "
                   + quoted_destination + " -Target " + quoted_source + " | Out-Null")
        subprocess.run(["powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive", "-Command", command],
                       check=True, capture_output=True, creationflags=WINDOWLESS)
    else:
        destination.symlink_to(source, target_is_directory=True)
    if destination.resolve() != source:
        raise RuntimeError("The read-only libraries reference was not created correctly")


def copy_tree(fixture, name):
    source = (SOURCE / name).resolve(strict=True)
    copied = []
    for path in sorted(source.rglob("*")):
        if path.is_file():
            if not path.resolve().is_relative_to(source):
                raise ValueError(f"A source configuration file escapes its declared tree: {path}")
            relative = path.relative_to(source)
            checksum = fixture.copy(path, fixture.path / name / relative)
            copied.append({"path": str(Path(name) / relative), "sha256": checksum})
    return copied


def configure(fixture, port, world):
    path = fixture.mutable(fixture.path / "server.properties")
    values = {"server-ip": "127.0.0.1", "server-port": str(port), "level-name": world,
              "enable-query": "false", "query.port": str(port), "enable-rcon": "false",
              "online-mode": "false", "view-distance": "2", "simulation-distance": "2"}
    lines = []
    seen = set()
    for line in path.read_text(encoding="utf-8").splitlines():
        key = line.partition("=")[0].strip()
        if key in values:
            line = key + "=" + values[key]
            seen.add(key)
        lines.append(line)
    lines.extend(key + "=" + value for key, value in values.items() if key not in seen)
    fixture.write(path, "\n".join(lines) + "\n")


def verify_layout(fixture, port):
    owner = json.loads(fixture.mutable(fixture.path / "fixture.json").read_text(encoding="utf-8"))
    if owner.get("phase") != "ready":
        raise ValueError("Fixture preparation has not completed")
    eula = fixture.mutable(fixture.path / "eula.txt").read_text(encoding="utf-8")
    if "eula=true" not in eula.splitlines():
        raise ValueError("The source's accepted EULA must be retained verbatim")
    settings = dict(line.split("=", 1) for line in
                    fixture.mutable(fixture.path / "server.properties").read_text(encoding="utf-8").splitlines()
                    if "=" in line and not line.lstrip().startswith("#"))
    if settings.get("server-ip") != "127.0.0.1" or settings.get("server-port") != str(port):
        raise ValueError("The server must be bound to the requested loopback-only port")
    if settings.get("enable-query") != "false" or settings.get("enable-rcon") != "false":
        raise ValueError("Query and RCON must remain disabled")
    if (fixture.path / "libraries").resolve() != (SOURCE / "libraries").resolve():
        raise ValueError("Unexpected libraries reference")
    arguments = (fixture.path / FORGE_ARGS).read_text(encoding="utf-8")
    if "--launchTarget forgeserver" not in arguments or "--fml.forgeVersion 47.4.16" not in arguments:
        raise ValueError("The approved Forge 47.4.16 server arguments are required")
    if "--gameDir" in arguments or "--world" in arguments or str(SOURCE) in arguments:
        raise ValueError("Server arguments must not redirect the isolated game/world directory")
    libraries = sorted(set(re.findall(r"libraries[/\\][^;\s]+\.jar", arguments)))
    for library in libraries:
        resolved = (fixture.path / library).resolve(strict=True)
        if not resolved.is_relative_to((SOURCE / "libraries").resolve()) or not resolved.is_file():
            raise ValueError(f"A server library escapes the approved read-only tree: {library}")
    for retired in ("zzz_iv_verification.js", "zzz_enhanced_audit.js"):
        if (fixture.path / "kubejs/server_scripts" / retired).exists():
            raise ValueError(f"An old audit script is still active: {retired}")
    if (fixture.path / "mods/iv-runtime-fixture.jar").exists():
        raise ValueError("The old IV-only Java fixture must not remain active")
    installed = fixture.mutable(fixture.path / "kubejs/server_scripts/zzz_functional_chunk_unload_probe.js")
    if digest(installed) != digest(ROOT / "tools/functional_chunk_unload_probe.js"):
        raise ValueError("The isolated probe script differs from the current workspace source")
    ids = [mod_id for info in fixture.inventory() for mod_id in info["ids"]]
    if len(ids) != len(set(ids)):
        raise ValueError("Duplicate standalone mod IDs exist in the fixture")
    free_port(port)
    return {"fixture": str(fixture.path), "port": port, "bind": "127.0.0.1",
            "active_jars": len(fixture.inventory()), "verified_server_libraries": len(libraries)}


def prepare(fixture, port):
    owner_path = fixture.path / "fixture.json"
    if owner_path.exists():
        owner = json.loads(owner_path.read_text(encoding="utf-8"))
        if owner.get("phase") == "ready":
            fixture.copy(ROOT / "tools/functional_chunk_unload_probe.js",
                         fixture.path / "kubejs/server_scripts/zzz_functional_chunk_unload_probe.js")
            return verify_layout(fixture, port)
    eula = (SOURCE / "eula.txt").read_text(encoding="utf-8")
    if "eula=true" not in eula.splitlines():
        raise ValueError("The approved source fixture does not contain an accepted EULA")
    source_mods = sorted((SOURCE / "mods").glob("*.jar"))
    if len(source_mods) != 77:
        raise ValueError(f"Expected the approved 77-JAR server fixture, found {len(source_mods)}")
    free_port(port)
    owner = {"schema": 1, "kind": KIND, "source": str(SOURCE.resolve()), "phase": "preparing"}
    fixture.write_json(owner_path, owner)
    libraries_link(fixture)
    source_inventory = []
    for path in source_mods:
        info = jar_info(path)
        fixture.copy(path, fixture.path / "mods" / path.name)
        source_inventory.append(info)
    copied_files = []
    for name in ("config", "defaultconfigs", "kubejs"):
        copied_files.extend(copy_tree(fixture, name))
    for name in ("eula.txt", "server.properties", "rhino.local.properties"):
        fixture.copy(SOURCE / name, fixture.path / name)
    retired = []
    for relative in ("mods/iv-runtime-fixture.jar", "kubejs/server_scripts/zzz_iv_verification.js",
                     "kubejs/server_scripts/zzz_enhanced_audit.js", "kubejs/enhanced_audit_checkpoint.json",
                     "kubejs/enhanced_megastructure_manifest.json", str(RESULT)):
        preserved = fixture.preserve(fixture.path / relative)
        if preserved is not None:
            retired.append(preserved)
    dependencies = json.loads((ROOT / "gradle/local-dependencies.json").read_text(encoding="utf-8"))
    synced = []
    skipped = []
    for names in dependencies.values():
        for name in names:
            candidate = ROOT / "libs" / name
            info = jar_info(candidate)
            if not info["ids"]:
                skipped.append({"name": name, "reason": "not a standalone runtime mod"})
                continue
            synced.append(fixture.install_jar(candidate))
    fixture.copy(ROOT / "tools/functional_chunk_unload_probe.js",
                 fixture.path / "kubejs/server_scripts/zzz_functional_chunk_unload_probe.js")
    configure(fixture, port, "functional-chunk-unload-ready")
    owner.update({"phase": "ready", "prepared_at": stamp(), "source_jar_count": len(source_inventory),
                  "copied_configuration_files": len(copied_files), "bind": "127.0.0.1", "port": port,
                  "worlds_copied": False, "server_started": False})
    fixture.write_json(fixture.path / "preparation.json", {
        "source_mods": source_inventory, "configuration_files": copied_files,
        "synced_dependencies": synced, "skipped_compile_libraries": skipped,
        "retired_test_files": retired, "active_mods": fixture.inventory()})
    fixture.write_json(owner_path, owner)
    return verify_layout(fixture, port)


def verify_artifacts(core, helper, expected_core, expected_helper):
    if not expected_core or not re.fullmatch(r"[0-9a-fA-F]{64}", expected_core):
        raise ValueError("Running requires --core-sha256 with the main agent's exact formal artifact SHA-256")
    core = core.resolve(strict=True)
    helper = helper.resolve(strict=True)
    core_info = jar_info(core)
    helper_info = jar_info(helper)
    if core_info["sha256"] != expected_core.lower():
        raise ValueError("Core artifact SHA-256 mismatch")
    if expected_helper and helper_info["sha256"] != expected_helper.lower():
        raise ValueError("Helper artifact SHA-256 mismatch")
    if "gtl_enhancedcore" not in core_info["ids"] or "enhancedcore_audit" not in helper_info["ids"]:
        raise ValueError("The requested core/helper do not declare the expected mod IDs")
    with zipfile.ZipFile(core) as archive:
        required = {"com/gtl/enhancedcore/mixin/mc/ChunkBlockEntityRemovalMixin.class",
                    "com/gtl/enhancedcore/common/util/BlockEntityRemovalSnapshot.class"}
        if not required.issubset(archive.namelist()):
            raise ValueError("The formal core does not contain the compiled unload snapshot fix")
        mixins = json.loads(archive.read("gtl_enhancedcore.mixins.json"))
        if "mc.ChunkBlockEntityRemovalMixin" not in mixins.get("mixins", []):
            raise ValueError("The production unload Mixin is not registered in the core jar")
        refmap = json.loads(archive.read("gtl_enhancedcore.refmap.json"))
        targets = refmap.get("mappings", {}).get(
            "com/gtl/enhancedcore/mixin/mc/ChunkBlockEntityRemovalMixin", {})
        if "m_187957_()V" not in targets.get("clearAllBlockEntities()V", ""):
            raise ValueError("The formal core is missing the verified SRG unload target mapping")
    with zipfile.ZipFile(helper) as archive:
        required = {"com/gtl/enhancedcore/audit/ChunkUnloadDiagnosticsChecks$RuntimeChecks.class",
                    "com/gtl/enhancedcore/audit/mixin/ChunkUnloadAuditMixin.class"}
        if not required.issubset(archive.namelist()):
            raise ValueError("The helper does not contain the actual runtime probe classes")
        runtime_checks = archive.read("com/gtl/enhancedcore/audit/ChunkUnloadDiagnosticsChecks$RuntimeChecks.class")
        if any(symbol not in runtime_checks for symbol in
               (b"runResults", b"tickerRebindingVerified", b"tickerRebindingCycles")):
            raise ValueError("The helper lacks the final ticker-rebinding JSON contract; rebuild the audit helper")
        mixins = json.loads(archive.read("enhancedcore_audit.mixins.json"))
        if "ChunkUnloadAuditMixin" not in mixins.get("mixins", []):
            raise ValueError("The runtime unload diagnostic Mixin is not registered")
    return core_info, helper_info


def validate_round(fixture, run, exit_code, timed_out, crashed, expected_artifacts):
    errors = []
    if exit_code != 0:
        errors.append(f"Server exit code is {exit_code}, not zero")
    if timed_out:
        errors.append("The server exceeded the bounded timeout")
    if crashed:
        errors.append("The server created new crash reports")
    result_path = fixture.mutable(fixture.path / RESULT)
    result = None
    if not result_path.is_file():
        errors.append("The real-LevelChunk probe did not produce its JSON result")
    else:
        fixture.copy(result_path, run / "probe-result.json")
        try:
            result = json.loads(result_path.read_text(encoding="utf-8"))
            if result.get("schema") != 1 or result.get("passed") is not True:
                errors.append("The probe JSON reports failure or an unsupported schema")
            for key in ("originalControlCmeConfirmed", "productionSnapshotChecksPassed",
                        "tickerNullBindingVerified", "tickerRebindingVerified"):
                if result.get(key) is not True:
                    errors.append(f"The JSON does not explicitly confirm {key}")
            assertions = result.get("assertions")
            if (isinstance(assertions, bool) or not isinstance(assertions, (int, float))
                    or assertions < 1754 or int(assertions) != assertions):
                errors.append("The complete real-LevelChunk assertion set did not execute")
            if result.get("tickerRebindingCycles") != 8:
                errors.append("The eight real ticker rebind/re-clear cycles did not execute")
            if result.get("historicalWriterIdentified") is not False:
                errors.append("The probe must not claim attribution of the historical crash writer")
            if result.get("playerInstanceModified") is not False:
                errors.append("The probe must explicitly retain the player-instance safety boundary")
        except (ValueError, TypeError, AttributeError) as failure:
            errors.append(f"Invalid probe result JSON: {failure}")
    log_path = fixture.mutable(run / "server.log")
    log = log_path.read_text(encoding="utf-8", errors="replace")
    controls = []
    unexpected_cme = []
    for report in log.split("[chunk-unload-audit]")[1:]:
        report = report.split("reportBudget", 1)[0]
        if "originalFailure=java.util.ConcurrentModificationException" not in report:
            continue
        if "phase=setRemoved-vanilla-control " in report:
            controls.append(report)
        else:
            unexpected_cme.append(report[:500])
    if len(controls) != 1:
        errors.append("Exactly one independently failing original-traversal CME control report is required")
    else:
        for proof in ("traversal=java.util.HashMap$Values@", "source=getBlockEntity.removed/m_5685_",
                      "sameThread=true", "result=RETURNED previous=",
                      "ChunkUnloadDiagnosticsChecks$RuntimeChecks$ProbeBlockEntity"):
            if proof not in controls[0]:
                errors.append(f"The original traversal control lacks write-stack evidence: {proof}")
    if unexpected_cme:
        errors.append("A non-control unload traversal also threw CME")
    if ("[FUNCTIONAL_CHUNK_UNLOAD] FAIL" in log or "Mixin apply failed" in log
            or re.search(r"zzz_functional_chunk_unload_probe\.js#\d+: Error in 'ServerEvents\.(loaded|tick)'", log)):
        errors.append("The server log contains probe or Mixin application failure")
    inventory = fixture.inventory()
    for expected in expected_artifacts:
        matching = [info for info in inventory if set(expected["ids"]).intersection(info["ids"])]
        if len(matching) != 1 or matching[0]["sha256"] != expected["sha256"]:
            errors.append(f"The staged {expected['ids']} artifact identity changed during execution")
    return {"passed": not errors, "errors": errors, "exit_code": exit_code,
            "timed_out": timed_out, "new_crash_reports": crashed,
            "probe": result, "original_traversal_cme_reports": len(controls),
            "unexpected_unload_cme_reports": len(unexpected_cme), "server_log_sha256": digest(log_path),
            "staged_mods": inventory}


def run_round(fixture, args, index, artifacts):
    verify_layout(fixture, args.port)
    run = fixture.mkdir(fixture.path / "runs" / (stamp() + f"-round-{index}"))
    fixture.preserve(fixture.path / RESULT)
    configure(fixture, args.port, "functional-chunk-unload-" + run.name)
    crash_directory = fixture.mutable(fixture.path / "crash-reports")
    previous_crashes = set(crash_directory.glob("*.txt"))
    command = [args.java, "-Dfile.encoding=UTF-8", "-Xms1G", "-Xmx8G",
               "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
               "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
               "-Dgtl.enhancedcore.chunkUnloadProbe=true", "-Dgtl.enhancedcore.chunkUnloadAudit=true",
               "-Dgtl.enhancedcore.chunkUnloadAudit.reports=64",
               "-Dgtl.enhancedcore.chunkUnloadAudit.failures=8", "@" + FORGE_ARGS.as_posix(), "nogui"]
    environment = dict(os.environ, TEMP=r"C:\Windows\Temp", TMP=r"C:\Windows\Temp")
    fixture.write_json(run / "launch.json", {"command": command, "cwd": str(fixture.path),
                                             "TEMP": environment["TEMP"], "TMP": environment["TMP"],
                                             "artifacts": artifacts})
    started = time.monotonic()
    timed_out = False
    startup_failure = None
    log_path = fixture.mutable(run / "server.log")
    with log_path.open("w", encoding="utf-8") as log:
        process = subprocess.Popen(command, cwd=fixture.path, env=environment, stdin=subprocess.PIPE,
                                   stdout=log, stderr=subprocess.STDOUT, text=True, encoding="utf-8",
                                   errors="replace", creationflags=WINDOWLESS)
        fixture.write_json(run / "process.json", {"pid": process.pid, "cwd": str(fixture.path),
                                                  "started_at": stamp()})
        try:
            while True:
                remaining = args.timeout - (time.monotonic() - started)
                if remaining <= 0:
                    timed_out = True
                    break
                try:
                    exit_code = process.wait(timeout=min(1, remaining))
                    break
                except subprocess.TimeoutExpired:
                    current_log = log_path.read_text(encoding="utf-8", errors="replace")
                    error = re.search(
                        r"[^\n]*zzz_functional_chunk_unload_probe\.js#\d+: Error in 'ServerEvents\.(?:loaded|tick)'[^\n]*",
                        current_log)
                    if error:
                        startup_failure = error.group(0)
                        print("PROBE ERROR: " + startup_failure, flush=True)
                        break
            if timed_out or startup_failure:
                try:
                    process.stdin.write("stop\n")
                    process.stdin.flush()
                except (BrokenPipeError, OSError):
                    pass
                try:
                    exit_code = process.wait(timeout=30)
                except subprocess.TimeoutExpired:
                    process.terminate()
                    try:
                        exit_code = process.wait(timeout=10)
                    except subprocess.TimeoutExpired:
                        process.kill()
                        exit_code = process.wait(timeout=10)
        finally:
            process.stdin.close()
    crashed = []
    for report in sorted(set(crash_directory.glob("*.txt")) - previous_crashes):
        fixture.copy(report, run / "crash-reports" / report.name)
        crashed.append(str(report.relative_to(fixture.path)))
    result = validate_round(fixture, run, exit_code, timed_out, crashed, artifacts)
    if startup_failure:
        result["errors"].append("The KubeJS probe entry failed: " + startup_failure)
        result["passed"] = False
    result.update({"round": index, "duration_seconds": round(time.monotonic() - started, 3),
                   "run_directory": str(run), "server_started": True,
                   "probe_entry_failure": startup_failure})
    fixture.write_json(run / "validation.json", result)
    print(json.dumps({"round": index, "passed": result["passed"], "exit_code": exit_code,
                      "run_directory": str(run), "errors": result["errors"]}, ensure_ascii=False), flush=True)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group(required=True)
    modes.add_argument("--prepare", action="store_true", help="Prepare only; never starts Java or waits for artifacts")
    modes.add_argument("--check", action="store_true", help="Verify an already prepared fixture without starting Java")
    modes.add_argument("--run", action="store_true", help="Run only after receiving the formal core SHA-256")
    parser.add_argument("--fixture", type=Path, default=DEFAULT_FIXTURE)
    parser.add_argument("--core", type=Path)
    parser.add_argument("--helper", type=Path)
    parser.add_argument("--core-sha256")
    parser.add_argument("--helper-sha256")
    parser.add_argument("--port", type=int, default=25579)
    parser.add_argument("--rounds", type=int, choices=range(1, 9), default=1)
    parser.add_argument("--timeout", type=int, default=600)
    parser.add_argument("--java", default=shutil.which("java") or "java")
    args = parser.parse_args()
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    if not 30 <= args.timeout <= 1800:
        parser.error("--timeout must be between 30 and 1800 seconds")
    artifacts = None
    if args.run:
        if not args.core or not args.helper:
            parser.error("--run requires --core and --helper; missing artifacts are not polled")
        artifacts = verify_artifacts(args.core, args.helper, args.core_sha256, args.helper_sha256)
    with Fixture(args.fixture) as fixture:
        if args.prepare:
            result = prepare(fixture, args.port)
            print("READY " + json.dumps(result, ensure_ascii=False), flush=True)
            return 0
        if args.check:
            result = verify_layout(fixture, args.port)
            print("READY " + json.dumps(result, ensure_ascii=False), flush=True)
            return 0
        verify_layout(fixture, args.port)
        for path in (args.core, args.helper):
            fixture.install_jar(path)
        completed = []
        for index in range(1, args.rounds + 1):
            result = run_round(fixture, args, index, artifacts)
            completed.append(result)
            if not result["passed"]:
                break
        summary = {"requested_rounds": args.rounds, "completed_rounds": len(completed),
                   "passed": len(completed) == args.rounds and all(result["passed"] for result in completed),
                   "rounds": completed, "artifacts": artifacts}
        fixture.write_json(fixture.path / "runs" / (stamp() + "-summary.json"), summary)
        return 0 if summary["passed"] else 1


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, ValueError, RuntimeError, zipfile.BadZipFile, subprocess.SubprocessError) as failure:
        print(f"ERROR: {failure}", file=sys.stderr, flush=True)
        raise SystemExit(2)
