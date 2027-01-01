"""Build-only transport. Authoring assets and game resource packs are never rewritten."""
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import gzip
import os
import sys
import struct

try:
    import zstandard as zstd
    from PIL import Image, features
except ImportError as exc:
    raise SystemExit("Install build codecs with python -m pip install -r src/pack/requirements.txt") from exc

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/gtl_enhancedcore'
CACHE = Path(os.environ.get('GTL_GRADED_ASSETS', ROOT / '.gradle/graded-assets'))
VERSION = b'GTL-WebP1-Zstd1'
PROFILES = Path(__file__).with_name('texture-streams.tsv')


def digest(data):
    return sha256(data).hexdigest()


def encode_texture(data, error):
    with Image.open(BytesIO(data)) as img:
        if img.mode not in ('RGB', 'RGBA') or img.n_frames != 1 or max(img.size) > 4096:
            raise ValueError("Expected static 8-bit RGB(A) up to 4096")
        # All allowed steps divide 255. Never quantize opacity, height or other alpha data.
        step = error * 2 + 1
        lut = [((x + error) // step) * step for x in range(256)]
        graded = img.point(lut * 3 + list(range(256)) * (img.mode == 'RGBA'))
        out = BytesIO()
        graded.save(out, 'WEBP', lossless=True, exact=True, quality=80, method=4)
        return out.getvalue()


# SHZ2 keeps the SHP1 byte sequence. Each independent Zstd frame fits a reusable
# scratch buffer. The JAR pins the ordered directory, which pins every payload.
FRAME_PLAN = Path(__file__).with_name('mesh-frames.tsv')
MESH_VERSION = b'GTL-SHZ2-b8-l21-v1' + sha256(FRAME_PLAN.read_bytes()).digest()
MAX_RAW = (8 << 20) - 64
MAX_CODED = (4 << 20) - 64


def natural_ends(raw):
    pos = 4
    while raw[pos] != 255:
        kind, count = struct.unpack_from('>BH', raw, pos)
        if kind not in (0, 1, 7) or not 0 < count <= (16384 if kind else 65535):
            raise ValueError('Invalid SHP1 block')
        end = pos + (5 + count * 4 * kind if kind else 3 + count)
        pos = end
        if raw[pos] != 255:
            yield pos
    if pos + 1 != len(raw):
        raise ValueError('Trailing SHP1 bytes')
    yield len(raw)


def mesh_chunks(raw):
    # A few highly repetitive models benefit from cuts at specific block
    # boundaries. An edit to any byte automatically restores generic chunking.
    digest_raw = digest(raw)
    for line in FRAME_PLAN.read_text('ascii').splitlines():
        key, name, spec = line.split('\t')
        if key != digest_raw:
            continue
        ends = set(natural_ends(raw))
        start = 0
        for pair in spec.split(','):
            size, level = map(int, pair.split(':'))
            if not 0 < size <= MAX_RAW or start + size not in ends or level not in (21, 22):
                raise ValueError('Invalid mesh cut for ' + name)
            yield raw[start:start+size], level
            start += size
        if start != len(raw):
            raise ValueError('Incomplete mesh plan for ' + name)
        return
    start = prev = 0
    for end in natural_ends(raw):
        if end - start > MAX_RAW:
            yield raw[start:prev], 21
            start = prev
        prev = end
    yield raw[start:], 21


def encode_frames(raw):
    codec = None
    active_level = None
    frames = []
    directory = bytearray()
    for chunk, level in mesh_chunks(raw):
        if level != active_level:
            codec = zstd.ZstdCompressor(level=level, threads=0, write_checksum=True)
            active_level = level
        frame = codec.compress(chunk)
        if len(frame) > MAX_CODED or len(frames) >= 64:
            return None
        directory += struct.pack('>II', len(frame), len(chunk)) + sha256(frame).digest()
        frames.append(frame)
    head = b'SHZ2' + struct.pack('>H', len(frames)) + directory
    return gzip.compress(head + b''.join(frames), compresslevel=0, mtime=0)


def encode_mesh(data):
    raw = gzip.decompress(data)
    if not raw.startswith(b'SHP1'):
        return None  # Opaque and byte-pinned originals must remain ordinary gzip.
    outer = encode_frames(raw)
    return outer if outer and len(outer) < len(data) else None


def pack(job):
    path, error, pin = job
    data = path.read_bytes()
    original = digest(data)
    if pin and original != pin:
        print('Changed texture kept as PNG:', path.name, flush=True)
        return None
    key = digest((VERSION if pin else MESH_VERSION) + bytes([error + 1]) + bytes.fromhex(original))
    blob = CACHE / key
    check = blob.with_suffix('.sha256')
    if blob.is_file() and check.is_file() and digest(blob.read_bytes()) == check.read_text('ascii'):
        packed = blob.read_bytes()
    else:
        packed = encode_texture(data, error) if pin else encode_mesh(data)
        if packed is None or len(packed) >= len(data):
            return None
        tmp = blob.with_suffix('.tmp.' + str(os.getpid()))
        tmp.write_bytes(packed)
        tmp.replace(blob)
        check.write_text(digest(packed), 'ascii')
    name = ('textures/' if pin else 'models/formed/') + path.name
    print(name, len(data), '->', len(packed), flush=True)
    return '\t'.join((name, str(error), original, key, digest(packed)))


def main():
    mesh, manifest = map(Path, sys.argv[1:])
    if not features.check('webp'):
        raise SystemExit('Pillow must support libwebp')
    CACHE.mkdir(parents=True, exist_ok=True)
    jobs = []
    seen = set()
    for row in PROFILES.read_text('utf-8').splitlines():
        name, error, pin = row.split('\t')
        if name != Path(name).name or not name.endswith('.png') or name in seen or error not in ('0','1','2'):
            raise ValueError('Invalid texture grade: ' + name)
        seen.add(name)
        path = ASSETS / 'textures' / name
        if path.is_file():
            jobs.append((path, int(error), pin))
    jobs.sort(key=lambda job: -job[0].stat().st_size)
    models = ASSETS / 'models/formed'
    retired = set(Path(__file__).with_name('retired-resources.txt').read_text('utf-8').splitlines())
    targets = [p for p in models.glob('*.bin.gz')
               if p.relative_to(ROOT / 'src/main/resources').as_posix() not in retired]
    if (models / 'create_aggregation.cal.gz').is_file():
        targets.append(models / 'create_aggregation.cal.gz')
    for path in sorted(targets):
        jobs.append((mesh / path.name, -1, None))
    with ThreadPoolExecutor(max_workers=3) as pool:
        rows = sorted(r for r in pool.map(pack, jobs) if r)
    manifest.parent.mkdir(exist_ok=True, parents=True)
    manifest.write_text('\n'.join(rows) + '\n', 'utf-8', newline='\n')


if __name__ == '__main__':
    main()
