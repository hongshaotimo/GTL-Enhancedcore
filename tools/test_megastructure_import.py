"""Independent geometry and marker checks against the parsed source schematics."""
import copy
import gzip
import hashlib
import json
from pathlib import Path
import unittest

from import_megastructures import FIXTURES, OUT, ROOT, import_structure, pattern_position


class MegastructureImportTest(unittest.TestCase):
    def test_axis_rotation_is_bijective_and_outward(self):
        size = (7, 5, 9)
        for normal in [(0, 0, -1), (0, 0, 1), (-1, 0, 0), (1, 0, 0)]:
            points = {pattern_position((x, y, z), size, normal)
                      for x in range(size[0]) for y in range(size[1]) for z in range(size[2])}
            self.assertEqual(len(points), 7 * 5 * 9)
            center = (3, 2, 4)
            a = pattern_position(center, size, normal)
            b = pattern_position(tuple(c + n for c, n in zip(center, normal)), size, normal)
            self.assertEqual(b, (a[0], a[1], a[2] + 1))

    def test_exact_sources_and_body_predicates(self):
        original = json.loads((FIXTURES / "original/bindings.json").read_text())
        manifest = json.loads((OUT / "manifest.json").read_text())
        metadata = {m["machine"]: m for path in FIXTURES.glob("*.metadata.json")
                    for m in [json.loads(path.read_text(encoding="utf-8"))]}
        for name, spec in manifest.items():
            with self.subTest(machine=name):
                source = json.loads((ROOT / "_audit/worldedit-schematics" / f"{name}.json").read_text())
                payload, generated = import_structure(name, source, metadata[name], original[name])
                self.assertEqual(generated, spec)
                self.assertEqual(gzip.decompress((OUT / f"{name}.pattern.gz").read_bytes()), payload)
                self.assertEqual(hashlib.sha256((FIXTURES / f"{name}.schem").read_bytes()).hexdigest(),
                                 spec["sourceSha256"])
                self.assertEqual(source["sourceSha256"], spec["sourceSha256"])
                self.assertEqual(spec["diamondOreMarkers"], 24)
                self.assertEqual(spec["counts"]["@"], 1)
                self.assertEqual(spec["counts"]["#"], 24)
                self.assertEqual([s for s, b in spec["bindings"].items() if b["mode"] == "hatch"], ["#"])
                old_hatch = next(b for b in original[name]["predicates"].values() if b["note"].startswith("hatch"))
                body_casing = next(s for s, b in spec["bindings"].items() if b["mode"] == "casing")
                self.assertEqual(spec["bindings"][body_casing]["sample"], old_hatch["sample"])
                self.assertGreater(spec["counts"][body_casing], 1200 if name == "crystalline_infinity"
                                   else 800 if name == "holy_separator" else 600 if name == "mega_distillery" else 0)
                for binding in original[name]["predicates"].values():
                    if binding["note"] in {"heatingCoils", "cleanroomFilters"}:
                        self.assertTrue(any(b.get("sample") == binding["sample"] and b["mode"] == "original"
                                            for b in spec["bindings"].values()))

                for mutation in ("controller", "marker", "normal", "state"):
                    bad = copy.deepcopy(source)
                    if mutation in {"controller", "marker"}:
                        marker = "minecraft:diamond_block" if mutation == "controller" else "minecraft:diamond_ore"
                        position = bad["blockData"].index(bad["palette"][marker])
                        bad["blockData"][position] = bad["palette"]["minecraft:air"]
                    elif mutation == "state":
                        bad["palette"]["minecraft:oak_stairs[facing=east]"] = 999
                    else:
                        bad["width"] += 1
                    with self.assertRaises(ValueError, msg=f"{name}: {mutation} accepted"):
                        import_structure(name, bad, metadata[name], original[name])


if __name__ == "__main__":
    unittest.main()
