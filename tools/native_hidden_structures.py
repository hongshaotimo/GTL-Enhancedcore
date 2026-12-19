"""Reproduce seven upstream-only audits and exact reviewed runtime cell exemptions.

Run ``python tools/native_hidden_structures.py --write`` to refresh reviewed
fixtures/audit, or ``--check`` to compare local JAR extraction and certified
opacity with the saved audit. Original geometry is retained as test fixtures;
production Java applies only explicit listed positions. Depends on javap,
numpy, scipy and Pillow.
"""
from __future__ import annotations

import argparse
from collections import Counter
import gzip
import json
from pathlib import Path
import re
import struct
import subprocess
import zipfile

import numpy as np

from hidden_structure_geometry import hidden_mask
from hollow_structures import Assets, DEFAULT_ASSETS, ROOT, STRUCTURES, digest, payload_for

FIXTURES = ROOT / "src/test/resources/native-hidden-structures"
REPORT = FIXTURES / "native.json"
CORE = ROOT / "libs/gtlcore-1.2.3.2-fix4.jar"
ADD = ROOT / "libs/gtladditions-3.3.1Custom.jar"


def string_constants(data):
    count = struct.unpack_from(">H", data, 8)[0]
    cursor, index, pool = 10, 1, {}
    while index < count:
        tag = data[cursor]
        cursor += 1
        if tag == 1:
            length = struct.unpack_from(">H", data, cursor)[0]
            cursor += 2
            pool[index] = data[cursor:cursor + length].decode("utf8")
            cursor += length
        elif tag in (7, 8, 16, 19, 20):
            pool[index] = (tag, struct.unpack_from(">H", data, cursor)[0])
            cursor += 2
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            cursor += 4
        elif tag in (5, 6):
            cursor += 8
            index += 1
        elif tag == 15:
            cursor += 3
        else:
            raise ValueError(f"Unknown class constant tag {tag}")
        index += 1
    return {i: pool[value[1]] for i, value in pool.items()
            if isinstance(value, tuple) and value[0] == 8}


def static_grid(jar, class_name, field):
    entry = class_name.replace(".", "/") + ".class"
    with zipfile.ZipFile(jar) as archive:
        data = archive.read(entry)
    constants = string_constants(data)
    listing = subprocess.run(["javap", "-p", "-c", "-classpath", str(jar), class_name],
                             check=True, capture_output=True, encoding="utf8").stdout
    end = listing.index("// Field " + field + ":")
    current = listing.rfind("putstatic", 0, end)
    start = listing.rfind("putstatic", 0, current)
    aisles, rows = [], []
    for line in listing[start:current].splitlines():
        match = re.search(r"ldc(?:_w)?\s+#(\d+)", line)
        if match and int(match[1]) in constants:
            rows.append(constants[int(match[1])])
        if "FactoryBlockPattern.aisle:" in line:
            aisles.append(rows)
            rows = []
    assert not rows and aisles and len(set(map(len, aisles))) == 1
    assert len(set(map(len, sum(aisles, [])))) == 1
    grid = np.array([list(map(ord, row)) for aisle in aisles for row in aisle], dtype=np.uint8)
    return grid.reshape(len(aisles), len(aisles[0]), len(aisles[0][0])), digest(data)


def binary_grid(entry, expected_id):
    with zipfile.ZipFile(ADD) as archive:
        data = archive.read(entry)
    assert data[:8] == b"GTLASB3\1"
    cursor = 8
    length = struct.unpack_from(">H", data, cursor)[0]
    cursor += 2
    assert data[cursor:cursor + length].decode() == expected_id
    cursor += length
    order = data[cursor]
    cursor += 1
    n0, n1, n2, row_count = struct.unpack_from(">4H", data, cursor)
    cursor += 8
    rows = [data[cursor + i * n2:cursor + (i + 1) * n2] for i in range(row_count)]
    cursor += row_count * n2
    byte_count = n0 * n1 * (1 if row_count <= 256 else 2)
    indexes = np.frombuffer(data[cursor:cursor + byte_count],
                            dtype=np.uint8 if row_count <= 256 else ">u2").reshape(n0, n1)
    cursor += byte_count
    assert cursor == len(data)
    compressed = np.array([list(rows[i]) for i in indexes.flat], dtype=np.uint8).reshape(n0, n1, n2)
    orders = [(0, 1, 2), (0, 2, 1), (1, 0, 2), (1, 2, 0), (2, 0, 1), (2, 1, 0)]
    return compressed.transpose(tuple(orders[order].index(i) for i in range(3))), digest(data)


def extract():
    base = "org.gtlcore.gtlcore.common.data.machines.structure."
    return {
        "huge_incubator": static_grid(CORE, base + "AdditionalMultiBlockMachineStructure", "HUGE_INCUBATOR"),
        "gravitation_shockburst": static_grid(CORE, base + "MultiBlockMachineBStructure", "GRAVITATION_SHOCKBURST"),
        "inferno_cleft_smelting_vault": binary_grid(
            "assets/gtladditions/structures/multiblock/inferno_cleft_smelting_vault.bin",
            "inferno_cleft_smelting_vault"),
        "nexus_satellite_factory": binary_grid(
            "assets/gtladditions/structures/multiblock/light_hunter_space_station_module.bin",
            "light_hunter_space_station_module"),
    }


def generate(args):
    bindings = json.loads((FIXTURES / "bindings.json").read_text(encoding="utf8"))
    extracted = extract()
    assets = Assets(args.kubejs)
    outputs, report = {}, {"schema": 1, "algorithm": "exterior-26-once; fixed-native-cell-exemptions",
                           "productionGeometryChanged": True, "machines": {}}
    for name, spec in bindings["structures"].items():
        grid, source_hash = extracted[name]
        symbols = spec["symbols"]
        assert set(map(chr, np.unique(grid))) == set(symbols), f"Incomplete native blockmap: {name}"
        opaque = [ord(c) for c, rule in symbols.items()
                  if rule["mode"] == "fixed" and assets.opaque(rule.get("block"))]
        hidden = hidden_mask(grid, opaque) & (grid != 32)
        allowed = hidden & np.isin(grid, list(map(ord, spec["removableSymbols"])))
        removed = allowed if name == "nexus_satellite_factory" else np.zeros_like(hidden)
        if name == "nexus_satellite_factory":
            assert int(removed.sum()) == 3, "Upstream module geometry changed; review it again"
        original = payload_for(grid)
        outputs[FIXTURES / (name + ".pattern.gz")] = gzip.compress(original, mtime=0)
        entry = {"size": list(reversed(grid.shape)), "sourceArtifactSha256": source_hash,
                 "sourcePatternSha256": digest(original), "fixture": name + ".pattern.gz",
                 "opaqueSymbols": "".join(chr(c) for c in sorted(opaque)),
                 "nonSpace": int((grid != 32).sum()), "certifiedHidden": int(hidden.sum()),
                 "eligibleHidden": int(allowed.sum()), "removed": int(removed.sum()),
                 "candidateSymbols": dict(sorted(Counter(map(chr, grid[hidden])).items())),
                 "candidatePositionsXYZ": [[int(v) for v in p[::-1]] for p in np.argwhere(hidden)],
                 "cells": [{"position": [int(v) for v in p[::-1]],
                            "symbol": chr(grid[tuple(p)]),
                            "expectedBlocks": [symbols[chr(grid[tuple(p)])]["block"]]}
                           for p in np.argwhere(removed)],
                 "reason": spec["retentionReason"]}
        for machine in spec["machines"]:
            report["machines"][machine] = entry
            print(f"{machine}: certifiedHidden={entry['certifiedHidden']}, removed={entry['removed']}")
    report["opacity"] = dict(sorted(assets.evidence.items()))
    report["assetHashes"] = dict(sorted(assets.used.items()))
    report["bindingsSha256"] = digest((FIXTURES / "bindings.json").read_bytes())
    outputs[REPORT] = (json.dumps(report, ensure_ascii=False, indent=2) + "\n").encode("utf8")
    for path, payload in outputs.items():
        if args.write:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
        else:
            assert path.read_bytes() == payload, f"Stale native audit: {path}"
    print("PASS: 7 upstream native structures audited; four modules exempt three fixed cells each")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kubejs", type=Path, default=DEFAULT_ASSETS)
    choice = parser.add_mutually_exclusive_group(required=True)
    choice.add_argument("--write", action="store_true")
    choice.add_argument("--check", action="store_true")
    generate(parser.parse_args())
