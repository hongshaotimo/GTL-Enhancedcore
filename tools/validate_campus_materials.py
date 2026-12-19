"""Validate every file-campus material in an independent Minecraft bootstrap JVM; no game or world."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_JAVA = Path('C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot/bin/java.exe')
HARNESS = r'''
import com.google.gson.GsonBuilder;
import com.gtl.enhancedcore.common.world.plot.CampusPresetRegistry;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class CampusMaterialValidation {
    /* PRODUCTION_RESOLVERS */
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var sceneResolver = CampusMaterialValidation.class.getDeclaredMethod("resolveSceneMaterial", String.class);
        var campusResolver = CampusMaterialValidation.class.getDeclaredMethod("resolveCampusMaterial", String.class);
        sceneResolver.setAccessible(true); campusResolver.setAccessible(true);
        var results = new ArrayList<Map<String, Object>>();
        int checked = 0, rejected = 0;
        for (var definition : CampusPresetRegistry.definitions()) {
            if (args.length > 1 && !definition.id().equals(args[1])) continue;
            var campus = FileCampus.of(definition.id());
            boolean scene = definition.engine().equals("file_scene");
            var resolver = scene ? sceneResolver : campusResolver;
            for (String material : new TreeSet<>(campus.materials())) {
                var row = new LinkedHashMap<String, Object>();
                row.put("preset", definition.id()); row.put("engine", definition.engine());
                row.put("material", material); row.put("productionResolver", resolver.getName());
                checked++;
                try {
                    BlockState state = (BlockState) resolver.invoke(null, material);
                    row.put("status", "PASS"); row.put("resolvedState", state.toString());
                    row.put("blockEntity", state.getBlock() instanceof EntityBlock);
                    row.put("fallingBlock", state.getBlock() instanceof FallingBlock);
                    row.put("randomlyTicking", state.isRandomlyTicking());
                    row.put("fluidEmpty", state.getFluidState().isEmpty());
                    row.put("availableProperties", state.getProperties().stream().map(p -> p.getName()).sorted().toList());
                } catch (InvocationTargetException wrapped) {
                    Throwable failure = wrapped.getCause();
                    row.put("status", "FAIL"); row.put("error", failure.toString());
                    var causes = new ArrayList<String>();
                    for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) causes.add(cause.toString());
                    row.put("causes", causes); rejected++;
                }
                results.add(row);
            }
        }
        if (checked == 0) throw new IllegalArgumentException("No matching preset materials");
        var report = new LinkedHashMap<String, Object>();
        report.put("status", rejected == 0 ? "PASS" : "FAIL");
        report.put("checked", checked); report.put("rejected", rejected);
        report.put("minecraftVersion", SharedConstants.getCurrentVersion().getName());
        report.put("registeredVanillaBlocks", BuiltInRegistries.BLOCK.size());
        report.put("worldOpened", false); report.put("clientStarted", false);
        report.put("boundary", "Independent JVM Minecraft Bootstrap and real local 1.20.1 block-state parser. Resolver methods are copied verbatim from production source into this isolated harness and source hashes are recorded. No production class initialization, Forge mod lifecycle, client, world, chunks or rendering.");
        report.put("materials", results);
        Files.writeString(Path.of(args[0]), new GsonBuilder().setPrettyPrinting().create().toJson(report));
        System.out.println("CAMPUS_MATERIALS checked=" + checked + " rejected=" + rejected);
        for (var row : results) if (row.get("status").equals("FAIL")) System.out.println(row);
        if (rejected != 0) System.exit(1);
    }
}
'''


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def extract_resolver(source, name):
    start = source.index('    private static BlockState ' + name + '(')
    opening = source.index('{', start)
    depth = 1
    end = opening + 1
    while depth:
        if source[end] == '{':
            depth += 1
        elif source[end] == '}':
            depth -= 1
        end += 1
    return source[start:end]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--output', type=Path, default=ROOT / '_audit/campus-materials-20261106')
    parser.add_argument('--preset', help='Diagnostic source-copy mode only: check one file preset')
    parser.add_argument('--dependency-log', type=Path, default=ROOT / 'build/reobfAuditRuntimeJar/log.txt')
    parser.add_argument('--compiled-main', '--classes', dest='classes', type=Path, default=ROOT / 'build/classes/java/main')
    parser.add_argument('--resources', type=Path, default=ROOT / 'src/main/resources')
    parser.add_argument('--diagnostic-source-copy', action='store_true',
                        help='Diagnostic fallback only: run verbatim extracted resolver bodies instead of the compiled production class')
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    dependencies = list(dict.fromkeys(line[5:].strip() for line in args.dependency_log.read_text(encoding='utf-8').splitlines()
                                     if line.startswith('lib: ')))
    if not dependencies or any(not Path(item).is_file() for item in dependencies):
        raise ValueError('A complete current local Forge dependency log is required')
    resolver_class = args.classes / 'com/gtl/enhancedcore/common/world/plot/PlotChunkGenerator.class'
    if not resolver_class.is_file():
        raise ValueError('Already compiled production classes are required; this validator never compiles production')
    production_source = ROOT / 'src/main/java/com/gtl/enhancedcore/common/world/plot/PlotChunkGenerator.java'
    production_text = production_source.read_text(encoding='utf-8')
    resolvers = '\n'.join(extract_resolver(production_text, name)
                          for name in ('resolveSceneMaterial', 'resolveCampusMaterial'))
    if args.diagnostic_source_copy:
        source = output / 'CampusMaterialValidation.java'
        source.write_text(HARNESS.replace('    /* PRODUCTION_RESOLVERS */', resolvers), encoding='utf-8')
        sources = [source]
        main_class = 'CampusMaterialValidation'
    else:
        if args.preset:
            parser.error('--preset requires --diagnostic-source-copy; production verification always checks every definition')
        source = ROOT / 'src/test/java/com/gtl/enhancedcore/CampusSceneMaterialRegistryRegression.java'
        sources = [source, source.with_name('WoodlandAlignmentRegression.java')]
        main_class = 'com.gtl.enhancedcore.CampusSceneMaterialRegistryRegression'
    classpath = ';'.join([str(args.classes.resolve()), str(args.resources.resolve()), *dependencies])
    compile_command = [str(args.java.with_name('javac.exe')), '-proc:none', '-encoding', 'UTF-8',
                       '-cp', classpath, '-d', str(output), *map(str, sources)]
    with (output / 'compile.log').open('w', encoding='utf-8') as log:
        subprocess.run(compile_command, cwd=output, stdout=log, stderr=subprocess.STDOUT, check=True)
    command = [str(args.java), '-Djava.awt.headless=true', '-cp', str(output) + ';' + classpath,
               main_class, str(output / 'materials.json')]
    if args.preset:
        command.append(args.preset)
    with (output / 'validation.log').open('w', encoding='utf-8') as log:
        result = subprocess.run(command, cwd=output, stdout=log, stderr=subprocess.STDOUT)
    print((output / 'validation.log').read_text(encoding='utf-8', errors='replace'))
    receipt = {'exitCode': result.returncode, 'productionResolverClass': str(resolver_class.resolve()),
               'productionResolverSha256': sha256(resolver_class), 'dependencyLogSha256': sha256(args.dependency_log),
               'productionSourceSha256': sha256(production_source),
               'extractedResolverSha256': hashlib.sha256(resolvers.encode('utf-8')).hexdigest(),
               'sourceResources': str(args.resources.resolve()), 'java': str(args.java),
               'mode': 'diagnostic-source-copy' if args.diagnostic_source_copy else 'compiled-production-resolver',
               'clientStarted': False, 'worldOpened': False}
    (output / 'run.json').write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return result.returncode


if __name__ == '__main__':
    raise SystemExit(main())
