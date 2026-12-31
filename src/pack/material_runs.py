"""Optional lossless representation for smooth 8-bit material maps.

A plane starts at its first sample. Tokens give the gap to the next change and
the signed byte delta, followed by a zero change just past the last pixel.
The decoder compares the full encoded digest before opening the zlib stream.
The runtime reader reuses an Inflater across maps, including the first scene.
"""
from io import BytesIO
from struct import pack

from PIL import Image
import zlib

LIMIT = 262144


def _plane(samples, tokens):
    start = 0
    current = samples[0]
    for pos, value in enumerate(samples):
        if value == current:
            continue
        delta = ((value - current + 128) & 255) - 128
        code = (delta << 1) ^ (delta >> 7)
        gap = pos - start
        while gap > 255:
            tokens.extend((31, 255, 0))
            gap -= 256
        if gap < 31 and code <= 8:
            tokens.append(((code - 1) << 5) | gap)
        else:
            tokens.extend((31, gap, code))
        current = value
        start = pos + 1
    gap = len(samples) - start
    while gap > 255:
        tokens.extend((31, 255, 0))
        gap -= 256
    tokens.extend((31, gap, 0))


def encode(raw):
    # Restrict work to smaller candidates. Public PNGs and animated/metadata-bearing
    # assets are excluded by the main packing pass, even if their pixel data is simple.
    if len(raw) > 131072:
        return None
    with Image.open(BytesIO(raw)) as image:
        w, h = image.size
        if max(w, h) > 1024 or w * h > LIMIT or image.mode not in ('RGB', 'RGBA'):
            return None
        rgba = image.convert('RGBA')
        varying = 0
        tokens = bytearray()
        for i, plane in enumerate(rgba.split()):
            lo, hi = plane.getextrema()
            if lo != hi:
                varying |= 1 << i
                _plane(plane.tobytes(), tokens)
                if len(tokens) > LIMIT:
                    return None
        if not varying:
            return None
        header = pack('>4sHH5B', b'RLE2', w, h, *rgba.getpixel((0, 0)), varying)
        frame = zlib.compress(tokens, 9)
        return header + frame if len(header) + len(frame) < min(len(raw), 131072) else None
