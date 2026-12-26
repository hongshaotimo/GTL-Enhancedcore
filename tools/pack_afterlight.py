"""Keep authored AV1 shots at their original quality and a single rescue image per live shot.

Usage: python tools/pack_afterlight.py ORIGINAL.ivf NEW.ivf /path/to/ffmpeg
Both inputs are local. Neither the original film nor the mixed audio is overwritten.
"""
from pathlib import Path
import hashlib
import struct
import subprocess
import sys

HEADER = struct.Struct("<4sHH4sHHIIII")
PACKET = struct.Struct("<IQ")
PROPERTIES = (b"DKIF", 0, 32, b"AV01", 1920, 816, 30, 1)
ORIGINAL = "411c505e233b332fbcd9ec6c05cc985d2c5a65c56b539226f3fb5be3a4b3fdfb"
FRAMES = 5850
CUTS = (1205, 1354, 1503, 1653, 1802, 1952, 2104, 2254, 2404, 2553, 2702, 2854,
        3004, 3154, 3306, 3441, 3596)

def packets(stream, count):
    if HEADER.unpack(stream.read(32)) != PROPERTIES + (count, 0):
        raise ValueError("Unexpected Afterlight header")
    for i in range(count):
        size, number = PACKET.unpack(stream.read(12))
        if not 0 < size <= 4 * 1024 * 1024 or number != i:
            raise ValueError(f"Unexpected packet at {i}")
        data = stream.read(size)
        if len(data) != size:
            raise EOFError(i)
        yield data
    if stream.read(1):
        raise ValueError("Unexpected Afterlight trailer")

def rescue(ffmpeg, clip, begin, end):
    # The authoring edit starts each cut at an independently decodable key frame.
    index = (end - begin) // 2
    process = subprocess.run([
        ffmpeg, "-nostdin", "-v", "error", "-xerror", "-threads", "1", "-filter_threads", "1",
        "-f", "ivf", "-i", "pipe:0", "-an", "-vf", f"select=eq(n\\,{index}),setpts=0",
        "-frames:v", "1", "-pix_fmt", "yuv420p10le", "-c:v", "libaom-av1", "-crf", "44",
        "-b:v", "0", "-g", "1", "-cpu-used", "6", "-threads", "1", "-row-mt", "0",
        "-color_primaries", "bt709", "-color_trc", "bt709", "-colorspace", "bt709",
        "-fflags", "+bitexact", "-f", "ivf", "pipe:1"
    ], input=clip, stdout=subprocess.PIPE, check=True)
    raw = process.stdout
    if HEADER.unpack_from(raw)[:8] != PROPERTIES or PACKET.unpack_from(raw, 32) != (len(raw) - 44, 0):
        raise ValueError(f"Bad rescue shot at {begin}")
    return raw[44:]

def pack(source, target, ffmpeg):
    with source.open("rb") as f:
        if hashlib.file_digest(f, "sha256").hexdigest() != ORIGINAL:
            raise ValueError("Use the original 5850-frame cinema release")
    n = FRAMES - (CUTS[-1] - CUTS[0]) + len(CUTS) - 1
    movie = bytearray(HEADER.pack(*PROPERTIES, n, 0))
    output_index = 0
    with source.open("rb") as f:
        packets_in = enumerate(packets(f, FRAMES))
        for i, data in packets_in:
            if CUTS[0] <= i < CUTS[-1]:
                end = CUTS[CUTS.index(i) + 1]
                clip = bytearray(HEADER.pack(*PROPERTIES, end - i, 0))
                for k in range(end - i):
                    if k:
                        _, data = next(packets_in)
                    clip += PACKET.pack(len(data), k)
                    clip += data
                data = rescue(ffmpeg, clip, i, end)
                print(f"Shot {CUTS.index(i) + 8}: {len(data)} bytes", flush=True)
            movie += PACKET.pack(len(data), output_index)
            movie += data
            output_index += 1
    if output_index != n:
        raise ValueError("Wrong reel length")
    if target.exists():
        if target.read_bytes() != movie:
            raise FileExistsError(target)
    else:
        with target.open("xb") as f:
            f.write(movie)
    print(n, len(movie), hashlib.sha256(movie).hexdigest())

if __name__ == "__main__":
    pack(*(Path(arg) for arg in sys.argv[1:]))
