"""Run repeatable charger visual/real frame cadence checks in a new isolated Forge client.

Consumes the prior proven launch template read-only, copying full mutable configurations and KJS.
Never opens a player save, changes a player instance, or stops another Java process.
Build auditRuntimeJar AND reobfAuditRuntimeJar successfully before invoking this launcher.
"""
import argparse
from contextlib import ExitStack
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
import zipfile

from memory_client import ROOT, DEFAULT_JAVA, compile_agent, mod_ids, read_lease, sha256

AUDIT = ROOT / "_audit/charger-vfx-redesign-20261017"
TEMPLATE = ROOT / "_audit/wireless-charger-client-20261017"


def slim_helper(source, destination, java, mode="benchmark"):
    """Only copy reobfuscated audit JAR bytes, never raw build/classes output."""
    prefix = "com/gtl/enhancedcore/audit/"
    class_name = "ChargerVfxLifecycleChecks" if mode == "lifecycle" else "ChargerVfxClientChecks"
    with zipfile.ZipFile(source) as src, zipfile.ZipFile(destination, "x", zipfile.ZIP_DEFLATED) as dst:
        selected = [name for name in src.namelist() if name == "META-INF/mods.toml"
                    or name == prefix + "AuditIntegrationChecks.class"
                    or re.fullmatch(prefix + class_name + r"(?:\$[^/]+)?\.class", name)]
        if prefix + class_name + ".class" not in selected:
            raise ValueError("Reobfuscated audit JAR lacks " + class_name)
        for name in selected:
            entry = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            entry.compress_type = zipfile.ZIP_DEFLATED
            dst.writestr(entry, src.read(name))
    result = subprocess.run([str(java.with_name("javap.exe")), "-c", "-p", "-classpath", str(destination),
                             "com.gtl.enhancedcore.audit." + class_name],
                            check=True, capture_output=True, text=True, encoding="utf-8")
    if "Minecraft.m_91087_" not in result.stdout or "Minecraft.getInstance" in result.stdout:
        raise ValueError("Helper was not reobfuscated; Minecraft.getInstance would fail at runtime")
    return selected


def prepare(args, target):
    if target.exists():
        raise ValueError("Use a fresh name; prior evidence is preserved: " + str(target))
    for required in ("launch.args", "config/gtlcore.yaml", "defaultconfigs", "kubejs/startup_scripts", "kubejs/server_scripts"):
        if not (args.template / required).exists():
            raise ValueError("Incomplete proven template: " + required)
    if not re.search(r"enableSkyBlokeMode:\s*true", (args.template / "config/gtlcore.yaml").read_text(encoding="utf-8")):
        raise ValueError("GTLCore skyblock registrations must remain enabled")
    target.mkdir(parents=True)
    copied = []
    # These are mutable runtime data; hardlinks are only used for immutable third-party JARs.
    for name in ("config", "defaultconfigs", "kubejs", "natives", "packmenu", "resourcepacks", "shaderpacks",
                 "patchouli_books", "quests_structures", "skyblockbuilder", "texturescaler", "ldlib"):
        source = args.template / name
        if source.is_dir():
            shutil.copytree(source, target / name)
            copied.append(name)
    for name in ("rhino.local.properties", "patchouli_data.json"):
        if (args.template / name).is_file():
            shutil.copy2(args.template / name, target / name)
    options = {"lang": "en_us", "onboardAccessibility": "false", "pauseOnLostFocus": "false",
               "fullscreen": "false", "maxFps": "260", "enableVsync": "false", "renderDistance": "6",
               "simulationDistance": "5", "resourcePacks": "[]", "fov": "0.0", "bobView": "false"}
    (target / "options.txt").write_text("".join(k + ":" + v + "\n" for k, v in options.items()), encoding="utf-8")
    (target / "charger-vfx-audit.marker").write_text("fresh isolated charger VFX audit\n", encoding="utf-8")
    mods = target / "mods"
    mods.mkdir()
    inputs = []
    for source in sorted((args.template / "mods").glob("*.jar")):
        ids = mod_ids(source)
        if ids & {"gtl_enhancedcore", "enhancedcore_audit"}:
            continue
        destination = mods / source.name
        os.link(source, destination)
        inputs.append({"source": str(source), "target": str(destination), "sha256": sha256(source), "hardlink": True})
    core = mods / args.core.name
    shutil.copy2(args.core, core)
    helper = mods / "enhancedcore-charger-audit.jar"
    classes = slim_helper(args.helper, helper, args.java, args.mode)
    agent = compile_agent(args.java, target)
    # Old proven Java argument file has one Java-quoted token per line; preserve all library/module arguments.
    original = str(args.template.resolve()).replace("\\", "/")
    tokens = [json.loads(line) for line in (args.template / "launch.args").read_text(encoding="utf-8").splitlines() if line.strip()]
    tokens = [token.replace(original, str(target).replace("\\", "/")) for token in tokens
              if not token.startswith(("-javaagent:", "--add-exports=java.base/jdk.internal.org.objectweb.asm=",
                                       "-Dgtl.enhancedcore.wirelessChargerClientAudit=", "-Dgtl.enhancedcore.memoryAudit=",
                                       "-Dgtl.enhancedcore.memoryAuditProductionTicks="))]
    tokens = agent + ["-Dgtl.enhancedcore.memoryAudit=true", "-Dgtl.enhancedcore.memoryAuditProductionTicks=true",
                      "-Dgtl.enhancedcore." + ("chargerVfxLifecycleAudit" if args.mode == "lifecycle" else "chargerVfxAudit") + "=true",
                      "-Dgtl.enhancedcore.chargerVfxDirectory=" + str(target),
                      "-Dgtl.enhancedcore.chargerVfxLabel=" + args.label] + tokens
    for key, value in (("--width", "1280"), ("--height", "800")):
        tokens[tokens.index(key) + 1] = value
    (target / "launch.args").write_text("\n".join('"' + token.replace("\\", "/").replace('"', '\\"') + '"' for token in tokens), encoding="utf-8")
    receipt = {"label": args.label, "mode": args.mode, "core": {"path": str(core), "sha256": sha256(core)},
               "helper": {"path": str(helper), "sha256": sha256(helper), "classes": classes},
               "template": str(args.template), "copiedDirectories": copied, "readInputLinks": inputs,
               "launchArgsSha256": sha256(target / "launch.args"), "options": options,
               "freshWorld": True, "sourceWorldRead": False, "sourceMutated": False,
               "productionTicks": True, "environmentAgent": "hidden GLFW/no focus + bounded WMI; no recipe tick changes"}
    (target / "inputs.json").write_text(json.dumps(receipt, indent=2), encoding="utf-8")
    return receipt


def run(args, target, receipt):
    if (target / "RUNNING.json").exists() or (target / "run.json").exists():
        raise ValueError("Run target already started; use a fresh name")
    for item in (receipt["core"], receipt["helper"]):
        if sha256(Path(item["path"])) != item["sha256"]:
            raise ValueError("Input JAR changed")
    if sha256(target / "launch.args") != receipt["launchArgsSha256"]:
        raise ValueError("Launch args changed")
    environment = dict(os.environ)
    for key in ("_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS"):
        environment.pop(key, None)
    temp = target / "temp"
    temp.mkdir(exist_ok=True)
    environment.update(TEMP=str(temp), TMP=str(temp))
    started = time.monotonic()
    with ExitStack() as leases, (target / "client.log").open("w", encoding="utf-8") as log:
        for item in receipt["readInputLinks"]:
            if sha256(Path(item["source"])) != item["sha256"]:
                raise ValueError("Third-party JAR changed: " + item["source"])
            leases.enter_context(read_lease(Path(item["source"])))
        process = subprocess.Popen([str(args.java), "@" + str(target / "launch.args")], cwd=target,
                                   stdout=log, stderr=subprocess.STDOUT, env=environment,
                                   creationflags=subprocess.CREATE_NO_WINDOW)
        (target / "RUNNING.json").write_text(json.dumps({"pid": process.pid, "target": str(target)}), encoding="utf-8")
        print(json.dumps({"stage": "RUNNING", "pid": process.pid, "target": str(target)}), flush=True)
        try:
            code = process.wait(timeout=args.timeout)
        except subprocess.TimeoutExpired:
            process.terminate()  # Only the PID created above, never another JVM.
            try:
                code = process.wait(timeout=30)
            except subprocess.TimeoutExpired:
                process.kill()
                code = process.wait(timeout=30)
    path = target / ("charger-vfx-lifecycle.json" if receipt.get("mode") == "lifecycle" else "charger-vfx-client.json")
    audit = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {}
    complete = code == 0 and audit.get("status") == "PASS"
    result = {"complete": complete, "exitCode": code, "wallSeconds": time.monotonic() - started,
              "coreSha256": receipt["core"]["sha256"], "helperSha256": receipt["helper"]["sha256"]}
    (target / "run.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
    (target / "RUNNING.json").rename(target / "FINISHED.json")
    print(json.dumps(result), flush=True)
    return 0 if complete else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--name", required=True)
    parser.add_argument("--label", required=True)
    parser.add_argument("--mode", choices=("benchmark", "lifecycle"), default="benchmark")
    parser.add_argument("--core", type=Path)
    parser.add_argument("--helper", type=Path)
    parser.add_argument("--java", type=Path, default=DEFAULT_JAVA)
    parser.add_argument("--template", type=Path, default=TEMPLATE)
    parser.add_argument("--timeout", type=int, default=900)
    parser.add_argument("--prepare-only", action="store_true")
    parser.add_argument("--run-prepared", action="store_true")
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9_-]+", args.name):
        parser.error("Use a simple fresh run name")
    target = (AUDIT / args.name).resolve()
    if not args.run_prepared and (not args.core or not args.helper):
        parser.error("--core and reobfuscated --helper are required")
    receipt = json.loads((target / "inputs.json").read_text(encoding="utf-8")) if args.run_prepared else prepare(args, target)
    print(json.dumps({"stage": "PREPARED", "target": str(target), "core": receipt["core"]}), flush=True)
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == "__main__":
    raise SystemExit(main())
