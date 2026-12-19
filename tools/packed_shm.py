"""Independent, streaming decoder for SHP1. Source models remain the signed-off SHM1 files."""
from array import array
from gzip import GzipFile
from io import BytesIO
from itertools import accumulate
from pathlib import Path
from hashlib import sha256
from struct import unpack
import sys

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


def decode_shm(data):
    with GzipFile(fileobj=BytesIO(data)) as stream:
        magic = _read(stream, 4)
        if magic == b'SHM1':
            return magic + stream.read()
        if magic != b'SHP1':
            raise ValueError('Unknown mesh transport')
        return b''.join(_blocks(stream))


def matches_resource(name, packaged, source):
    """Only allow byte identity, the five audited PNG stream pairs, or exact SHM1 recovery."""
    if packaged == source:
        return True
    if name.startswith('assets/gtl_enhancedcore/textures/') and name.endswith('.png'):
        profiles = Path(__file__).resolve().parents[1] / 'src/pack/texture-streams.tsv'
        # Review pins both byte streams. The build additionally reconstructs every RGB(A)
        # byte and checks the sample digest; don't allow generic re-encodes or flipped alpha.
        pairs = [line.split('\t') for line in profiles.read_text(encoding='utf-8').splitlines()]
        if len(pairs) != 5 or any(len(row) != 4 for row in pairs) or len({row[0] for row in pairs}) != 5:
            raise ValueError('Invalid texture-streams.tsv')
        return any(name == 'assets/gtl_enhancedcore/textures/' + filename
                   and source[:33] == packaged[:33] and source[-12:] == packaged[-12:]
                   and sha256(source).hexdigest() == authored
                   and sha256(packaged).hexdigest() == encoded
                   for filename, authored, _, encoded in pairs)
    if not name.startswith(ROOT) or not name.endswith('.bin.gz'):
        return False
    with GzipFile(fileobj=BytesIO(packaged)) as new, GzipFile(fileobj=BytesIO(source)) as old:
        if _read(new, 4) != b'SHP1' or old.peek(4)[:4] != b'SHM1':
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
