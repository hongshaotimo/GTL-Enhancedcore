"""Run the isolated, previously prepared Forge fixture. Never writes into the player's instance."""
from pathlib import Path
import os
import queue
import shutil
import subprocess
import threading
import time
import sys
import argparse
import json
import hashlib
sys.stdout.reconfigure(encoding="utf-8", errors="replace")

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--fixture", default="_probe/iv-runtime-20260918", help="Prepared isolated Forge directory inside the workspace")
parser.add_argument("--fresh", action="store_true", help="Create another isolated test world, preserving the previous one")
parser.add_argument("--script", default="iv_runtime_tests.js", help="Workspace tools/ fixture script")
parser.add_argument("--prefix", default="IV_RUNTIME", help="Completion/failure log marker")
parser.add_argument("--audit-helper", action="store_true", help="Install the separate test-only Java helper")
parser.add_argument("--checkpoint", action="append", default=[], help="Additional fixture checkpoint to archive for a fresh world")
parser.add_argument("--heap", default="4G", help="Maximum isolated server heap")
parser.add_argument("--hold-for-pattern-client", action="store_true", help="After pattern checks, keep this disposable server alive for a loopback GUI audit")
args = parser.parse_args()
fixture = (root / args.fixture).resolve()
if not fixture.is_relative_to(root.resolve()) or fixture == root.resolve():
    raise ValueError("Fixture must be an isolated directory inside the workspace")
if not (fixture / "server.properties").is_file() or not (fixture / "mods").is_dir():
    raise ValueError("Fixture must already contain the prepared server metadata and mods")
marker = "[" + args.prefix + "]"
dependencies = json.loads((root / 'gradle/local-dependencies.json').read_text(encoding='utf-8'))
for name in dependencies['implementation']:
    if not name.startswith(('gtlcore-', 'gtladditions-')):
        continue
    prefix = name.split('-', 1)[0] + '-'
    for old in (fixture / 'mods').glob(prefix + '*.jar'):
        if old.name != name:
            backup = fixture / 'dependency-backups' / time.strftime('%Y%m%d-%H%M%S')
            backup.mkdir(parents=True, exist_ok=True)
            shutil.move(str(old), str(backup / old.name))
    shutil.copy2(root / 'libs' / name, fixture / 'mods' / name)
    print('Fixture dependency:', name, hashlib.sha256((root / 'libs' / name).read_bytes()).hexdigest(), flush=True)
if args.fresh:
    stamp = time.strftime("%Y%m%d-%H%M%S")
    properties = fixture / "server.properties"
    properties.write_text("\n".join("level-name=iv-verification-" + stamp if line.startswith("level-name=") else line
                                     for line in properties.read_text().splitlines()) + "\n")
    for expected_name in ("iv_expected.json", "iv_shared_checkpoint.json", "enhanced_audit_checkpoint.json", *args.checkpoint):
        if Path(expected_name).name != expected_name:
            raise ValueError("Checkpoint must be a filename")
        expected = fixture / "kubejs" / expected_name
        if expected.exists():
            expected.rename(expected.with_name(expected.stem + "-" + stamp + expected.suffix))
if (fixture / "iv-runtime.log").exists():
    shutil.copy2(fixture / "iv-runtime.log", fixture / ("iv-runtime-" + time.strftime("%Y%m%d-%H%M%S") + ".log"))
shutil.copy2(root / "tools" / args.script, fixture / "kubejs/server_scripts/zzz_iv_verification.js")
version = next(line.split("=", 1)[1] for line in (root / "gradle.properties").read_text().splitlines() if line.startswith("modVersion="))
for old in (fixture / "mods").glob("GTL-Enhancedcore-*.jar"):
    old.unlink()  # Fixture only, never the installed game directory.
shutil.copy2(root / f"build/libs/GTL-Enhancedcore-{version}.jar", fixture / f"mods/GTL-Enhancedcore-{version}.jar")
print("Fixture core:", version, hashlib.sha256((fixture / f"mods/GTL-Enhancedcore-{version}.jar").read_bytes()).hexdigest(), flush=True)
helper = fixture / "mods/enhancedcore-audit-runtime.jar"
if args.audit_helper:
    shutil.copy2(root / f"build/libs/GTL-Enhancedcore-{version}-audit-runtime.jar", helper)
    print("Fixture audit helper:", hashlib.sha256(helper.read_bytes()).hexdigest(), flush=True)
    shutil.copy2(root / "src/main/resources/data/gtl_enhancedcore/structures/gtl/manifest.json",
                 fixture / "kubejs/enhanced_megastructure_manifest.json")
command = ["java", "-Dfile.encoding=UTF-8", "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
           "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9", "-Xms1G", "-Xmx" + args.heap,
           "@libraries/net/minecraftforge/forge/1.20.1-47.4.16/win_args.txt", "nogui"]
process = subprocess.Popen(command, cwd=fixture, env=dict(os.environ, TEMP=r"C:\Windows\Temp", TMP=r"C:\Windows\Temp"),
                           stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                           text=True, encoding="utf-8", errors="replace")
lines = queue.Queue()
def drain():
    for line in process.stdout:
        lines.put(line)
    lines.put(None)
threading.Thread(target=drain, daemon=True).start()
started = time.monotonic()
success = False
fatal_failure = False
stopping = False
client_process = None
client_log = None
client_result = None
with (fixture / "iv-runtime.log").open("w", encoding="utf-8") as log:
    while True:
        if client_process is not None and client_process.poll() is not None and not stopping:
            client_result = client_process.returncode
            print("Pattern client result:", client_result, flush=True)
            process.stdin.write("stop\n"); process.stdin.flush(); stopping = True
        try:
            line = lines.get(timeout=1)
        except queue.Empty:
            if time.monotonic() - started > 600:
                process.terminate()
                print("IV fixture timed out", flush=True)
                break
            continue
        if line is None:
            break
        log.write(line)
        log.flush()
        script_error = "ERROR" in line and "[KubeJS Server/]" in line and (
            "zzz_iv_verification.js#" in line or "Error in 'ServerEvents." in line)
        runtime_fatal = any(message in line for message in ("Exception in server tick loop", "Encountered an unexpected exception",
                              "Exception stopping the server", "Failed to start the minecraft server"))
        if script_error or runtime_fatal or marker + " FAIL" in line or "Mixin apply failed gtl_enhancedcore" in line:
            fatal_failure = True
        if marker in line or script_error or "Mixin apply" in line or "Failed to start" in line or "Exception" in line and "ERROR" in line:
            print(line.rstrip(), flush=True)
        if marker + " COMPLETE" in line:
            success = True
            if args.hold_for_pattern_client and client_process is None:
                port = next(line.split("=", 1)[1].strip() for line in (fixture / "server.properties").read_text().splitlines() if line.startswith("server-port="))
                client_log = (fixture / ("pattern-client-" + time.strftime("%Y%m%d-%H%M%S") + ".log")).open("w", encoding="utf-8")
                client_process = subprocess.Popen([sys.executable, str(root / "tools/audit_preview_client.py"), "--pattern-generator", "--pattern-server", "127.0.0.1:" + port, "--heap", "8G", "--timeout", "360"], cwd=root, stdout=client_log, stderr=subprocess.STDOUT)
                print("Pattern client launched against the disposable server", flush=True)
        if (fatal_failure or success and not args.hold_for_pattern_client) and not stopping:
            process.stdin.write("stop\n")
            process.stdin.flush()
            stopping = True
    try:
        process.wait(timeout=20)
    except subprocess.TimeoutExpired:
        process.kill()
        process.wait()
print("IV runtime result:", process.returncode, "complete:", success, "fatal:", fatal_failure, flush=True)
if client_process is not None and client_process.poll() is None:
    client_process.terminate(); client_process.wait(timeout=20)
if client_log is not None: client_log.close()
if args.audit_helper:
    helper.replace(fixture / "enhancedcore-audit-runtime.jar.disabled")
raise SystemExit(0 if success and not fatal_failure and process.returncode == 0 and (not args.hold_for_pattern_client or client_result == 0) else 1)
