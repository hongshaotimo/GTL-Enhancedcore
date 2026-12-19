"""Read-only comparison of all block entity positions/IDs in two saved overworlds."""
import argparse
import io
import json
import re
import struct
import zlib
from pathlib import Path

import nbtlib

SECTOR_BYTES = 4096
HEADER_BYTES = 2 * SECTOR_BYTES


class ExactReader(io.BytesIO):
    """Prevent nbtlib from accepting EOF as a zero-valued tag or compound end."""

    def read(self, size=-1):
        if size < 0:
            raise ValueError("Negative NBT read length")
        data = super().read(size)
        if len(data) != size:
            raise EOFError("Truncated NBT payload")
        return data


def decode_chunk(allocation):
    """Decode one allocated Anvil sector range, including its length/type header."""
    if len(allocation) < 5:
        raise ValueError("Truncated chunk header")
    length = struct.unpack_from(">I", allocation)[0]
    if length < 1 or length + 4 > len(allocation):
        raise ValueError("Chunk length is zero or payload exceeds allocation/file data")
    compression = allocation[4]
    if compression & 0x80:
        raise ValueError("External .mcc chunk storage is unsupported")
    payload = allocation[5:4 + length]
    if compression in (1, 2):
        decoder = zlib.decompressobj(31 if compression == 1 else 15)
        payload = decoder.decompress(payload) + decoder.flush()
        if not decoder.eof or decoder.unused_data or decoder.unconsumed_tail:
            raise ValueError("Incomplete compressed stream or trailing compressed data")
    elif compression != 3:
        raise ValueError(f"Unsupported compression type {compression}")
    stream = ExactReader(payload)
    root = nbtlib.File.parse(stream)
    if stream.tell() != len(payload):
        raise ValueError("Trailing data after chunk NBT")
    return root


def block_entities(root, chunk_x, chunk_z):
    """Extract identities only; inventory, energy, progress and other NBT are ignored."""
    for key, expected in (("xPos", chunk_x), ("zPos", chunk_z)):
        if not isinstance(root.get(key), nbtlib.Int) or root[key] != expected:
            raise ValueError(f"Invalid {key}; expected chunk coordinate {expected}")
    entries = root.get("block_entities")
    if not isinstance(entries, nbtlib.List):
        raise ValueError("Missing or invalid MC 1.20.1 block_entities list")
    if entries.subtype not in (nbtlib.Compound, nbtlib.End):
        raise ValueError("block_entities must contain compound tags")
    result = {}
    for entry in entries:
        if not isinstance(entry, nbtlib.Compound):
            raise ValueError("Invalid block entity compound")
        if any(not isinstance(entry.get(axis), nbtlib.Int) for axis in ("x", "y", "z")):
            raise ValueError("Missing or invalid block entity coordinates")
        if not isinstance(entry.get("id"), nbtlib.String) or not entry["id"]:
            raise ValueError("Missing or invalid block entity id")
        position = tuple(int(entry[axis]) for axis in ("x", "y", "z"))
        if (position[0] // 16, position[2] // 16) != (chunk_x, chunk_z):
            raise ValueError(f"Block entity {position} lies outside its chunk")
        if position in result:
            raise ValueError(f"Duplicate block entity position {position}")
        result[position] = str(entry["id"])
    return result


def parse_region(data, region_x, region_z):
    """Parse region bytes without filesystem access, retaining per-chunk failures."""
    if len(data) < HEADER_BYTES:
        raise ValueError("Truncated region header")
    entities, failures = {}, []
    chunks = be_chunks = 0
    occupied = {0, 1}
    for slot in range(1024):
        location = struct.unpack_from(">I", data, slot * 4)[0]
        if location == 0:
            continue
        chunk_x = region_x * 32 + slot % 32
        chunk_z = region_z * 32 + slot // 32
        try:
            offset, sectors = location >> 8, location & 255
            if offset < 2 or sectors == 0:
                raise ValueError("Invalid chunk location entry")
            end = (offset + sectors) * SECTOR_BYTES
            allocation = set(range(offset, offset + sectors))
            if occupied.intersection(allocation):
                raise ValueError("Overlapping chunk allocations")
            occupied.update(allocation)
            # EOF may omit unused sector padding; decode_chunk checks actual header/payload bytes.
            root = decode_chunk(data[offset * SECTOR_BYTES:end])
            found = block_entities(root, chunk_x, chunk_z)
            entities.update(found)
            chunks += 1
            be_chunks += bool(found)
        except Exception as error:
            failures.append({"chunk_x": chunk_x, "chunk_z": chunk_z,
                             "error": f"{type(error).__name__}: {error}"})
    return entities, chunks, be_chunks, failures


def scan_world(world):
    """Read only world/region/*.mca; errors make the resulting inventory incomplete."""
    directory = world / "region"
    entities, failures = {}, []
    counts = {"world": str(world), "regions": 0, "chunks": 0,
              "chunks_with_block_entities": 0, "block_entities": 0}
    try:
        paths = sorted(path for path in directory.iterdir() if path.suffix == ".mca")
        if not paths:
            raise ValueError("No region/*.mca files found")
    except (OSError, ValueError) as error:
        failures.append({"region": str(directory), "error": f"{type(error).__name__}: {error}"})
        return entities, counts, failures
    counts["regions"] = len(paths)
    for path in paths:
        try:
            match = re.fullmatch(r"r\.(-?\d+)\.(-?\d+)\.mca", path.name)
            if not match:
                raise ValueError("Invalid region filename")
            found, chunks, be_chunks, errors = parse_region(
                path.read_bytes(), int(match[1]), int(match[2]))
            counts["chunks"] += chunks
            counts["chunks_with_block_entities"] += be_chunks
            failures.extend({"region": str(path), **error} for error in errors)
            for position, entity_id in found.items():
                if position in entities:
                    failures.append({"region": str(path),
                                     "error": f"Duplicate block entity position {position}"})
                else:
                    entities[position] = entity_id
        except Exception as error:
            failures.append({"region": str(path), "error": f"{type(error).__name__}: {error}"})
    counts["block_entities"] = len(entities)
    return entities, counts, failures


def compare_entities(source, target):
    missing, changes = [], []
    for position, entity_id in sorted(source.items()):
        coordinate = dict(zip(("x", "y", "z"), position))
        if position not in target:
            missing.append({**coordinate, "id": entity_id})
        elif target[position] != entity_id:
            changes.append({**coordinate, "source_id": entity_id, "target_id": target[position]})
    return missing, changes


def compare_worlds(source_world, target_world):
    source, source_counts, source_errors = scan_world(source_world)
    target, target_counts, target_errors = scan_world(target_world)
    missing, changes = compare_entities(source, target)
    failures = ([{"side": "source", **error} for error in source_errors]
                + [{"side": "target", **error} for error in target_errors])
    # Bitmask: missing=1, changed ID=2, parse/read failure=4; combinations are retained.
    code = int(bool(missing)) | (2 if changes else 0) | (4 if failures else 0)
    return {"ok": code == 0, "exit_code": code, "scope": "region/*.mca (overworld only)",
            "comparison_complete": not failures, "source": source_counts, "target": target_counts,
            "preserved": len(source) - len(missing) - len(changes),
            "missing": missing, "id_changes": changes, "parse_failures": failures}


def main(argv=None):
    parser = argparse.ArgumentParser(
        description="Compare all saved overworld block entity coordinates/IDs; no world writes.",
        epilog="Use stopped worlds or stable snapshots. Exit bits: missing=1, ID change=2, "
               "parse/read failure=4, report write failure=8.")
    parser.add_argument("source", type=Path, help="Original world directory")
    parser.add_argument("target", type=Path, help="World directory to verify")
    parser.add_argument("--output", type=Path, help="Also create a new JSON report outside both worlds")
    args = parser.parse_args(argv)
    source, target = args.source.resolve(), args.target.resolve()
    output = args.output.resolve() if args.output else None
    if output is not None:
        if output.is_relative_to(source) or output.is_relative_to(target):
            parser.error("--output must be outside both world directories")
        if output.exists():
            parser.error("--output must name a new file; existing files are never overwritten")
    report = compare_worlds(source, target)
    if output is not None:
        try:
            with output.open("x", encoding="utf-8") as stream:
                stream.write(json.dumps(report, ensure_ascii=True, indent=2) + "\n")
        except OSError as error:
            report["output_error"] = str(error)
            report["exit_code"] |= 8
            report["ok"] = False
    print(json.dumps(report, ensure_ascii=True, indent=2))
    return report["exit_code"]


if __name__ == "__main__":
    raise SystemExit(main())
