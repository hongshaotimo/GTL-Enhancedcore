"""Run the isolated audit fixture; never edits the installed client or a player world."""
import argparse
import os
from pathlib import Path
import queue
import shutil
import subprocess
import sys
import threading
import time
from audit_hardware_agent import arguments as hardware_arguments

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--script", default="audit_runtime_tests.js")
parser.add_argument("--prefix", default="ENHANCED_AUDIT")
parser.add_argument("--checkpoint", default="enhanced_audit_checkpoint.json")
parser.add_argument("--audit-helper", action="store_true", help="Install the separate Java integration test helper")
parser.add_argument("--fresh", action="store_true", help="Use a new fixture world, preserving the previous world and checkpoint")
parser.add_argument("--timeout", type=int, default=900, help="Maximum fixture runtime in seconds")
parser.add_argument("--preview-client", action="store_true", help="Launch and supervise the isolated preview client after READY")
parser.add_argument("--client-jar", help="Optional baseline JAR for preview comparison")
parser.add_argument("--client-heap", default="6G")
parser.add_argument("--server-jar", type=Path, help="Optional baseline JAR for isolated server comparison")
parser.add_argument("--stellar-client", action="store_true")
parser.add_argument("--lamp-client", action="store_true")
parser.add_argument("--fullscreen-client", action="store_true")
parser.add_argument("--fullscreen-machines", help="Override the isolated fullscreen audit machine list")
parser.add_argument("--full-native", action="store_true")
parser.add_argument("--heap", default="8G", help="Maximum heap for the isolated server")
args = parser.parse_args()
assert Path(args.checkpoint).name == args.checkpoint, "Checkpoint must be a filename"
marker = "[" + args.prefix + "]"
fixture = root / "_audit/runtime-20260925"
assert fixture.is_dir(), "Run prepare-audit-fixture.ps1 first"
assert "eula=true" in (fixture / "eula.txt").read_text()
if args.preview_client or args.stellar_client or args.lamp_client or args.fullscreen_client:
    properties = fixture / "server.properties"
    overrides = {"server-port": "25654", "view-distance": "12" if args.stellar_client else "4"}
    lines = properties.read_text().splitlines()
    properties.write_text("\n".join(key + "=" + overrides[key] if (key := line.partition("=")[0]) in overrides else line
                                   for line in lines) + "\n")
if args.fresh:
    stamp = time.strftime("%Y%m%d-%H%M%S")
    properties = fixture / "server.properties"
    properties.write_text("\n".join("level-name=audit-world-" + stamp if line.startswith("level-name=") else line
                                   for line in properties.read_text().splitlines()) + "\n")
    checkpoint = fixture / "kubejs" / args.checkpoint
    if checkpoint.exists():
        checkpoint.rename(checkpoint.with_name(checkpoint.stem + "-" + stamp + checkpoint.suffix))
version = next(line.split("=", 1)[1] for line in (root / "gradle.properties").read_text().splitlines() if line.startswith("modVersion="))
for previous in (fixture / "mods").glob("GTL-Enhancedcore-*.jar"):
    if previous.name != f"GTL-Enhancedcore-{version}.jar":
        archive = fixture / "previous-audit-jars"
        archive.mkdir(exist_ok=True)
        shutil.move(str(previous), str(archive / (time.strftime("%Y%m%d-%H%M%S-") + previous.name)))
shutil.copy2(args.server_jar or root / f"build/libs/GTL-Enhancedcore-{version}.jar",
             fixture / f"mods/GTL-Enhancedcore-{version}.jar")
helper = fixture / "mods/enhancedcore-audit-runtime.jar"
if args.audit_helper:
    shutil.copy2(root / f"build/libs/GTL-Enhancedcore-{version}-audit-runtime.jar", helper)
shutil.copy2(root / "tools" / args.script, fixture / "kubejs/server_scripts/zzz_enhanced_audit.js")
shutil.copy2(root / "src/main/resources/data/gtl_enhancedcore/structures/gtl/manifest.json",
             fixture / "kubejs/enhanced_megastructure_manifest.json")
java = r"C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin\java.exe"
command = [java, *hardware_arguments(root), "-Dfile.encoding=UTF-8", "-Dgtl.enhancedcore.skipHardwareReport=true", "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
           "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9", "-Xms1G", "-Xmx" + args.heap,
           "@libraries/net/minecraftforge/forge/1.20.1-47.4.16/win_args.txt", "nogui"]
if args.full_native:
    command.insert(1, "-Dgtl.enhancedcore.fullNative=true")
process = subprocess.Popen(command, cwd=fixture, env=dict(os.environ, TEMP=r"C:\Windows\Temp", TMP=r"C:\Windows\Temp"),
                           stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                           text=True, encoding="utf-8", errors="replace")
lines = queue.Queue()
def drain():
    for line in process.stdout:
        lines.put(line)
    lines.put(None)
threading.Thread(target=drain, daemon=True).start()
success = False
stopping = False
client = None
deadline = time.monotonic() + args.timeout
log_path = fixture / ("audit-" + time.strftime("%Y%m%d-%H%M%S") + ".log")
with log_path.open("w", encoding="utf-8") as log:
    while time.monotonic() < deadline:
        if client is not None and client.poll() is not None and not stopping:
            success = client.returncode == 0
            process.stdin.write("stop\n")
            process.stdin.flush()
            stopping = True
        try:
            line = lines.get(timeout=1)
        except queue.Empty:
            continue
        if line is None:
            break
        log.write(line)
        log.flush()
        if marker in line or "Mixin apply" in line or "Failed to" in line or " ERROR]" in line or "Done (" in line:
            print(line.rstrip(), flush=True)
        if marker + " COMPLETE" in line:
            success = True
        if (args.preview_client or args.stellar_client or args.lamp_client or args.fullscreen_client) and marker + " READY" in line and client is None:
            command = [sys.executable, str(root / "tools/audit_preview_client.py"), "--timeout", str(args.timeout - 120),
                       "--heap", args.client_heap]
            if args.client_jar:
                command += ["--jar", args.client_jar]
            if args.stellar_client:
                command += ["--stellar"]
            if args.lamp_client:
                command += ["--lamps"]
            if args.fullscreen_client:
                command += ["--fullscreen"]
            if args.fullscreen_machines:
                command += ["--fullscreen-machines", args.fullscreen_machines]
            client = subprocess.Popen(command, cwd=root)
        if (success or marker + " FAIL" in line or "Mixin apply failed" in line
                or "Error in 'ServerEvents.tick'" in line) and not stopping:
            process.stdin.write("stop\n")
            process.stdin.flush()
            stopping = True
    else:
        print("Fixture timeout", flush=True)
        process.terminate()
    try:
        process.wait(timeout=30)
    except subprocess.TimeoutExpired:
        process.kill()
        process.wait()
if client is not None and client.poll() is None:
    client.terminate()
    client.wait(timeout=30)
print(f"Runtime complete={success}, exit={process.returncode}, log={log_path}", flush=True)
if args.audit_helper:
    helper.replace(fixture / "enhancedcore-audit-runtime.jar.disabled")
raise SystemExit(0 if success and process.returncode == 0 else 1)
