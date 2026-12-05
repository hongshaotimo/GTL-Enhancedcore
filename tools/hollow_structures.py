#!/usr/bin/env python3
"""Bake hidden interior blocks into .pattern.gz resources using reviewed symbol rules.

Run with no arguments to regenerate hollow/ variants, or --check to verify them.
For new patterns, record the confirmed opaque shell symbols, removable symbols and
any minimum retained counts in hidden_structure_rules.json. Unlisted symbols are kept.
Original patterns and their import metadata are never modified.
"""

import argparse
from bisect import bisect_left
from collections import Counter, deque
from functools import cache
import gzip
import json
from pathlib import Path
import re

TOOLS = Path(__file__).resolve().parent
STRUCTURES = TOOLS.parent / "src/main/resources/data/gtl_enhancedcore/structures"
HOLLOW = STRUCTURES / "hollow"
SUFFIX = ".pattern.gz"
OPEN_SPAN = re.compile(rb"\x00+")


def read_pattern(path):
    header, *rows = gzip.decompress(path.read_bytes()).splitlines()
    width, height, depth = map(int, header.split())
    if min(width, height, depth) < 1 or len(rows) != height * depth or any(len(row) != width for row in rows):
        raise ValueError(f"{path}: rows do not match {width} x {height} x {depth}")
    return header, (width, height, depth), rows


def row_neighbors(y, z, height, depth):
    for nz in range(max(z - 1, 0), min(z + 2, depth)):
        for ny in range(max(y - 1, 0), min(y + 2, height)):
            yield nz * height + ny


def exterior_rows(rows, size, opaque):
    """Flood 26-connected exterior through horizontal runs of non-opaque cells."""
    width, height, depth = size
    opaque_table = bytes(symbol in opaque for symbol in range(256))

    @cache
    def open_spans(row):
        return tuple(match.span() for match in OPEN_SPAN.finditer(row.translate(opaque_table)))

    spans = [open_spans(row) for row in rows]
    exterior = [0] * len(rows)
    queue = deque()

    def visit(row, start, end):
        mask = ((1 << (end - start)) - 1) << start
        if not exterior[row] & mask:
            exterior[row] |= mask
            queue.append((row, start, end))

    for row, runs in enumerate(spans):
        z, y = divmod(row, height)
        edge = z in (0, depth - 1) or y in (0, height - 1)
        for start, end in runs:
            if edge or start == 0 or end == width:
                visit(row, start, end)

    while queue:
        row, start, end = queue.popleft()
        z, y = divmod(row, height)
        for neighbor in row_neighbors(y, z, height, depth):
            if neighbor == row:
                continue
            runs = spans[neighbor]
            # The run immediately to the left may overlap or touch diagonally.
            first = max(0, bisect_left(runs, (start,)) - 1)
            for i in range(first, len(runs)):
                left, right = runs[i]
                if left > end:
                    break
                if right >= start:
                    visit(neighbor, left, right)
    return exterior


def hollow(rows, size, opaque, floors):
    """Relax only reviewed cells separated from the exterior by the original shell."""
    width, height, depth = size
    if not opaque or not floors or min(size) < 3:
        return rows, Counter()

    totals = Counter(b"".join(rows))
    remaining = {symbol: totals[symbol] - minimum for symbol, minimum in floors.items()}
    exterior = exterior_rows(rows, size, opaque)
    interior = ((1 << (width - 2)) - 1) << 1
    removed = Counter()
    result = rows.copy()

    for z in range(1, depth - 1):
        for y in range(1, height - 1):
            exposed = 0
            for neighbor in row_neighbors(y, z, height, depth):
                exposed |= exterior[neighbor]
            hidden = interior & ~(exposed | exposed << 1 | exposed >> 1)
            if not hidden:
                continue
            index = z * height + y
            row = bytearray(rows[index])
            while hidden:
                x = (hidden & -hidden).bit_length() - 1
                hidden &= hidden - 1
                symbol = row[x]
                if remaining.get(symbol, 0) > 0:
                    row[x] = ord(" ")
                    remaining[symbol] -= 1
                    removed[symbol] += 1
            result[index] = bytes(row)
    return result, removed


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify generated files without writing")
    args = parser.parse_args()
    rules = json.loads((TOOLS / "hidden_structure_rules.json").read_text(encoding="utf-8"))
    paths = {path.relative_to(STRUCTURES).as_posix(): path
             for path in STRUCTURES.rglob("*" + SUFFIX) if not path.is_relative_to(HOLLOW)}
    if paths.keys() != rules.keys():
        parser.error(f"symbol rules do not match sources: {sorted(paths.keys() ^ rules.keys())}")

    expected = set()
    stale = total = 0
    for relative, path in sorted(paths.items()):
        header, size, rows = read_pattern(path)
        rule = rules[relative]
        opaque = set(rule["opaque"].encode("ascii"))
        floors = {ord(symbol): rule.get("minimum", {}).get(symbol, 0) for symbol in rule["removable"]}
        converted, removed = hollow(rows, size, opaque, floors)
        if not removed:
            continue
        target = HOLLOW / relative
        expected.add(target)
        total += removed.total()
        payload = b"\n".join([header, *converted, b""])
        if target.is_file() and gzip.decompress(target.read_bytes()) == payload:
            continue
        print(f"{relative}: regenerate ({removed.total()} hidden blocks)")
        stale += 1
        if not args.check:
            target.parent.mkdir(parents=True, exist_ok=True)
            temp = target.with_suffix(".tmp")
            temp.write_bytes(gzip.compress(payload, mtime=0))
            temp.replace(target)

    for target in sorted(set(HOLLOW.rglob("*" + SUFFIX)) - expected):
        print(f"{target.relative_to(STRUCTURES)}: obsolete")
        stale += 1
        if not args.check:
            target.unlink()
    print(f"{len(paths)} sources, {len(expected)} variants, {total} hidden blocks, {stale} updates")
    return int(args.check and bool(stale))


if __name__ == "__main__":
    raise SystemExit(main())
