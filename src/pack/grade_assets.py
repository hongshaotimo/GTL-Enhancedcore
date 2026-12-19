"""Build-only transport. Authoring assets and game resource packs are never rewritten."""
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import gzip
import os
import sys

try:
    import zstandard as zstd
    from PIL import Image, features
except ImportError as exc:
    raise SystemExit("Install build codecs with python -m pip install -r src/pack/requirements.txt") from exc

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/gtl_enhancedcore'
CACHE = ROOT / '.gradle/graded-assets'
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


def encode_mesh(data):
    raw = gzip.decompress(data)
    if not raw.startswith(b'SHP1'):
        return None  # Opaque and byte-pinned originals must remain ordinary gzip.
    frame = zstd.ZstdCompressor(level=18, write_checksum=True).compress(raw)
    if zstd.get_frame_parameters(frame).window_size > (8 << 20) or len(frame) > (16 << 20):
        return None
    # Retain the gzip resource contract, with a versioned alternative inner stream.
    outer = gzip.compress(b'SHZ1' + frame, compresslevel=1, mtime=0)
    return outer if len(outer) < len(data) else None


def pack(job):
    path, error, pin = job
    data = path.read_bytes()
    original = digest(data)
    if pin and original != pin:
        print('Changed texture kept as PNG:', path.name, flush=True)
        return None
    key = digest(VERSION + bytes([error + 1]) + bytes.fromhex(original))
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
    for path in sorted((ASSETS / 'models/formed').glob('*.bin.gz')):
        jobs.append((mesh / path.name, -1, None))
    with ThreadPoolExecutor(max_workers=3) as pool:
        rows = sorted(r for r in pool.map(pack, jobs) if r)
    manifest.parent.mkdir(exist_ok=True, parents=True)
    manifest.write_text('\n'.join(rows) + '\n', 'utf-8', newline='\n')


if __name__ == '__main__':
    main()
