import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import shutil
import socket
import subprocess
import threading
import time
import tomllib
import zipfile


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "_probe/iv-runtime-20260918"
DEFAULT_FIXTURE = ROOT / "_audit/functional-module-runtime-20260930"
KIND = "enhancedcore-functional-module-runtime"
PORT = 25581
MARKER = "[MODULE_STABILITY] "
FORGE_ARGS = Path("libraries/net/minecraftforge/forge/1.20.1-47.4.16/win_args.txt")
PROBE_SCRIPT = Path("kubejs/server_scripts/zzz_functional_module_probe.js")
CHECKPOINT = Path("kubejs/module_stability_checkpoint.json")
RESULT = Path("kubejs/module_stability_result.json")
JOURNAL = Path("kubejs/module_stability_config_backup.json")
NBT_MISMATCH = Path("kubejs/module_stability_nbt_mismatch.json")
WINDOWLESS = getattr(subprocess, "CREATE_NO_WINDOW", 0)
active_process = None


def stamp():
    return time.strftime("%Y%m%d-%H%M%S") + "-" + str(time.time_ns() % 1_000_000_000)


def digest(path):
    hasher = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            hasher.update(chunk)
    return hasher.hexdigest()


def jar_info(path):
    with zipfile.ZipFile(path) as archive:
        names = set(archive.namelist())
        metadata = (tomllib.loads(archive.read("META-INF/mods.toml").decode("utf-8-sig"))
                    if "META-INF/mods.toml" in names else {})
    return {"name": path.name, "sha256": digest(path),
            "ids": [entry["modId"] for entry in metadata.get("mods", [])]}


def free_port():
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
        if hasattr(socket, "SO_EXCLUSIVEADDRUSE"):
            listener.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
        listener.bind(("127.0.0.1", PORT))


class Fixture:
    def __init__(self, path):
        audit = (ROOT / "_audit").resolve(strict=True)
        self.path = path.resolve()
        if not audit.is_relative_to(ROOT.resolve()) or self.path == audit or not self.path.is_relative_to(audit):
            raise ValueError("Fixture must resolve strictly inside this project's real _audit directory")
        self.preservation = self.path / "preserved" / stamp()
        self.lock = None

    def mutable(self, path):
        resolved = path.resolve()
        if not resolved.is_relative_to(self.path):
            raise ValueError(f"Write escaped the independent fixture: {resolved}")
        return resolved

    def preserve(self, path):
        path = self.mutable(path)
        if not path.exists():
            return
        if not path.is_file():
            raise ValueError(f"Only individual files can be preserved: {path}")
        target = self.mutable(self.preservation / path.relative_to(self.path))
        target.parent.mkdir(parents=True, exist_ok=True)
        if target.exists():
            target = target.with_name(stamp() + "-" + target.name)
        path.rename(target)

    def copy(self, source, target):
        source = source.resolve(strict=True)
        target = self.mutable(target)
        checksum = digest(source)
        if target.is_file() and digest(target) == checksum:
            return checksum
        self.preserve(target)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target)
        if digest(target) != checksum or digest(source) != checksum:
            raise RuntimeError(f"Source/copy changed during isolated preparation: {source}")
        return checksum

    def write(self, target, text):
        target = self.mutable(target)
        if target.is_file() and target.read_text(encoding="utf-8") == text:
            return
        self.preserve(target)
        target.parent.mkdir(parents=True, exist_ok=True)
        temporary = self.mutable(target.with_name(target.name + ".tmp-" + stamp()))
        try:
            temporary.write_text(text, encoding="utf-8", newline="\n")
            temporary.replace(target)
        finally:
            if temporary.exists():
                temporary.unlink()

    def write_json(self, target, value):
        self.write(target, json.dumps(value, ensure_ascii=False, indent=2) + "\n")

    def read_json(self, relative):
        return json.loads(self.mutable(self.path / relative).read_text(encoding="utf-8"))

    def install(self, source):
        info = jar_info(source)
        if not info["ids"]:
            raise ValueError(f"Not a standalone runtime mod: {source}")
        target = self.mutable(self.path / "mods" / source.name)
        for previous in sorted((self.path / "mods").glob("*.jar")):
            if previous != target and set(jar_info(previous)["ids"]).intersection(info["ids"]):
                self.preserve(previous)
        self.copy(source, target)
        return info

    def inventory(self):
        return [jar_info(self.mutable(path)) for path in sorted((self.path / "mods").glob("*.jar"))]

    def __enter__(self):
        self.path.mkdir(parents=True, exist_ok=True)
        owner_path = self.mutable(self.path / "module-fixture.json")
        if owner_path.exists() and self.read_json("module-fixture.json").get("kind") != KIND:
            raise ValueError("This directory belongs to another fixture")
        if not owner_path.exists() and any(path.name != ".module-runner.lock" for path in self.path.iterdir()):
            raise ValueError("Refusing to take ownership of a populated unrelated directory")
        self.lock = self.mutable(self.path / ".module-runner.lock").open("a+b")
        if self.lock.seek(0, os.SEEK_END) == 0:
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


def copy_tree(fixture, name):
    source = (SOURCE / name).resolve(strict=True)
    records = []
    for path in sorted(source.rglob("*")):
        if not path.is_file():
            continue
        if not path.resolve().is_relative_to(source):
            raise ValueError(f"Source tree contains an escaping link: {path}")
        relative = path.relative_to(source)
        if name == "kubejs" and (path.name.startswith("zzz_") or "checkpoint" in path.name
                                 or path.name.startswith("module_stability_") or "audit_" in path.name):
            continue
        target = fixture.path / name / relative
        records.append({"path": str(Path(name) / relative), "sha256": fixture.copy(path, target)})
    return records


def configure(fixture, world):
    if Path(world).name != world or world in (".", ".."):
        raise ValueError("World must be a single fixture-local directory name")
    properties = fixture.mutable(fixture.path / "server.properties")
    values = {"server-ip": "127.0.0.1", "server-port": str(PORT), "level-name": world,
              "online-mode": "false", "enforce-secure-profile": "false", "enable-query": "false",
              "query.port": str(PORT), "enable-rcon": "false", "enable-jmx-monitoring": "false",
              "view-distance": "2", "simulation-distance": "2"}
    lines, seen = [], set()
    for line in properties.read_text(encoding="utf-8").splitlines():
        key = line.partition("=")[0].strip()
        if key in values:
            line = key + "=" + values[key]
            seen.add(key)
        lines.append(line)
    lines.extend(key + "=" + value for key, value in values.items() if key not in seen)
    fixture.write(properties, "\n".join(lines) + "\n")


def prepare(fixture):
    owner_path = fixture.path / "module-fixture.json"
    if owner_path.exists() and fixture.read_json("module-fixture.json").get("phase") == "ready":
        fixture.copy(ROOT / "tools/functional_module_probe.js", fixture.path / PROBE_SCRIPT)
        return verify_layout(fixture)
    if "eula=true" not in (SOURCE / "eula.txt").read_text(encoding="utf-8").splitlines():
        raise ValueError("The approved source fixture's EULA has not already been accepted")
    free_port()
    owner = {"schema": 1, "kind": KIND, "source": str(SOURCE.resolve()), "phase": "preparing"}
    fixture.write_json(owner_path, owner)
    files = []
    for name in ("libraries", "config", "defaultconfigs", "kubejs"):
        files.extend(copy_tree(fixture, name))
    for name in ("eula.txt", "server.properties", "rhino.local.properties"):
        fixture.copy(SOURCE / name, fixture.path / name)
    for source in sorted((SOURCE / "mods").glob("*.jar")):
        info = jar_info(source)
        if source.name == "iv-runtime-fixture.jar" or set(info["ids"]).intersection({"gtl_enhancedcore", "enhancedcore_audit"}):
            continue
        fixture.install(source)
    dependencies = json.loads((ROOT / "gradle/local-dependencies.json").read_text(encoding="utf-8"))
    for names in dependencies.values():
        for name in names:
            source = ROOT / "libs" / name
            if jar_info(source)["ids"]:
                fixture.install(source)
    fixture.copy(ROOT / "tools/functional_module_probe.js", fixture.path / PROBE_SCRIPT)
    fixture.write(fixture.path / "module-stability.marker", KIND + "\n")
    configure(fixture, "functional-module-prepared")
    owner.update({"phase": "ready", "preparedAt": stamp(), "bind": "127.0.0.1", "port": PORT,
                  "serverStarted": False, "worldsCopied": False, "librariesAreIndependentCopies": True})
    fixture.write_json(fixture.path / "module-preparation.json", {"copiedFiles": files, "activeMods": fixture.inventory()})
    fixture.write_json(owner_path, owner)
    return verify_layout(fixture)


def verify_layout(fixture):
    owner = fixture.read_json("module-fixture.json")
    if owner.get("phase") != "ready":
        raise ValueError("Independent fixture preparation did not complete")
    if "eula=true" not in fixture.mutable(fixture.path / "eula.txt").read_text(encoding="utf-8").splitlines():
        raise ValueError("Accepted source EULA was not retained")
    settings = dict(line.split("=", 1) for line in fixture.mutable(fixture.path / "server.properties").read_text().splitlines()
                    if "=" in line and not line.lstrip().startswith("#"))
    if settings.get("server-ip") != "127.0.0.1" or settings.get("server-port") != str(PORT):
        raise ValueError("Only 127.0.0.1:25581 is allowed")
    if settings.get("enable-query") != "false" or settings.get("enable-rcon") != "false":
        raise ValueError("Query/RCON must be disabled")
    arguments = fixture.mutable(fixture.path / FORGE_ARGS).read_text(encoding="utf-8")
    if "--launchTarget forgeserver" not in arguments or "--fml.forgeVersion 47.4.16" not in arguments:
        raise ValueError("Expected the approved real Forge 47.4.16 server launcher")
    if "--gameDir" in arguments or "--world" in arguments or str(SOURCE) in arguments:
        raise ValueError("Forge arguments redirect the independent game/world directory")
    libraries = sorted(set(re.findall(r"libraries[/\\][^;\s]+\.jar", arguments)))
    for relative in libraries:
        library = fixture.mutable(fixture.path / relative)
        if not library.is_file():
            raise ValueError(f"Missing independent server library: {library}")
    for item in fixture.read_json("module-preparation.json")["copiedFiles"]:
        if Path(item["path"]).parts[0] == "libraries" and digest(fixture.mutable(fixture.path / item["path"])) != item["sha256"]:
            raise ValueError("Independent launcher libraries changed after preparation")
    if digest(fixture.mutable(fixture.path / PROBE_SCRIPT)) != digest(ROOT / "tools/functional_module_probe.js"):
        raise ValueError("The isolated probe script is stale")
    if fixture.mutable(fixture.path / "module-stability.marker").read_text().strip() != KIND:
        raise ValueError("Missing/mismatched isolated module marker")
    if any(path != fixture.path / PROBE_SCRIPT for path in (fixture.path / "kubejs/server_scripts").glob("zzz_*.js")):
        raise ValueError("An unrelated automated audit script is active in the independent fixture")
    ids = [mod_id for info in fixture.inventory() for mod_id in info["ids"]]
    if len(ids) != len(set(ids)):
        raise ValueError("Independent fixture contains duplicate mod IDs")
    free_port()
    return {"marker": "MODULE_STABILITY", "mode": "prepared_only", "fixture": str(fixture.path),
            "bind": "127.0.0.1", "port": PORT, "serverStarted": owner.get("serverStarted", False),
            "functionalExecuted": owner.get("functionalExecuted", False),
            "independentLibraries": len(libraries), "activeJars": len(fixture.inventory())}


def verify_artifacts(arguments):
    if not arguments.core or not arguments.helper:
        raise ValueError("Running/recovery requires explicit --core and --helper artifact paths")
    for name in ("core_sha256", "helper_sha256"):
        if not re.fullmatch(r"[0-9a-fA-F]{64}", getattr(arguments, name) or ""):
            raise ValueError(f"Running/recovery requires the main agent's exact --{name.replace('_', '-')} receipt")
    artifacts = {}
    for label, mod_id in (("core", "gtl_enhancedcore"), ("helper", "enhancedcore_audit")):
        path = getattr(arguments, label).resolve(strict=True)
        info = jar_info(path)
        if mod_id not in info["ids"] or info["sha256"] != getattr(arguments, label + "_sha256").lower():
            raise ValueError(f"Requested {label} mod ID or exact artifact SHA-256 does not match")
        artifacts[label] = {"path": str(path), **info}
    with zipfile.ZipFile(arguments.core) as archive:
        required = {"com/gtl/enhancedcore/common/config/OwnedConfigEntries.class",
                    "com/gtl/enhancedcore/common/config/InfinityCellReloadListener.class",
                    "com/gtl/enhancedcore/common/machine/hatch/CellSlotScan.class",
                    "com/gtl/enhancedcore/common/machine/hatch/MEDrivePartMachine.class"}
        if not required.issubset(archive.namelist()):
            raise ValueError("Core artifact omits one of the audited production classes")
        if any(name.startswith("com/gtl/enhancedcore/audit/") for name in archive.namelist()):
            raise ValueError("Formal core must not package the test-only runtime classes")
    with zipfile.ZipFile(arguments.helper) as archive:
        if "com/gtl/enhancedcore/audit/ModuleStabilityRuntimeChecks.class" not in archive.namelist():
            raise ValueError("Audit runtime artifact has not included this new test helper")
    return artifacts


def verify_config_restore(fixture, result, require_journal=False):
    touched = result.get("configRestore") != "NOT_TOUCHED"
    if not touched and not require_journal:
        return {"executed": False}
    journal = fixture.read_json(JOURNAL)
    if not journal.get("restored") or Path(journal["gameDir"]).resolve() != fixture.path:
        raise ValueError("Config restoration journal is incomplete or belongs to another instance")
    records = []
    root = fixture.mutable(fixture.path / "config")
    for path_key, bytes_key in (("recipePath", "recipeBytes"), ("eppPath", "eppBytes")):
        path = fixture.mutable(Path(journal[path_key]))
        if not path.is_relative_to(root):
            raise ValueError("Backup config path escaped the isolated config copies")
        expected = hashlib.sha256(base64.b64decode(journal[bytes_key], validate=True)).hexdigest()
        actual = digest(path)
        if actual != expected:
            raise ValueError(f"Config copy was not restored byte-for-byte: {path}")
        records.append({"path": str(path.relative_to(fixture.path)), "sha256": actual})
    return {"executed": touched, "restored": True, "files": records}


def boot(fixture, arguments, output, label, expected_status, artifacts):
    global active_process
    free_port()
    fixture.mutable(output).mkdir(parents=True, exist_ok=True)
    command = [arguments.java, "-Dfile.encoding=UTF-8", "-Dgtl.enhancedcore.skipHardwareReport=true",
               "-Dgtl.enhancedcore.moduleProbe=true", "-Dgtl.enhancedcore.moduleProbeStop=true",
               "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
               "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
               "-Xms1G", "-Xmx" + arguments.heap, "@" + str(FORGE_ARGS).replace("\\", "/"), "nogui"]
    if arguments.skip_materials:
        command.insert(1, "-Dgtl.enhancedcore.moduleProbeMaterials=false")
    environment = dict(os.environ)
    private_temp = fixture.mutable(fixture.path / "java-temp")
    private_temp.mkdir(exist_ok=True)
    environment.update(TEMP=str(private_temp), TMP=str(private_temp))
    process = subprocess.Popen(command, cwd=fixture.path, env=environment, stdin=subprocess.PIPE,
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                               encoding="utf-8", errors="replace", creationflags=WINDOWLESS)
    active_process = process
    owner = fixture.read_json("module-fixture.json")
    owner.update(serverStarted=True, lastBootPid=process.pid, lastBootLabel=label)
    fixture.write_json(fixture.path / "module-fixture.json", owner)
    lines = queue.Queue()

    def drain():
        for line in process.stdout:
            lines.put(line)

    reader = threading.Thread(target=drain, daemon=True)
    reader.start()
    started = time.monotonic()
    timed_out = False
    observed = []
    stop_requested = False
    log_path = fixture.mutable(output / (label + ".log"))
    print(json.dumps({"marker": "MODULE_STABILITY", "boot": label, "pid": process.pid,
                      "port": PORT, "log": str(log_path)}, ensure_ascii=False), flush=True)
    with log_path.open("w", encoding="utf-8", newline="\n") as log:
        while process.poll() is None or reader.is_alive() or not lines.empty():
            if time.monotonic() - started > arguments.timeout:
                timed_out = True
                break
            try:
                line = lines.get(timeout=0.25)
            except queue.Empty:
                continue
            log.write(line)
            log.flush()
            if MARKER in line:
                text = line.partition(MARKER)[2].strip()
                try:
                    message = json.loads(text)
                except json.JSONDecodeError:
                    continue
                observed.append(message)
                print(MARKER + json.dumps(message, ensure_ascii=False), flush=True)
                if message.get("terminal") and message.get("status", "").startswith("FAILED") and not stop_requested:
                    stop_requested = True
                    if process.poll() is None:
                        try:
                            process.stdin.write("stop\n")
                            process.stdin.flush()
                        except (BrokenPipeError, OSError):
                            pass
        if process.poll() is None:
            try:
                process.stdin.write("stop\n")
                process.stdin.flush()
            except (BrokenPipeError, OSError):
                pass
            try:
                process.wait(timeout=120)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=30)
        reader.join(timeout=10)
        while not lines.empty():
            log.write(lines.get_nowait())
    receipt = {"marker": "MODULE_STABILITY", "boot": label, "pid": process.pid,
               "elapsedSeconds": round(time.monotonic() - started, 3), "exitCode": process.returncode,
               "timedOut": timed_out, "log": str(log_path), "artifacts": artifacts, "observed": observed,
               "passed": False}
    try:
        result = fixture.read_json(RESULT)
        receipt["result"] = result
        if timed_out or process.returncode != 0:
            raise RuntimeError("Real Forge boot timed out or exited abnormally")
        terminals = [entry for entry in observed if entry.get("terminal")]
        if not terminals or terminals[-1].get("status") != expected_status or result.get("status") != expected_status:
            raise RuntimeError(f"Expected {expected_status}; observed terminal result differs")
        if not result.get("terminal") or result.get("assertions", 0) <= 0:
            raise RuntimeError("Missing positive executed assertion count")
        if not result.get("realForgeRuntime") or Path(result["gameDir"]).resolve() != fixture.path:
            raise RuntimeError("Result does not belong to this real isolated Forge instance")
        if expected_status != "RECOVERED_INTERRUPTED_RUN":
            if (expected_status == "COMPLETE") != result.get("passed", False):
                raise RuntimeError("Probe incorrectly marked the fresh/restart validation phase")
            restarting = expected_status == "COMPLETE"
            if bool(result.get("realRestart")) != restarting:
                raise RuntimeError("Probe reported the wrong fresh/real-restart phase")
            expected_restore = "NOT_TOUCHED" if restarting else "RESTORED"
            if not arguments.skip_materials and result.get("configRestore") != expected_restore:
                raise RuntimeError("Requested material reload checks reported the wrong restoration phase")
            required = {"all_630_slots_and_full_drive_no_extra_consumption",
                        "first_slot_extraction_refill_and_actual_network_cache_refresh",
                        "last_page_slot_629_extraction_and_refill",
                        "real_cell_payload_persistence_and_conservation_before_save"}
            if expected_status == "COMPLETE":
                required.add("real_jvm_restart_all_630_slot_nbt_donor_chest_payload_and_balance_conservation")
            if not arguments.skip_materials:
                required.update({"registered_material_loader_forge_config_watcher_listener_ownership_and_idempotence",
                                 "config_bytes_material_snapshot_and_live_extendedae_lists_restored"})
            if not all(result.get("coverage", {}).get(name) is True for name in required):
                raise RuntimeError("Real runtime coverage is incomplete")
        receipt["configRestore"] = verify_config_restore(fixture, result, require_journal=not arguments.skip_materials)
        for label_name, artifact in artifacts.items():
            if digest(fixture.mutable(fixture.path / "mods" / artifact["name"])) != artifact["sha256"]:
                raise RuntimeError(f"Installed {label_name} artifact changed during real runtime validation")
        receipt["passed"] = True
    except Exception as error:
        receipt["failure"] = str(error)
    fixture.write_json(output / (label + "-receipt.json"), receipt)
    owner["functionalExecuted"] = owner.get("functionalExecuted", False) or bool(receipt.get("result", {}).get("completed"))
    owner["lastBootExitCode"] = process.returncode
    fixture.write_json(fixture.path / "module-fixture.json", owner)
    if not receipt["passed"]:
        raise RuntimeError(f"MODULE_STABILITY {label} failed: {receipt.get('failure')}; receipt={output / (label + '-receipt.json')}")
    return receipt


def run(fixture, arguments, artifacts):
    verify_layout(fixture)
    fixture.install(Path(artifacts["core"]["path"]))
    fixture.install(Path(artifacts["helper"]["path"]))
    output = fixture.mutable(fixture.path / "runs" / stamp())
    output.mkdir(parents=True, exist_ok=True)
    if arguments.recover:
        if not (fixture.path / JOURNAL).exists() or fixture.read_json(JOURNAL).get("restored"):
            raise ValueError("There is no interrupted config journal requiring a real recovery boot")
        receipt = boot(fixture, arguments, output, "recovery", "RECOVERED_INTERRUPTED_RUN", artifacts)
        return {"marker": "MODULE_STABILITY", "mode": "recovery_only", "functionalPassed": False,
                "restored": True, "receipt": receipt, "output": str(output)}
    if (fixture.path / JOURNAL).exists() and not fixture.read_json(JOURNAL).get("restored"):
        raise ValueError("Interrupted config restoration exists; run --recover with the same artifacts before a new round")
    if arguments.restart_checkpoint:
        saved = fixture.read_json(CHECKPOINT)
        if saved.get("status") != "WAITING_REAL_RESTART" or Path(saved["gameDir"]).resolve() != fixture.path:
            raise ValueError("Checkpoint is not a pending real restart from this isolated instance")
        world = fixture.mutable(Path(saved["worldPath"]))
        if world.parent != fixture.path or not (world / "level.dat").is_file():
            raise ValueError("Checkpoint world is not an existing direct child of the isolated instance")
        configure(fixture, world.name)
        fixture.preserve(fixture.path / RESULT)
        fixture.preserve(fixture.path / NBT_MISMATCH)
        restarted = boot(fixture, arguments, output, "checkpoint-real-restart", "COMPLETE", artifacts)
        result = {"marker": "MODULE_STABILITY", "mode": "checkpoint_real_restart_only", "functionalPassed": False,
                  "checkpointPassed": True, "completedRounds": 0, "output": str(output), "restart": restarted}
        fixture.write_json(output / "summary.json", result)
        return result
    rounds = []
    for index in range(1, arguments.rounds + 1):
        for relative in (CHECKPOINT, RESULT, JOURNAL, NBT_MISMATCH):
            fixture.preserve(fixture.path / relative)
        world = "functional-module-" + stamp() + "-r" + str(index)
        configure(fixture, world)
        round_output = fixture.mutable(output / ("round-" + str(index)))
        fresh = boot(fixture, arguments, round_output, "fresh", "WAITING_REAL_RESTART", artifacts)
        saved = fixture.read_json(CHECKPOINT)
        if saved.get("status") != "WAITING_REAL_RESTART" or saved.get("sourceRemaining") != 6 or len(saved.get("slots", [])) != 630:
            raise RuntimeError("Fresh boot did not create a complete real-save checkpoint")
        restarted = boot(fixture, arguments, round_output, "real-restart", "COMPLETE", artifacts)
        if fresh["result"]["bootId"] == restarted["result"]["bootId"] or not restarted["result"].get("realRestart"):
            raise RuntimeError("Second boot was not a genuine separate JVM restart")
        if fresh["result"]["worldPath"] != restarted["result"]["worldPath"]:
            raise RuntimeError("Real restart did not reload the same saved world")
        rounds.append({"round": index, "world": world, "fresh": fresh, "restart": restarted,
                       "assertions": restarted["result"]["totalAssertions"]})
        fixture.write_json(output / "summary.json", {"marker": "MODULE_STABILITY", "passed": len(rounds) == arguments.rounds,
                           "completedRounds": len(rounds), "requestedRounds": arguments.rounds, "rounds": rounds})
    result = {"marker": "MODULE_STABILITY", "mode": "real_forge_runtime", "passed": True,
              "completedRounds": len(rounds), "assertions": sum(entry["assertions"] for entry in rounds),
              "materialsExecuted": not arguments.skip_materials, "output": str(output), "rounds": rounds}
    fixture.write_json(output / "summary.json", result)
    return result


def main():
    parser = argparse.ArgumentParser(description="Independent loopback-only ME drive/config Forge runtime validator")
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--prepare", action="store_true")
    mode.add_argument("--check", action="store_true")
    mode.add_argument("--run", action="store_true")
    mode.add_argument("--recover", action="store_true")
    mode.add_argument("--restart-checkpoint", action="store_true", help="Recheck a preserved pending real-save checkpoint; never counts as a complete functional round")
    parser.add_argument("--fixture", type=Path, default=DEFAULT_FIXTURE)
    parser.add_argument("--core", type=Path)
    parser.add_argument("--helper", type=Path)
    parser.add_argument("--core-sha256")
    parser.add_argument("--helper-sha256")
    parser.add_argument("--rounds", type=int, choices=range(1, 9), default=2)
    parser.add_argument("--timeout", type=int, default=1200)
    parser.add_argument("--heap", default="4G")
    parser.add_argument("--java", default=shutil.which("java") or "java")
    parser.add_argument("--skip-materials", action="store_true", help="Explicitly report material-reload coverage as skipped")
    arguments = parser.parse_args()
    if not re.fullmatch(r"[1-9][0-9]*[MG]", arguments.heap) or arguments.timeout < 60:
        parser.error("Use a positive M/G heap and a timeout of at least 60 seconds")
    artifacts = verify_artifacts(arguments) if arguments.run or arguments.recover or arguments.restart_checkpoint else None
    with Fixture(arguments.fixture) as fixture:
        try:
            result = prepare(fixture) if arguments.prepare else verify_layout(fixture) if arguments.check else run(fixture, arguments, artifacts)
            print(json.dumps(result, ensure_ascii=False, indent=2), flush=True)
        finally:
            if active_process is not None and active_process.poll() is None:
                try:
                    active_process.stdin.write("stop\n")
                    active_process.stdin.flush()
                except (BrokenPipeError, OSError):
                    pass
                try:
                    active_process.wait(timeout=120)
                except subprocess.TimeoutExpired:
                    active_process.kill()
                    active_process.wait(timeout=30)


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(json.dumps({"marker": "MODULE_STABILITY", "passed": False, "failure": str(error)}, ensure_ascii=False), flush=True)
        raise SystemExit(1)
