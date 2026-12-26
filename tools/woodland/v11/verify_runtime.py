"""Run the real Java terrain sampler and optional save-codec tests offline.

Use Python 3.12, JDK 21 and a populated Gradle module cache. From the repository root:
    python tools/woodland/v11/verify_runtime.py --jdk <jdk-home> --persistence
No client, game instance, network request or persistent world is needed.
"""
import argparse
import json
import os
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
SOURCES = ('src/main/java', 'src/test/java')
RESOURCES = ('src/main/resources', 'src/test/resources')
GSON = ('com.google.code.gson', 'gson', '2.10.1')
CODEC = [
    ('com.mojang', 'datafixerupper', '6.0.8'),
    ('com.google.guava', 'guava', '31.1-jre'),
    ('it.unimi.dsi', 'fastutil', '8.5.9'),
    ('org.slf4j', 'slf4j-api', '2.0.1'),
    ('org.apache.commons', 'commons-lang3', '3.12.0'),
]


def cached_jar(root, group, module, version):
    path = root / 'caches/modules-2/files-2.1' / group / module / version
    jars = list(path.glob(f'*/{module}-{version}.jar'))
    if len(jars) != 1:
        raise SystemExit(f'Expected one cached {module}-{version}.jar under {path}, found {len(jars)}')
    return str(jars[0])


def main():
    registry = ROOT / RESOURCES[0] / 'data/gtl_enhancedcore/worldgen/campus_presets.json'
    identifier = next(p['id'] for p in json.loads(registry.read_bytes())['presets']
                      if p['engine'] == 'woodland_sites')
    label = identifier.removeprefix('natural_').replace('_', '-')
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jdk', type=Path, default=os.environ.get('JAVA_HOME'), help='JDK 21 home (default JAVA_HOME or PATH)')
    parser.add_argument('--gradle-home', type=Path, default=os.environ.get('GRADLE_USER_HOME', Path.home()/'.gradle'))
    parser.add_argument('--persistence', action='store_true', help='Also check DataFixerUpper serialization and owner ZIP isolation')
    parser.add_argument('--output', type=Path, default=ROOT/'build/reports'/label)
    args = parser.parse_args()
    out = args.output.resolve()
    out.mkdir(parents=True, exist_ok=True)
    dependencies = [GSON] + (CODEC if args.persistence else [])
    jars = [cached_jar(args.gradle_home.resolve(), *coordinate) for coordinate in dependencies]
    tests = ['WoodlandAlignmentRegression']
    if args.persistence:
        tests.append('FileCampusPresetPersistenceRegression')

    def jdk(tool):
        return str(args.jdk.resolve()/'bin'/tool) if args.jdk else tool

    # Never pick up a class from another run or the user's local mod build.
    with tempfile.TemporaryDirectory(dir=out, prefix='java-') as temp:
        sources = ['src/test/java/com/gtl/enhancedcore/' + test + '.java' for test in tests]
        subprocess.run([jdk('javac'), '--release', '21', '-encoding', 'UTF-8', '-proc:none',
                        '-cp', os.pathsep.join(jars), '-sourcepath', os.pathsep.join(SOURCES),
                        '-d', temp, *sources], cwd=ROOT, check=True)
        cp = os.pathsep.join([temp, *RESOURCES, *jars])
        for test in tests:
            subprocess.run([jdk('java'), '-Xmx2g', '-Djava.awt.headless=true', '-Djava.io.tmpdir=' + temp,
                            '-cp', cp, 'com.gtl.enhancedcore.' + test, str(out / (label + '.json'))],
                           cwd=ROOT, check=True)


if __name__ == '__main__':
    main()
