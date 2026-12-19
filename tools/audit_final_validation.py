"""Run gameplay, structure and integration suites on one immutable release artifact."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import time

root = Path(__file__).resolve().parents[1]
fixture = root / "_audit/runtime-20260925"
version = next(line.split("=", 1)[1] for line in (root / "gradle.properties").read_text().splitlines()
               if line.startswith("modVersion="))
artifact = root / f"build/libs/GTL-Enhancedcore-{version}.jar"
sha = hashlib.sha256(artifact.read_bytes()).hexdigest()
suites = [
    ("data-causality-fresh", ["--script", "audit_data_causality.js", "--prefix", "DATA_CAUSALITY",
                              "--checkpoint", "data_causality_checkpoint.json", "--fresh", "--audit-helper"]),
    ("data-causality-restart", ["--script", "audit_data_causality.js", "--prefix", "DATA_CAUSALITY",
                                "--checkpoint", "data_causality_checkpoint.json", "--audit-helper"]),
    ("maintenance-fresh", ["--script", "maintenance_upgrade_runtime.js", "--prefix", "MAINTENANCE_UPGRADE",
                           "--checkpoint", "maintenance_checkpoint.json", "--fresh", "--audit-helper", "--timeout", "1800"]),
    ("maintenance-restart", ["--script", "maintenance_upgrade_runtime.js", "--prefix", "MAINTENANCE_UPGRADE",
                             "--checkpoint", "maintenance_checkpoint.json", "--audit-helper", "--timeout", "1800"]),
    ("native-iv", ["--script", "iv_native_regression.js", "--prefix", "NATIVE_IV",
                   "--checkpoint", "native_iv_regression.json", "--fresh", "--audit-helper"]),
    ("plus-fresh", ["--fresh"]),
    ("plus-restart", []),
    ("iv-fresh", ["--script", "iv_runtime_tests.js", "--prefix", "IV_RUNTIME",
                  "--checkpoint", "iv_expected.json", "--fresh"]),
    ("iv-restart", ["--script", "iv_runtime_tests.js", "--prefix", "IV_RUNTIME",
                    "--checkpoint", "iv_expected.json"]),
    ("integration", ["--script", "audit_integration_tests.js", "--prefix", "INTEGRATION_AUDIT",
                     "--checkpoint", "integration_audit.json", "--fresh", "--audit-helper"]),
    ("structures", ["--script", "audit_structure_tests.js", "--prefix", "STRUCTURE_AUDIT",
                    "--checkpoint", "structures_audit.json", "--fresh", "--audit-helper"]),
    ("structure-upgrades", ["--script", "audit_structure_upgrades.js", "--prefix", "STRUCTURE_UPGRADE",
                           "--checkpoint", "structure_upgrades.json", "--fresh", "--audit-helper", "--timeout", "1800"]),
    ("claims", ["--script", "audit_claim_tests.js", "--prefix", "CLAIM_AUDIT",
                "--checkpoint", "claim_audit.json", "--fresh", "--audit-helper"]),
    ("lamps", ["--script", "audit_lamp_tests.js", "--prefix", "LAMP_AUDIT",
               "--checkpoint", "lamp_audit.json", "--fresh", "--audit-helper"]),
    ("giants-fresh", ["--script", "giant_recipe_runtime_tests.js", "--prefix", "GIANT_RECIPE",
                      "--checkpoint", "giant_recipe_checkpoint.json", "--fresh", "--audit-helper"]),
    ("giants-restart", ["--script", "giant_recipe_runtime_tests.js", "--prefix", "GIANT_RECIPE",
                        "--checkpoint", "giant_recipe_checkpoint.json", "--audit-helper"]),
]
parser = argparse.ArgumentParser()
parser.add_argument("--suites", nargs="+", choices=[name for name, _ in suites],
                    help="Run only the selected suites, in the specified order")
args = parser.parse_args()
if args.suites:
    suites = [(name, dict(suites)[name]) for name in args.suites]
report = {"artifact": str(artifact), "sha256": sha, "tests": []}
path = root / "_audit" / ("final-validation-" + time.strftime("%Y%m%d-%H%M%S") + ".json")
for name, arguments in suites:
    assert hashlib.sha256(artifact.read_bytes()).hexdigest() == sha, "Artifact changed during validation"
    before = set(fixture.glob("audit-*.log"))
    print("FINAL_VALIDATION " + name, flush=True)
    result = subprocess.run([sys.executable, str(root / "tools/audit_runtime_validation.py"), *arguments], cwd=root)
    logs = sorted(set(fixture.glob("audit-*.log")) - before)
    report["tests"].append({"suite": name, "passed": result.returncode == 0,
                            "logs": [str(log.relative_to(root)) for log in logs]})
    path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if result.returncode:
        raise SystemExit(result.returncode)
assert hashlib.sha256(artifact.read_bytes()).hexdigest() == sha
print("FINAL_VALIDATION COMPLETE " + str(path), flush=True)
