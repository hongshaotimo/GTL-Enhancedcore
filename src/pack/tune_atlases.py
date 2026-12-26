"""Optional release pass. Retry existing VP8L frames without changing even transparent pixels."""
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import argparse
import os
import re
import time
import zipfile

from PIL import Image

ATLAS = re.compile(r'assets/gtl_enhancedcore/textures/[a-z0-9_]+\.webp')


def retry(data):
    best = data
    if data[8:16] != b'WEBPVP8L':
        return best
    with Image.open(BytesIO(data)) as image:
        if image.n_frames != 1 or max(image.size) > 4096:
            return best
        stream = BytesIO()
        image.save(stream, 'WEBP', lossless=True, quality=100, method=6, exact=True)
        candidate = stream.getvalue()
        if len(candidate) < len(best) and candidate[8:16] == b'WEBPVP8L':
            with Image.open(BytesIO(candidate)) as result:
                if result.size != image.size or result.convert('RGBA').tobytes() != image.convert('RGBA').tobytes():
                    raise ValueError('Not a pixel-identical encoding')
            best = candidate
    return best


def tune(jar, cache, workers):
    cache.mkdir(parents=True, exist_ok=True)
    names = [n for n in jar.namelist() if ATLAS.fullmatch(n)]
    def optimize(name):
        start = time.monotonic()
        original = jar.read(name)
        key = sha256(original).hexdigest()
        dest = cache / (key + '.webp')
        if not dest.exists():
            new = retry(original)
            stage = dest.with_suffix('.tmp.' + str(os.getpid()))
            stage.write_bytes(new if len(new) < len(original) else b'')
            stage.replace(dest)
        print(name.rsplit('/',1)[1],len(original),'->',dest.stat().st_size or len(original),
              round(time.monotonic()-start, 2), flush=True)

    with ThreadPoolExecutor(max_workers=workers) as pool:
        list(pool.map(optimize, sorted(names, key=lambda n: -jar.getinfo(n).file_size)))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('jar', type=Path)
    parser.add_argument('--cache', type=Path, default=Path('.gradle/formed-images/atlas'))
    parser.add_argument('--workers', type=int, default=2, choices=range(1, 5))
    args = parser.parse_args()
    with zipfile.ZipFile(args.jar) as source:
        tune(source, args.cache, args.workers)
