"""Independent, streaming decoder for SHP1. Source models remain the signed-off SHM1 files."""
from array import array
from functools import lru_cache
from gzip import GzipFile
from io import BytesIO
from itertools import accumulate
from pathlib import Path
from hashlib import sha256
from struct import unpack
import sys
import re

ROOT = 'assets/gtl_enhancedcore/models/formed/'


def _read(stream, count):
    data = stream.read(count)
    if len(data) != count:
        raise ValueError('Truncated packed SHM1 data')
    return data


def _blocks(stream):
    while True:
        stride = _read(stream, 1)[0]
        if stride == 255:
            if stream.read(1):
                raise ValueError('Trailing data in packed SHM1')
            return
        count, = unpack('>H', _read(stream, 2))
        if not count or stride not in (0, 1, 7) or (stride and count > 16384):
            raise ValueError('Invalid SHP1 block')
        if not stride:
            yield _read(stream, count)
            continue
        flags, = unpack('>H', _read(stream, 2))
        if flags >> (stride * 2):
            raise ValueError('Invalid SHP1 lane mode')
        row = bytearray(count * stride * 4)
        for column in range(stride):
            mode = flags >> (column * 2)
            lane = _read(stream, count * 4)
            if mode & 2:
                words = bytearray(count * 4)
                for b in range(4):
                    words[b::4] = lane[b * count:(b + 1) * count]
                lane = words
            if mode & 1:
                words = array('I', lane)
                if sys.byteorder != 'little':
                    words.byteswap()
                deltas = ((v >> 1) ^ -(v & 1) for v in words)
                values = array('I', (v & 0xffffffff for v in accumulate(deltas)))
                if sys.byteorder != 'little':
                    values.byteswap()
                lane = values.tobytes()
            for b in range(4):
                row[column * 4 + b::stride * 4] = lane[b::4]
        yield row


def _mesh_stream(data):
    stream = GzipFile(fileobj=BytesIO(data))
    magic = stream.peek(4)[:4]
    if magic == b'SHZ2':
        import zstandard
        # Keep only the encoded frames in memory. Retain the independent SHP1
        # parser and require exact frame lengths, sequence and EOF.
        with stream:
            stream.read(4)
            count, = unpack('>H', _read(stream, 2))
            if not 0 < count <= 64:
                raise ValueError('Bad mesh frame count')
            frames = [unpack('>II32s', _read(stream, 40)) for _ in range(count)]
            encoded = BytesIO()
            for coded, size, fingerprint in frames:
                if not 0 < coded <= (4 << 20) - 64 or not 0 < size <= (8 << 20) - 64:
                    raise ValueError('Bad mesh frame size')
                frame = _read(stream, coded)
                if (sha256(frame).digest() != fingerprint
                        or zstandard.frame_content_size(frame) != size
                        or zstandard.get_frame_parameters(frame).window_size > 8 << 20):
                    raise ValueError('Unexpected mesh frame')
                encoded.write(frame)
            if stream.read(1):
                raise ValueError('Trailing mesh data')
        encoded.seek(0)
        return zstandard.ZstdDecompressor().stream_reader(encoded, read_across_frames=True)
    if magic != b'SHZ1':
        return stream
    import zstandard
    with stream:
        stream.read(4)
        frame = stream.read((16 << 20) + 1)
    if len(frame) > 16 << 20 or zstandard.get_frame_parameters(frame).window_size > 8 << 20:
        raise ValueError('Oversize packed mesh')
    return zstandard.ZstdDecompressor().stream_reader(frame)


def decode_shm(data):
    with _mesh_stream(data) as stream:
        magic = _read(stream, 4)
        if magic == b'SHM1':
            return magic + stream.read()
        if magic != b'SHP1':
            raise ValueError('Unknown mesh transport')
        return b''.join(_blocks(stream))


def packed_name(jar, name):
    prefix = 'assets/gtl_enhancedcore/'
    if name.startswith(prefix + 'textures/formed/') and name.endswith('.png'):
        folder = 'data/gtl_enhancedcore/formed-images/'
        if not hasattr(jar, '_formed_images'):
            aliases = {}
            if folder + 'index.tsv' in jar.NameToInfo:
                for line in jar.read(folder + 'index.tsv').decode('ascii').splitlines():
                    path, blob = line.split('\t')
                    if (not re.fullmatch(r'textures/formed/[a-z0-9_]+/[a-z0-9_]+\.png', path)
                            or not re.fullmatch(r'[0-9a-f]{64}\.(png|webp|rle)', blob)
                            or prefix + path in aliases or prefix + path in jar.NameToInfo
                            or prefix + path + '.mcmeta' in jar.NameToInfo
                            or sha256(jar.read(folder + blob)).hexdigest() != blob[:64]):
                        raise ValueError('Bad formed image mapping: ' + line)
                    aliases[prefix + path] = folder + blob
            jar._formed_images = aliases
        if name in jar._formed_images:
            return jar._formed_images[name]
    if name.startswith('assets/gtl_enhancedcore/textures/') and name.endswith('.png'):
        webp = name[:-4] + '.webp'
        if webp in jar.NameToInfo:
            if name in jar.NameToInfo:
                raise ValueError('Duplicate PNG and WebP: ' + name)
            return webp
    return name


def _matches_material_runs(blob, source):
    """Read each plane independently of the production renderer and compare to the authored PNG."""
    from PIL import Image
    if not 13 < len(blob) < 131072:
        return False
    width, height, *base, mask = unpack('>HH5B', blob[4:13])
    size = width * height
    if not 0 < size <= 262144 or max(width, height) > 1024 or not 0 < mask < 16:
        return False
    with Image.open(BytesIO(source)) as img:
        if img.size != (width, height) or img.n_frames != 1:
            return False
        channels = img.convert('RGBA').split()
    if blob[:4] == b'RLE2':
        import zlib
        decoder = zlib.decompressobj()
        try:
            data = decoder.decompress(blob[13:], 262145)
        except zlib.error:
            return False
        if not decoder.eof or decoder.unused_data or not 0 < len(data) <= 262144:
            return False
    elif blob[:4] == b'RLE1':
        import zstandard as zstd
        if not 0 < zstd.frame_content_size(blob[13:]) <= 262144:
            return False
        data = zstd.ZstdDecompressor().decompress(blob[13:])
    else:
        return False
    stream = iter(data)
    for ch, plane in enumerate(channels):
        if not (mask & (1 << ch)):
            if plane.getextrema() != (base[ch], base[ch]):
                return False
            continue
        value = base[ch]
        data = bytearray()
        for token in stream:
            gap, step = token & 31, (token >> 5) + 1
            if gap == 31:
                if token != 31:
                    return False
                gap, step = next(stream, -1), next(stream, -1)
                if step < 0:
                    return False
            data.extend(bytes([value]) * gap)
            if len(data) == size and step == 0:
                break
            if len(data) >= size:
                return False
            value = (value + ((step >> 1) ^ -(step & 1))) & 255
            data.append(value)
        else:
            return False
        if data != plane.tobytes():
            return False
    return next(stream, None) is None


@lru_cache(maxsize=1)
def _grade_pins():
    base = Path(__file__).resolve().parents[1] / 'src/pack'
    pins = {}
    for file in ('formed-grade1.tsv', 'atlas-grades.tsv'):
        for line in (base / file).read_text('ascii').splitlines():
            path, *rule, origin, encoded = line.split('\t')
            key = 'assets/gtl_enhancedcore/' + path
            if key in pins or len(rule) > 1:
                raise ValueError('Invalid texture grade: ' + path)
            pins[key] = origin, encoded, rule[0] if rule else 'rgb'
    return pins


def _pinned_pixels(source, packaged, mode):
    from PIL import Image
    with Image.open(BytesIO(source)) as image, Image.open(BytesIO(packaged)) as encoded:
        if image.size != encoded.size or image.n_frames != 1 or encoded.n_frames != 1:
            return False
        raw = image.convert('RGBA')
        identity = list(range(256))
        reduced = [round(c / 3) * 3 for c in identity]
        if mode in ('rgb', 'gb', 'half'):
            lut = (identity if mode == 'gb' else reduced) + reduced * 2 + identity
            region = (0, 0, raw.width, raw.height // 2 if mode == 'half' else raw.height)
            raw.paste(raw.crop(region).point(lut), region)
        elif mode != 'exact':
            raise ValueError('Unknown material grade: ' + mode)
        return encoded.convert('RGBA').tobytes() == raw.tobytes()


def matches_resource(name, packaged, source):
    """Check reviewed grades in decoded RGBA, and require exact recovery of SHM1."""
    if packaged == source:
        return True
    if name.startswith('assets/gtl_enhancedcore/textures/') and name.endswith('.png'):
        from PIL import Image
        pin = _grade_pins().get(name)
        if pin and pin[0] == sha256(source).hexdigest() and pin[1] == sha256(packaged).hexdigest():
            return packaged[8:16] == b'WEBPVP8L' and _pinned_pixels(source, packaged, pin[2])
        if name.startswith('assets/gtl_enhancedcore/textures/formed/'):
            if packaged.startswith((b'RLE1', b'RLE2')):
                return _matches_material_runs(packaged, source)
            if packaged[8:16] != b'WEBPVP8L':
                return False
            with Image.open(BytesIO(source)) as src, Image.open(BytesIO(packaged)) as dst:
                return (src.size == dst.size and src.n_frames == dst.n_frames == 1
                        and src.convert('RGBA').tobytes() == dst.convert('RGBA').tobytes())
        profiles = Path(__file__).resolve().parents[1] / 'src/pack/texture-streams.tsv'
        rows = [line.split('\t') for line in profiles.read_text(encoding='utf-8').splitlines()]
        match = [int(e) for leaf,e,pin in rows if name == 'assets/gtl_enhancedcore/textures/' + leaf
                 and sha256(source).hexdigest() == pin]
        if len(match) != 1 or match[0] not in (0, 1, 2) or packaged[8:16] != b'WEBPVP8L':
            return False
        with Image.open(BytesIO(source)) as src, Image.open(BytesIO(packaged)) as dst:
            if src.size != dst.size or dst.n_frames != 1:
                return False
            step = 2 * match[0] + 1
            palette = [round(c / step) * step for c in range(256)]
            expected = src.convert('RGBA').point(3 * palette + list(range(256)))
            return dst.convert('RGBA').tobytes() == expected.tobytes()
    cal = name == ROOT + 'create_aggregation.cal.gz'
    if not cal and (not name.startswith(ROOT) or not name.endswith('.bin.gz')):
        return False
    with _mesh_stream(packaged) as new, GzipFile(fileobj=BytesIO(source)) as old:
        ore = re.fullmatch(r'me_ore_processing_center_[1-5]\.bin\.gz', name[len(ROOT):])
        if _read(new, 4) != b'SHP1' or old.peek(4)[:4] != (b'CAL2' if cal else b'ORE2' if ore else b'SHM1'):
            return False
        for block in _blocks(new):
            if _read(old, len(block)) != block:
                return False
        return not old.read(1)
def verify_pose_companions(jar, resources):
    """Cross-check SPM1 against the authored rows and full timeline, not the packer."""
    expected = set()
    for path in sorted((resources / ROOT).glob('*.bin.gz')):
        with GzipFile(path, 'rb') as stream:
            header = _read(stream, 10)
            magic, count, fixed, animated = unpack('>4sHHH', header)
            if magic != b'SHM1' or not (fixed and animated and fixed + animated == count):
                continue
            name = ROOT + path.name.removesuffix('.bin.gz') + '.pose.gz'
            expected.add(name)
            with GzipFile(fileobj=BytesIO(jar.read(name))) as pose:
                if _read(pose, 14) != b'SPM1' + header:
                    raise ValueError(f'Pose header differs: {name}')
                for mesh in range(count):
                    sizes = _read(stream, 8)
                    if _read(pose, 8) != sizes:
                        raise ValueError(f'Pose mesh differs: {name} #{mesh}')
                    nv, ni = unpack('>II', sizes)
                    skip = 24 + nv * 28 + ni * 4
                    end = stream.tell() + skip
                    if stream.seek(skip, 1) != end:
                        raise ValueError(f'Truncated geometry: {name} #{mesh}')
                while True:
                    data = stream.read(65536)
                    if data != pose.read(65536):
                        raise ValueError(f'Pose timeline differs: {name}')
                    if not data:
                        break
    actual = [n for n in jar.namelist() if n.startswith(ROOT) and n.endswith('.pose.gz')]
    if set(actual) != expected or len(actual) != len(expected):
        raise ValueError('Generated pose index set mismatch or duplicate entries')
    return len(expected)
