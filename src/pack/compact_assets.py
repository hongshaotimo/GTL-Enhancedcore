"""Private machine textures. Only pinned base colours use grade 1. Never mutate the input JAR."""
import argparse
import hashlib
import io
import json
import os
from concurrent.futures import ThreadPoolExecutor
from contextlib import ExitStack
from pathlib import Path
import re
import subprocess
import zipfile as zipf

from PIL import Image
import material_runs
from tune_atlases import ATLAS, tune

ASSETS = 'assets/gtl_enhancedcore/'
MODELS = ASSETS + 'models/formed/'
TEXTURES = ASSETS + 'textures/formed/'
STORE = 'data/gtl_enhancedcore/formed-images/'
INDEX = STORE + 'index.tsv'
CACHE_VERSION = 'vp8l-exact-2'
PNG = re.compile(re.escape(TEXTURES) + r'[a-z0-9_]+/[a-z0-9_]+\.png')
READER = 'com/gtl/enhancedcore/client/renderer/FormedImages.class'
PINS = Path(__file__).resolve().with_name('formed-grade1.tsv')
ATLAS_PINS = PINS.with_name('atlas-grades.tsv')


def sha(data):
    return hashlib.sha256(data).hexdigest()


def load_pins():
    # Resource path, original PNG SHA-256, verified grade-1 VP8L SHA-256.
    pins = {}
    for line in PINS.read_text('ascii').splitlines():
        path, source, packed = line.split('\t')
        name = ASSETS + path
        if (name in pins or not PNG.fullmatch(name)
                or not all(re.fullmatch('[0-9a-f]{64}', h) for h in (source, packed))):
            raise ValueError('Invalid formed grade-1 pin: ' + path)
        pins[name] = (source, packed)
    return pins


GRADE1 = load_pins()


def load_atlases():
    pins = {}
    for line in ATLAS_PINS.read_text('ascii').splitlines():
        path, mode, source, packed = line.split('\t')
        name = ASSETS + path
        if (name in pins or not re.fullmatch(r'textures/(?:formed/)?[a-z0-9_]+\.png', path)
                or mode not in ('half', 'gb', 'exact', 'rgb')
                or not all(re.fullmatch('[0-9a-f]{64}', h) for h in (source, packed))):
            raise ValueError('Invalid atlas pin: ' + path)
        pins[name] = mode, source, packed
    return pins


ATLAS_GRADES = load_atlases()
ROUND_RGB = [((v + 1) // 3) * 3 for v in range(256)]


def encode_atlas(data, mode):
    with Image.open(io.BytesIO(data)) as image:
        if image.mode != 'RGB' or image.n_frames != 1 or max(image.size) > 4096:
            raise ValueError('Expected opaque 8-bit atlas')
        if mode == 'half':  # lower rows contain hot surfaces and indicators
            image.paste(image.crop((0, 0, image.width, image.height // 2)).point(ROUND_RGB * 3), (0, 0))
        elif mode == 'gb':  # preserve the full red height field used for normal reconstruction
            image = image.point(list(range(256)) + ROUND_RGB * 2)
        elif mode == 'rgb':
            image = image.point(ROUND_RGB * 3)
        elif mode != 'exact':
            raise ValueError('Unknown atlas grade')
        buffer = io.BytesIO()
        image.save(buffer, 'WEBP', lossless=True, exact=True, quality=80, method=4)
        return buffer.getvalue()


def atlas_payload(data, pin, directory):
    mode, source, expected = pin
    file = directory / (expected + '.webp') if directory else None
    cached = file and file.is_file()
    payload = file.read_bytes() if cached else encode_atlas(data, mode)
    if sha(payload) != expected or payload[8:16] != b'WEBPVP8L' or len(payload) >= len(data):
        raise ValueError('Bad atlas cache or incompatible Pillow/libwebp for ' + source)
    if file and not cached:
        directory.mkdir(parents=True, exist_ok=True)
        stage = file.with_suffix('.tmp.' + str(os.getpid()))
        with stage.open('xb') as out:
            out.write(payload)
        stage.replace(file)
    return payload


def material_key(name, digest):
    pin = GRADE1.get(name)
    # The same PNG at another path must still use the exact cache and RLE candidates.
    return 'grade1-' + digest + '-' + pin[1] if pin and pin[0] == digest else digest


def encode_grade1(data):
    with Image.open(io.BytesIO(data)) as image:
        if image.mode != 'RGB' or image.size != (512, 512) or image.n_frames != 1:
            raise ValueError('Unexpected grade-1 base colour format')
        graded = image.convert('RGBA').point(ROUND_RGB * 3 + list(range(256)))
        buffer = io.BytesIO()
        graded.save(buffer, 'WEBP', lossless=True, exact=True, quality=80, method=4)
        return buffer.getvalue()


def encode(data):
    # Ignore uncommon or animated inputs. Never strip a colour profile or ancillary chunks.
    if data[:8] != b'\x89PNG\r\n\x1a\n' or data[24:26] not in (b'\x08\x02', b'\x08\x06'):
        return None
    pos = 8
    while pos < len(data):
        if data[pos+4:pos+8] not in (b'IHDR', b'IDAT', b'IEND'):
            return None
        pos += 12 + int.from_bytes(data[pos:pos+4], 'big')
    if pos != len(data):
        return None
    with Image.open(io.BytesIO(data)) as source:
        if source.mode not in ('RGB', 'RGBA') or max(source.size) > 4096:
            return None
        best = data
        for quality, method in ((80, 4), (100, 6)):
            buffer = io.BytesIO()
            source.save(buffer, 'WEBP', lossless=True, exact=True, quality=quality, method=method)
            candidate = buffer.getvalue()
            if len(candidate) < len(best) and candidate[12:16] == b'VP8L':
                best = candidate
        if best != data:
            with Image.open(io.BytesIO(best)) as result:
                if result.size != source.size or result.convert('RGBA').tobytes() != source.convert('RGBA').tobytes():
                    raise ValueError('Lossless WebP failed pixel comparison')
        return best


def images(archive):
    # Only the private per-material maps use this path. Atlases, animations, metadata and
    # unrecognised names keep their original resource and the normal loader.
    names = set(archive.namelist())
    return [n for n in sorted(names) if PNG.fullmatch(n) and n + '.mcmeta' not in names
            and n[:-4] + '.webp' not in names and n[:-4] + '.webp.mcmeta' not in names]


def cache_key(digests, version):
    return sha((version + '\n' + '\n'.join(sorted(digests))).encode())


def encode_cache(source, target, workers, version=CACHE_VERSION, encoder=encode):
    """Store only new PNGs in immutable ZIPs. A one-texture rebuild should encode one image."""
    with zipf.ZipFile(source) as jar:
        originals = {}
        for name in images(jar):
            digest = sha(jar.read(name))
            key = material_key(name, digest)
            if key != digest and encoder is not encode:
                continue  # pinned maps always use VP8L, never RLE
            originals.setdefault(key, name)
        target.mkdir(parents=True, exist_ok=True)
        parts = []
        for archive in sorted(target.glob('*.zip')):
            with zipf.ZipFile(archive) as previous:
                files = previous.namelist()
                if cache_key(files, version) != archive.stem or not originals.keys() & set(files):
                    continue
                parts.append(archive)
                for digest in files:
                    originals.pop(digest, None)
        if not originals:
            return parts
        cache = target / (cache_key(originals, version) + '.zip')
        stage = cache.with_suffix('.tmp.' + str(os.getpid()))
        def job(item):
            digest, name = item
            if digest.startswith('grade1-'):
                blob = encode_grade1(jar.read(name))
                if sha(blob) != GRADE1[name][1]:
                    raise ValueError('Unexpected grade-1 encoding, check Pillow/libwebp: ' + name)
                return digest, blob
            return digest, encoder(jar.read(name))

        ordered = sorted(originals.items(), key=lambda pair: -jar.getinfo(pair[1]).file_size)
        with zipf.ZipFile(stage, 'x') as out, ThreadPoolExecutor(max_workers=workers) as pool:
            for i, (digest, blob) in enumerate(pool.map(job, ordered), 1):
                out.writestr(digest, blob or b'')  # empty means keep the public PNG
                if i % 100 == 0:
                    print('Encoded', i, 'of', len(originals), flush=True)
        stage.replace(cache)
        return parts + [cache]


def exchanges(jar):
    # GLB is the designer's exchange file. Only omit when the machine's delivery manifest
    # vouches for it and the runtime mesh, animation, and field all exist in this very JAR.
    glbs = {p for p in jar.namelist() if p.startswith(MODELS) and p.endswith('.glb')}
    if glbs and any(b'.glb' in jar.read(name).lower() for name in jar.namelist() if name.endswith('.class')):
        raise ValueError('A runtime loader may require GLB files')
    for path in sorted(glbs):
        stem = path[:-4]
        if all(stem + suffix in jar.NameToInfo for suffix in ('.bin.gz', '.field.gz', '.timeline.json')):
            manifest = json.loads(jar.read(stem + '.timeline.json'))
            if manifest.get('sha256', {}).get(path.split('/')[-1]) == sha(jar.read(path)):
                yield path


def plan(jar, cache):
    if READER not in jar.NameToInfo:
        raise ValueError('Runtime image loader missing')
    if any(name.startswith(STORE) for name in jar.namelist()):
        raise ValueError('Already compacted')
    if len(set(jar.namelist())) != len(jar.infolist()) or any(
            re.fullmatch(r'META-INF/[^/]+\.(SF|RSA|DSA|EC)', name, re.I) for name in jar.namelist()):
        raise ValueError('Duplicate or signed input')
    from derived_fields import authoring_fields
    remove = set(exchanges(jar))
    remove.update(authoring_fields(jar))
    entries, rows = {}, []
    for name in images(jar):
        original = jar.read(name)
        digest = material_key(name, sha(original))
        blob = cache[digest].read(digest)
        if digest.startswith('grade1-') and sha(blob) != GRADE1[name][1]:
            raise ValueError('Invalid grade-1 cache entry for ' + name)
        if not blob:
            continue
        codec = 'png' if original == blob else 'rle' if blob.startswith(b'RLE1') else 'webp'
        if ((codec == 'webp' and blob[12:16] != b'VP8L') or
                (codec != 'png' and len(blob) >= len(original))):
            raise ValueError('Invalid cache entry for ' + name)
        path = sha(blob) + '.' + codec
        rows.append(name[len(ASSETS):] + '\t' + path + '\n')
        entries.setdefault(STORE + path, digest)
        remove.add(name)
    return remove, entries, ''.join(rows).encode('ascii')


def rewrite(source, output, cache, java, classpath, atlas_cache=None, workers=2, runs=(), grade_cache=None):
    with zipf.ZipFile(source) as jar, ExitStack() as stack:
        payload = {}
        for part in cache:
            opened = stack.enter_context(zipf.ZipFile(part))
            for name in opened.namelist():
                payload.setdefault(name, opened)
        # The standard cache owns eligibility. An excluded PNG has an empty entry.
        for part in runs:
            opened = stack.enter_context(zipf.ZipFile(part))
            for info in opened.infolist():
                digest = info.filename
                if digest in payload and 0 < info.file_size < payload[digest].getinfo(digest).file_size:
                    payload[digest] = opened
        remove, entries, index = plan(jar, payload)
        changed = set()
        converted = {}
        if atlas_cache:
            tune(jar, atlas_cache, min(3, workers))
        with zipf.ZipFile(output, 'x') as out:
            out.comment = jar.comment
            for info in jar.infolist():
                if info.filename in remove:
                    continue
                data = jar.read(info)
                pin = ATLAS_GRADES.get(info.filename)
                if pin and sha(data) == pin[1]:
                    target = info.filename[:-4] + '.webp'
                    if not any(p in jar.NameToInfo for p in (target, target + '.mcmeta', info.filename + '.mcmeta')):
                        out.writestr(zipf.ZipInfo(target, info.date_time), atlas_payload(data, pin, grade_cache))
                        converted[info.filename] = target
                        continue
                if atlas_cache and ATLAS.fullmatch(info.filename):
                    replacement = (atlas_cache / (sha(data) + '.webp')).read_bytes()
                    if replacement:
                        if (len(replacement) >= len(data) or data[8:16] != b'WEBPVP8L'
                                or replacement[8:16] != b'WEBPVP8L'):
                            raise ValueError('Invalid atlas encoding ' + info.filename)
                        data = replacement
                        changed.add(info.filename)
                method = zipf.ZIP_STORED if info.filename.endswith(('.png', '.webp')) and len(data) <= info.compress_size else info.compress_type
                out.writestr(zipf.ZipInfo(info.filename, info.date_time), data, method, compresslevel=9)
            out.writestr(zipf.ZipInfo(INDEX), index, zipf.ZIP_DEFLATED, compresslevel=9)
            for name, digest in sorted(entries.items()):
                out.writestr(zipf.ZipInfo(name), payload[digest].read(digest))
        with zipf.ZipFile(output) as ready:
            if set(ready.namelist()) != (set(jar.namelist()) - remove - set(converted)) | set(entries) | set(converted.values()) | {INDEX}:
                raise ValueError('Output entries differ')
            for path in set(jar.namelist()) - remove - changed - set(converted):
                if ready.read(path) != jar.read(path):
                    raise ValueError('Unrelated change: ' + path)
    subprocess.run([str(java), '-Xmx1280m', '-XX:ActiveProcessorCount=3', '-cp', str(classpath),
                    'CheckFormedImages', str(source), str(output), str(len(changed)), str(PINS), str(ATLAS_PINS)], check=True)
    print('Compacted', len(index.splitlines()), 'paths into', len(entries), 'images,',
          sum(1 for n in remove if n.endswith('.glb')), 'exchange files excluded,',
          source.stat().st_size, '->', output.stat().st_size, 'bytes', flush=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('source', type=Path)
    parser.add_argument('--cache', default=Path('.gradle/formed-images'), type=Path)
    parser.add_argument('--workers', default=4, type=int, choices=range(1, 9))
    parser.add_argument('--cache-only', action='store_true')
    parser.add_argument('--tune-atlases', action='store_true')
    parser.add_argument('--java', default='java')
    parser.add_argument('--classpath')
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    if not args.cache_only and (not args.classpath or not args.output):
        parser.error('Provide --output and --classpath for verified packing')
    cache = encode_cache(args.source, args.cache, args.workers)
    runs = encode_cache(args.source, args.cache / 'runs', args.workers, 'rle-1', material_runs.encode)
    print('Cache segments:', len(cache), 'run-length segments:', len(runs), flush=True)
    if not args.cache_only:
        rewrite(args.source, args.output, cache, args.java, args.classpath,
                args.cache / 'atlas' if args.tune_atlases else None, args.workers, runs, args.cache / 'atlas-grades')


if __name__ == '__main__':
    main()
