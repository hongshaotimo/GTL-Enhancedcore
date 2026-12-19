"""Controlled client runs in new isolated directories; never writes to the player instance."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import time
import nbtlib
import yaml
from audit_hardware_agent import arguments as hardware_arguments

ROOT = Path(__file__).resolve().parents[1]
SOURCE = Path(r"C:\Minecraft\.minecraft\versions\GregTech Leisure-Enhanced")
MINECRAFT = SOURCE.parents[1]
AUDIT = ROOT / "_audit" / "chunk-performance"
JAVA = Path(r"C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin\java.exe")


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


def prepare_template():
    template = AUDIT / "template"
    if (template / "ready.json").exists():
        return template
    if template.exists():
        raise RuntimeError("Incomplete template exists; inspect before reusing")
    template.mkdir(parents=True)
    for name in ("config", "defaultconfigs", "mods", "kubejs", "ldlib", "packmenu", "patchouli_books", "resourcepacks"):
        if (SOURCE / name).exists():
            # WorldEdit schematics are authoring artifacts, not automatic runtime resources.
            def ignore(path, names):
                return ["schematics"] if Path(path).name == "worldedit" and "schematics" in names else []
            shutil.copytree(SOURCE / name, template / name, ignore=ignore)
    shutil.copy2(SOURCE / "options.txt", template / "options.txt")
    shutil.copy2(SOURCE / "saves" / "新的世界" / "level.dat", template / "level.dat")
    shutil.copytree(SOURCE / "GregTech Leisure-Enhanced-natives", template / "natives")
    inventory = {str(p.relative_to(template)): hashlib.sha256(p.read_bytes()).hexdigest()
                 for p in template.rglob("*") if p.is_file()}
    (template / "ready.json").write_text(json.dumps(inventory, indent=2), encoding="utf-8")
    return template


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--name", required=True)
    parser.add_argument("--jar", required=True)
    parser.add_argument("--audit-jar", default="build/libs/GTL-Enhancedcore-2.8.4-audit-runtime.jar")
    parser.add_argument("--threads", type=int, default=16)
    parser.add_argument("--steps", type=int, default=64)
    parser.add_argument("--ore-cache", type=int)
    parser.add_argument("--heap", default="15360m")
    parser.add_argument("--timeout", type=int, default=600)
    parser.add_argument("--world-copy", type=Path)
    parser.add_argument("--property", action="append", default=[])
    parser.add_argument("--no-jfr", action="store_true")
    args = parser.parse_args()
    if not args.name.replace("-", "").replace("_", "").isalnum():
        raise ValueError("Use an alphanumeric run name")
    template = prepare_template()
    target = AUDIT / args.name
    if target.exists():
        raise RuntimeError("Run directory exists; use a new name to preserve evidence")
    target.mkdir()
    for name in ("config", "defaultconfigs", "mods", "kubejs", "ldlib", "packmenu", "patchouli_books"):
        if (template / name).exists():
            shutil.copytree(template / name, target / name)
    # Immutable resource packs are linked to the test template, never the player instance.
    if (template / "resourcepacks").exists():
        shutil.copytree(template / "resourcepacks", target / "resourcepacks", copy_function=os.link)
    for jar in (target / "mods").glob("GTL-Enhancedcore-*.jar"):
        old = target / "original-jars"
        old.mkdir(exist_ok=True)
        jar.rename(old / jar.name)
    shutil.copy2(ROOT / args.jar, target / "mods" / Path(args.jar).name)
    shutil.copy2(ROOT / args.audit_jar, target / "mods" / "enhancedcore-audit-runtime.jar")
    options = dict(line.split(":", 1) for line in (template / "options.txt").read_text(encoding="utf-8").splitlines() if ":" in line)
    options.update(pauseOnLostFocus="false", fullscreen="false", guiScale="3")
    (target / "options.txt").write_text("\n".join(f"{k}:{v}" for k, v in options.items()) + "\n", encoding="utf-8")
    embed = target / "config" / "embeddium-options.json"
    config = json.loads(embed.read_text(encoding="utf-8"))
    config["performance"]["chunk_builder_threads"] = args.threads
    embed.write_text(json.dumps(config, indent=2), encoding="utf-8")
    if args.ore_cache is not None:
        gt_config = target / "config" / "gtceu.yaml"
        settings = yaml.safe_load(gt_config.read_text(encoding="utf-8"))
        settings["worldgen"]["oreVeins"]["oreGenerationChunkCacheSize"] = args.ore_cache
        gt_config.write_text(yaml.safe_dump(settings, allow_unicode=True, sort_keys=False), encoding="utf-8")
    world = target / "saves" / "chunk-benchmark"
    if args.world_copy:
        shutil.copytree(args.world_copy, world)
    else:
        world.mkdir(parents=True)
        data = nbtlib.load(template / "level.dat")
        level = data["Data"]
        level["LevelName"] = nbtlib.String("Chunk benchmark")
        level["WorldGenSettings"]["seed"] = nbtlib.Long(29092026)
        gen = level["WorldGenSettings"]["dimensions"]["minecraft:overworld"]["generator"]
        gen["settings"]["structure_overrides"] = nbtlib.List[nbtlib.String]([])
        level.pop("Player", None)
        level["SpawnX"] = nbtlib.Int(0)
        level["SpawnY"] = nbtlib.Int(-60)
        level["SpawnZ"] = nbtlib.Int(0)
        data.save(world / "level.dat")
    (target / "chunk-benchmark.marker").write_text("isolated\n", encoding="ascii")
    version = json.loads((SOURCE / "GregTech Leisure-Enhanced.json").read_text(encoding="utf-8"))
    libraries = MINECRAFT / "libraries"
    cp = [str(libraries / lib["downloads"]["artifact"]["path"]) for lib in version["libraries"]
          if lib.get("downloads", {}).get("artifact") and allowed(lib.get("rules"))]
    cp.append(str(SOURCE / "GregTech Leisure-Enhanced.jar"))
    substitutions = {
        "auth_player_name": "ChunkAudit", "version_name": "GregTech Leisure-Enhanced",
        "game_directory": str(target), "assets_root": str(MINECRAFT / "assets"),
        "assets_index_name": version["assetIndex"]["id"], "auth_uuid": "765938f9fcb13bc5b9a0c4b481511111",
        "auth_access_token": "0", "clientid": "", "auth_xuid": "", "user_type": "legacy",
        "version_type": "release", "natives_directory": str(template / "natives"),
        "launcher_name": "isolated-chunk-benchmark", "launcher_version": "1",
        "classpath": os.pathsep.join(cp), "library_directory": str(libraries), "classpath_separator": os.pathsep,
    }
    def expand(value):
        for key, replacement in substitutions.items():
            value = value.replace("${" + key + "}", replacement)
        assert "${" not in value, value
        return value
    def arguments(items):
        result = []
        for item in items:
            if isinstance(item, str):
                result.append(expand(item))
            elif allowed(item.get("rules")):
                result.extend(expand(v) for v in (item["value"] if isinstance(item["value"], list) else [item["value"]]))
        return result
    command = [*hardware_arguments(ROOT), "-Xmx" + args.heap, "-XX:+UseG1GC",
               "-XX:+UnlockExperimentalVMOptions", "-XX:G1NewSizePercent=20", "-XX:G1ReservePercent=20",
               "-XX:G1HeapRegionSize=32M", "-XX:MaxGCPauseMillis=50", "-XX:+PerfDisableSharedMem",
               "-XX:MinHeapFreeRatio=25", "-XX:MaxHeapFreeRatio=40", "-XX:-OmitStackTraceInFastThrow",
               "-Dfile.encoding=UTF-8", "-Dgtl.enhancedcore.chunkBenchmark=true",
               "-Dgtl.enhancedcore.skipHardwareReport=true", "-Dgtl.enhancedcore.chunkSteps=" + str(args.steps),
               "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9", "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9"]
    if not args.no_jfr:
        command.append("-XX:StartFlightRecording=filename=chunk-profile.jfr,settings=profile,maxsize=192m,dumponexit=true")
    command.extend("-D" + prop for prop in args.property)
    command.extend(arguments(version["arguments"]["jvm"]))
    command.append(version["mainClass"])
    command.extend(arguments(version["arguments"]["game"]))
    command.extend(["--width", "1280", "--height", "800"])
    argfile = target / "launch.args"
    argfile.write_text("\n".join('"' + arg.replace("\\", "/").replace('"', '\\"') + '"' for arg in command), encoding="utf-8")
    started = time.monotonic()
    with (target / "process.log").open("w", encoding="utf-8") as log:
        process = subprocess.Popen([str(JAVA), "@" + str(argfile)], cwd=target, stdout=log, stderr=subprocess.STDOUT,
                                   env=dict(os.environ, TEMP=r"C:\Windows\Temp", TMP=r"C:\Windows\Temp"),
                                   creationflags=subprocess.CREATE_NO_WINDOW)
        print(f"RUN {args.name} pid={process.pid} directory={target}", flush=True)
        try:
            code = process.wait(timeout=args.timeout)
        except subprocess.TimeoutExpired:
            process.terminate()
            process.wait(timeout=30)
            code = -1
    text = (target / "process.log").read_text(encoding="utf-8", errors="replace")
    success = code == 0 and "[CHUNK_BENCH] COMPLETE" in text and (target / "chunk-results.json").exists()
    receipt = {"run": args.name, "exit": code, "complete": success, "wallSeconds": time.monotonic() - started,
               "threads": args.threads, "jfr": not args.no_jfr, "jar": args.jar,
               "oreCache": args.ore_cache,
               "properties": args.property,
               "jarSha256": hashlib.sha256((target / "mods" / Path(args.jar).name).read_bytes()).hexdigest(),
               "auditSha256": hashlib.sha256((target / "mods" / "enhancedcore-audit-runtime.jar").read_bytes()).hexdigest()}
    (target / "run.json").write_text(json.dumps(receipt, indent=2), encoding="utf-8")
    for line in text.splitlines():
        if any(marker in line for marker in ("[CHUNK_BENCH] END", "[CHUNK_BENCH] FAIL", "Game took", "Time from main menu")):
            print(line)
    print(json.dumps(receipt), flush=True)
    raise SystemExit(0 if success else 1)


if __name__ == "__main__":
    main()
