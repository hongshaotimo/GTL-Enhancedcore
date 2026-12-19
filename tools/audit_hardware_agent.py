"""Build an isolated process agent for bounded hardware reporting on the audit workstation."""
from pathlib import Path
import subprocess

def arguments(root):
    java = Path(r"C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin")
    source = root / "tools/fixtures/audit/AuditHardwareTimeoutAgent.java"
    target = root / "_audit/hardware-timeout"
    target.mkdir(parents=True, exist_ok=True)
    jar = target / "hardware-timeout-agent.jar"
    export = "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED"
    if not jar.exists() or jar.stat().st_mtime < source.stat().st_mtime:
        subprocess.run([str(java / "javac.exe"), "--add-exports", export, "-d", str(target), str(source)], check=True)
        subprocess.run([str(java / "jar.exe"), "--create", "--file", str(jar),
                        "--manifest", str(root / "tools/fixtures/audit/hardware-agent.mf"),
                        "-C", str(target), "AuditHardwareTimeoutAgent.class",
                        "-C", str(target), "AuditHardwareTimeoutAgent$1.class",
                        "-C", str(target), "AuditHardwareTimeoutAgent$1$1.class",
                        "-C", str(target), "AuditHardwareTimeoutAgent$1$1$1.class"], check=True)
    return ["--add-exports=" + export, "-javaagent:" + str(jar)]
