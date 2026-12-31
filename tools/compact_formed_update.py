"""Apply the lossless material packer to additions in an already compacted cumulative JAR.

Point this at a local, unsigned candidate, never the active mods directory. The input and
intermediate files are preserved. The new file appears only after all checks have passed.
"""
from argparse import ArgumentParser
from copy import copy
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import hashlib
import re
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'src/pack'))
import compact_assets as pack
import material_runs


def check(condition, message):
    if not condition:
        raise ValueError(message)


def digest(path):
    with path.open('rb') as fp:
        return hashlib.file_digest(fp, 'sha256').hexdigest()


def read_store(archive, *, allow_overlay=False):
    names = set(archive.namelist())
    check(len(names) == len(archive.infolist()), 'Duplicate ZIP entries')
    check(not any(re.fullmatch(r'META-INF/[^/]+\.(SF|RSA|DSA|EC)', name, re.I)
                  for name in names), 'Signed input')
    check(pack.READER in names and pack.INDEX in names, 'An existing formed material index is required')
    result = {}
    targets = set()
    for line in archive.read(pack.INDEX).decode('ascii').splitlines():
        name, blob = line.split('\t')
        png = pack.ASSETS + name
        check(len(line) <= 512 and len(result) < 65536 and pack.PNG.fullmatch(png)
              and name not in result and re.fullmatch(r'[0-9a-f]{64}\.(png|webp|rle)', blob),
              'Invalid material mapping: ' + line)
        check(png[:-4] + '.webp' not in names and png[:-4] + '.webp.mcmeta' not in names,
              'Conflicting WebP: ' + png)
        if png in names:
            check(allow_overlay, 'Unresolved overlay: ' + png)
        else:
            check(png + '.mcmeta' not in names, 'Metadata requires its original PNG: ' + png)
        result[name] = blob
        targets.add(pack.STORE + blob)
    actual = {n for n in names if n.startswith(pack.STORE) and not n.endswith('/')}
    check(actual == targets | {pack.INDEX}, 'Orphan or missing material payload')
    for n in targets:
        check(pack.sha(archive.read(n)) == Path(n).stem, 'Bad material digest: ' + n)
    return result


def pack_delta(archive, directory, args):
    # Isolate just the eligible new PNGs. Reuse the full packer's exact eligibility,
    # codec selection, cache and Java pixel comparison, including hidden alpha colours.
    raw = directory / 'maps.jar'
    with ZipFile(raw, 'x') as small:
        for n in [pack.READER, *pack.images(archive)]:
            small.writestr(ZipInfo(n), archive.read(n))
    parts = pack.encode_cache(raw, args.cache, args.workers)
    runs = pack.encode_cache(raw, args.cache / 'runs', args.workers, 'rle-2', material_runs.encode)
    output = directory / 'maps-packed.jar'
    pack.rewrite(raw, output, parts, args.java, args.classpath, runs=runs)
    return output


def merge(src, delta, target):
    mapping = read_store(src, allow_overlay=True)
    changes = read_store(delta)
    replaced = {k for k in mapping if pack.ASSETS + k in src.NameToInfo}
    for name in replaced:
        # A new ineligible PNG (e.g. with metadata) remains public and supersedes its old alias.
        del mapping[name]
    mapping.update(changes)
    exchanges = set(pack.exchanges(src))
    check(changes or replaced or exchanges, 'No eligible changes')
    if any(v.endswith('.rle') for v in mapping.values()):
        reader = pack.READER.replace('FormedImages.class', 'MaterialRuns.class')
        check(reader in src.NameToInfo, 'No material run reader in candidate')
        if any(v.endswith('.rle') for v in changes.values()):
            check(b'RLE2' in src.read(reader), 'Update the material reader before adding RLE2 textures')
    index = ''.join(k + '\t' + v + '\n' for k, v in sorted(mapping.items())).encode('ascii')
    exclude = exchanges | {pack.ASSETS + name for name in changes}
    keep = [entry for entry in src.infolist() if not entry.filename.startswith(pack.STORE)
            and entry.filename not in exclude]
    blobs = sorted({pack.STORE + blob for blob in mapping.values()})
    with ZipFile(target, 'x') as out:
        out.comment = src.comment
        for entry in keep:
            out.writestr(copy(entry), src.read(entry), compresslevel=9)
        out.writestr(ZipInfo(pack.INDEX), index, ZIP_DEFLATED, compresslevel=9)
        for n in blobs:
            source = src if n in src.NameToInfo else delta
            out.writestr(ZipInfo(n), source.read(n))
    with ZipFile(target) as final:
        check(read_store(final) == mapping, 'Final mapping changed')
        check(set(final.namelist()) == {entry.filename for entry in keep} | set(blobs) | {pack.INDEX},
              'Unexpected output entries')
        for entry in keep:
            check(src.read(entry) == final.read(entry.filename), 'Unrelated change: ' + entry.filename)
    print('Verified', len(mapping), 'paths,', len(blobs), 'unique maps,', len(changes),
          'encoded,', len(replaced), 'overrides,', len(exchanges), 'exchange files excluded')


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--classpath', required=True, help='CheckFormedImages, WebP and Airlift classpath')
    parser.add_argument('--cache', type=Path, default=Path('.gradle/formed-images'))
    parser.add_argument('--java', default='java')
    parser.add_argument('--workers', type=int, choices=range(1, 9), default=4)
    args = parser.parse_args()
    check(args.source.is_file() and args.source.resolve() == args.source.absolute(), 'Invalid input')
    check(not args.output.exists() and args.output.resolve() == args.output.absolute(), 'Unsafe or existing output')
    check(all(p.parent.name.lower() != 'mods' for p in (args.source, args.output)), 'Use a build directory')
    stage = args.output.with_name(args.output.name + '.work')
    stage.mkdir(exist_ok=False)
    target = stage / 'verified.jar'
    initial = digest(args.source)
    with ZipFile(args.source) as src:
        with ZipFile(pack_delta(src, stage, args)) as delta:
            merge(src, delta, target)
    check(initial == digest(args.source), 'Candidate changed while packing')
    check(not args.output.exists(), 'Concurrent output')
    target.rename(args.output)
    print('Source', initial, args.source.stat().st_size, 'bytes')
    print('Output', digest(args.output), args.output.stat().st_size, 'bytes')


if __name__ == '__main__':
    main()
