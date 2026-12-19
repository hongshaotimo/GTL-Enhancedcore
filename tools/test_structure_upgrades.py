"""Reproduce imported resources and reject malformed markers, states and rules."""
import copy
import gzip
import json
import unittest

from import_structure_upgrades import ROOT, OUT, FIXTURES, CASINGS, SEPTEMBER27_CASINGS, convert, inspect


class StructureUpgradeTest(unittest.TestCase):
    def test_september27_import(self):
        fixtures = FIXTURES.with_name("gtl-structure-upgrades-20260927")
        manifest = json.loads((OUT / "upgrades_20260927.json").read_text())
        original = json.loads((fixtures / "original-bindings.json").read_text())
        self.assertEqual(set(manifest), set(SEPTEMBER27_CASINGS))
        for name in SEPTEMBER27_CASINGS:
            with self.subTest(name=name):
                source = json.loads((ROOT / "_audit/upgrade-20260927/snapshots" / f"{name}.json").read_text())
                payload, spec = convert(name, source, original[name])
                self.assertEqual(spec, manifest[name])
                self.assertEqual(payload, gzip.decompress((OUT / f"{name}.pattern.gz").read_bytes()))
                if name in {"mage_assembler", "super_blast_smelter"}:
                    self.assertEqual(spec["bindings"]["#"]["requiredParts"][0]["count"],
                                     1 if name == "mage_assembler" else 5)
                if name == "component_assembly_line":
                    self.assertEqual(len(spec["bindings"]["#"]["additionalSources"]), 4)

    def test_exact_import(self):
        manifest = json.loads((OUT / "upgrades.json").read_text())
        original = json.loads((FIXTURES / "original-bindings.json").read_text())
        self.assertEqual(set(manifest), set(CASINGS))
        for name in CASINGS:
            with self.subTest(name=name):
                source = json.loads((ROOT / "_audit/structure-upgrade-20260926/snapshots" / f"{name}.json").read_text())
                payload, spec = convert(name, source, original[name])
                self.assertEqual(spec, manifest[name])
                self.assertEqual(payload, gzip.decompress((OUT / f"{name}.pattern.gz").read_bytes()))

    def test_reject_mutations(self):
        name = "mega_fluid_heater"
        source = json.loads((ROOT / "_audit/structure-upgrade-20260926/snapshots" / f"{name}.json").read_text())
        original = json.loads((FIXTURES / "original-bindings.json").read_text())[name]
        for marker in ("minecraft:diamond_block", "minecraft:diamond_ore"):
            bad = copy.deepcopy(source)
            at = bad["blockData"].index(bad["palette"][marker])
            bad["blockData"][at] = bad["palette"]["minecraft:air"]
            with self.assertRaises(ValueError):
                inspect(bad)
        bad = copy.deepcopy(source)
        bad["palette"]["minecraft:oak_stairs[facing=north]"] = 999
        with self.assertRaises(ValueError):
            inspect(bad)
        bad = copy.deepcopy(original)
        bad["predicates"] = [p for p in bad["predicates"] if len(p["simple"]) <= 1]
        with self.assertRaises(ValueError):
            convert(name, source, bad)


if __name__ == "__main__":
    unittest.main()
