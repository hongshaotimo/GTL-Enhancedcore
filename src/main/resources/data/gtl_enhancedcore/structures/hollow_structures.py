#!/usr/bin/env python3
"""Bake hidden interior blocks into .pattern.gz resources using reviewed symbol rules.

Run with no arguments to update the patterns, or with --check to preview changes.
For new patterns, record the confirmed opaque shell symbols, removable symbols and
any minimum retained counts in hidden_structure_rules.json. Unlisted symbols are kept.
Refresh any import manifest counts and hash if its pattern changes.
"""

import argparse
from bisect import bisect_left
from collections import Counter, deque
from functools import cache
import gzip
import json
from pathlib import Path
import re

STRUCTURES = Path(__file__).resolve().parent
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
    parser.add_argument("--check", action="store_true", help="report changes without writing files")
    args = parser.parse_args()
    rules = json.loads((STRUCTURES / "hidden_structure_rules.json").read_text(encoding="utf-8"))
    paths = {path.relative_to(STRUCTURES).as_posix(): path for path in STRUCTURES.rglob("*" + SUFFIX)}
    if unreviewed := paths.keys() - rules.keys():
        parser.error("missing symbol rules for " + ", ".join(sorted(unreviewed)))

    changed = total = 0
    for relative, path in sorted(paths.items()):
        header, size, rows = read_pattern(path)
        rule = rules[relative]
        opaque = set(rule["opaque"].encode("ascii"))
        minimum = rule.get("minimum", {})
        floors = {ord(symbol): minimum.get(symbol, 0) for symbol in rule["removable"]}
        converted, removed = hollow(rows, size, opaque, floors)
        if not removed:
            continue
        count = removed.total()
        print(f"{relative}: {count} hidden blocks")
        if not args.check:
            payload = b"\n".join([header, *converted, b""])
            # Keep the existing file intact until compression and writing have succeeded.
            temp = path.with_suffix(".tmp")
            with temp.open("xb") as output:
                output.write(gzip.compress(payload, mtime=0))
            temp.replace(path)
        changed += 1
        total += count

    print(f"{len(paths)} structures, {changed} changed, {total} hidden blocks")
    return int(args.check and bool(changed))


if __name__ == "__main__":
    raise SystemExit(main())
