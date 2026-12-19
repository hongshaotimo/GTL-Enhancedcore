"""Geometry/parser checks for the generated personal-world campus catalog."""
import itertools
import json
import struct
import unittest

import generate_planned_campus_catalog as generator


class CampusCatalogTest(unittest.TestCase):
    def test_every_reservation_satisfies_java_layout_input_contract(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        required = {"id", "stage", "size", "groundOffset", "frontFacing", "placementTier", "copies",
                    "patternResource", "theme", "planningTier", "allocation"}
        themes = {"assembly", "metallurgy", "chemistry", "energy", "computation", "biology", "cosmic", "logistics"}
        ids = set()
        for row in data["reservations"]:
            with self.subTest(machine=row.get("id")):
                self.assertLessEqual(required, row.keys())
                for key in ("id", "stage", "frontFacing", "patternResource", "theme", "allocation"):
                    self.assertIs(type(row[key]), str, key)
                    self.assertTrue(row[key], key)
                self.assertNotIn(row["id"], ids)
                ids.add(row["id"])
                self.assertIn(row["stage"], {"early", "mid", "late"})
                self.assertIn(row["theme"], themes)
                self.assertEqual("dedicated", row["allocation"])
                self.assertEqual("north", row["frontFacing"])
                for key in ("size", "groundOffset"):
                    self.assertIs(type(row[key]), list, key)
                    self.assertEqual(3, len(row[key]), key)
                    self.assertTrue(all(type(value) is int for value in row[key]), key)
                for size, anchor in zip(row["size"], row["groundOffset"]):
                    self.assertGreaterEqual(size, 1)
                    self.assertGreaterEqual(anchor, 0)
                    self.assertLess(anchor, size)
                for key, minimum, maximum in (("placementTier", 0, 14), ("planningTier", 0, 14), ("copies", 1, 16)):
                    self.assertIs(type(row[key]), int, key)
                    self.assertGreaterEqual(row[key], minimum, key)
                    self.assertLessEqual(row[key], maximum, key)
                if "displayNameKey" in row:
                    self.assertIs(type(row["displayNameKey"]), str)
                    self.assertTrue(row["displayNameKey"])

    def test_raw_definitions_remain_identical_to_frozen_catalog(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        frozen = json.loads(generator.OUTPUT.with_name("planned_campus_machines_v3.json").read_text(encoding="utf-8"))
        self.assertEqual(frozen["machines"], data["machines"])
        self.assertEqual(frozen["runtimeCoverage"], data["runtimeCoverage"])
        self.assertEqual(frozen["planningPolicy"], data["planningPolicy"])

    def test_requested_early_capacity_has_independent_plots_and_real_voltage(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        raw = {row["id"]: row for row in data["machines"]}
        reserved = {row["id"]: row for row in data["reservations"]}
        expected = {"gtceu:bronze_large_boiler": 4, "gtl_enhancedcore:industrial_steam_platform": 15,
                    "gtceu:electric_blast_furnace": 12, "gtceu:large_greenhouse": 6,
                    "gtl_enhancedcore:basic_ore_processing_plant": 10}
        for machine_id, count in expected.items():
            row = reserved[machine_id]
            self.assertEqual(count, row["copies"], machine_id)
            self.assertEqual("dedicated", row["allocation"], machine_id)
            self.assertEqual("early", row["stage"], machine_id)
            self.assertEqual(raw[machine_id]["planningTier"], row["planningTier"], machine_id)
            self.assertEqual(min(raw[machine_id]["planningTier"], 3), row["placementTier"], machine_id)
            self.assertNotIn(machine_id, data["effectiveSharedIds"])
        self.assertEqual(5, reserved["gtceu:large_greenhouse"]["planningTier"])
        self.assertEqual(3, reserved["gtceu:large_greenhouse"]["placementTier"])

    def test_upgrade_families_share_one_maximum_envelope(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        raw = {row["id"]: row for row in data["machines"]}
        reserved = {row["id"]: row for row in data["reservations"]}
        expected = {"gtceu:assembly_line": (["gtceu:assembly_line", "gtceu:advanced_assembly_line"], [65, 4, 3]),
                    "gtceu:nano_forge_1": (["gtceu:nano_forge_1", "gtceu:nano_forge_2", "gtceu:nano_forge_3"], [29, 38, 13])}
        for machine_id, (members, size) in expected.items():
            row = reserved[machine_id]
            self.assertEqual(1, row["copies"], machine_id)
            self.assertEqual(members, row["memberIds"], machine_id)
            self.assertEqual(size, row["size"], machine_id)
            self.assertEqual(raw[row["boundsMemberId"]]["groundOffset"], row["groundOffset"])
            for member in members:
                self.assertEqual(raw[member]["size"], row["memberSizes"][member])
                self.assertEqual(raw[member]["groundOffset"], row["memberGroundOffsets"][member])
                if member != machine_id:
                    self.assertNotIn(member, reserved)
                self.assertNotIn(member, data["effectiveSharedIds"])

    def test_reservation_and_shared_sets_partition_effective_machines(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        raw = {row["id"]: row for row in data["machines"]}
        reserved = {row["id"]: row for row in data["reservations"]}
        shared = set(data["effectiveSharedIds"])
        modules = set(data["reservationPolicy"]["excludedModuleIds"])
        retained = set(data["reservationPolicy"]["retainedMachineIds"])
        self.assertEqual(16, len(modules))
        covered = {member for row in reserved.values() for member in row.get("memberIds", [row["id"]])}
        self.assertFalse(shared & covered)
        self.assertFalse(modules & covered)
        self.assertFalse(modules & shared)
        self.assertEqual(retained - modules, covered | shared)
        self.assertEqual(raw.keys() - retained, set(data["reservationPolicy"]["excludedBySelectionIds"]))
        self.assertEqual(len(reserved), data["reservationPolicy"]["dedicatedDefinitions"])
        self.assertEqual(sum(row["copies"] for row in reserved.values()), data["reservationPolicy"]["dedicatedPlots"])
        self.assertEqual(len(shared), data["reservationPolicy"]["sharedDefinitions"])
        self.assertEqual(sorted((row["placementTier"], row["id"]) for row in reserved.values()),
                         [(row["placementTier"], row["id"]) for row in data["reservations"]])

    def test_current_layout_strictly_matches_user_selection_and_never_reserves_modules(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        policy = json.loads(generator.RESERVATIONS_FIXTURE.read_text(encoding="utf-8"))
        selected = set(policy["retainedMachineIds"])
        modules = set(policy["moduleIds"])
        self.assertEqual(218, len(selected))
        self.assertEqual(14, len(selected & modules))
        self.assertEqual(204, data["reservationPolicy"]["retainedNonModuleDefinitions"])
        expected = {"gtceu:simulation_machine", "gtladditions:atomic_transmutation_core"}
        self.assertTrue(expected <= selected)
        for row in data["reservations"]:
            self.assertIn(row["id"], selected)
            self.assertNotIn(row["id"], modules)
            self.assertLessEqual(set(row.get("memberIds", [row["id"]])), selected)
        self.assertLessEqual(set(data["effectiveSharedIds"]), selected - modules)

    def test_full_module_bounds_preserve_host_and_include_every_installed_module(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        raw = {row["id"]: row for row in data["machines"]}
        expected = {"gtceu:space_elevator": ([35, 43, 35], [17, 3, 14]),
                    "gtladditions:space_elevator_mkii": ([89, 91, 89], [44, 5, 41]),
                    "gtladditions:forge_of_the_antichrist": ([127, 29, 187], [63, 14, 1]),
                    "gtladditions:recursive_reverse_array": ([67, 15, 67], [33, 14, 33]),
                    "gtceu:molecular_assembler_matrix": ([49, 41, 49], [24, 20, 24]),
                    "gtladditions:biosphere_iii": ([76, 29, 72], [35, 2, 47])}
        self.assertEqual(expected.keys(), {row["id"] for row in data["reservations"] if "fullModuleEvidence" in row})
        for row in data["reservations"]:
            if "fullModuleEvidence" not in row:
                continue
            self.assertEqual(expected[row["id"]], (row["size"], row["groundOffset"]))
            evidence = row["fullModuleEvidence"]
            minimum, maximum = evidence["boundsMinFromController"], evidence["boundsMaxFromController"]
            self.assertEqual([maximum[axis] - minimum[axis] + 1 for axis in range(3)], row["size"])
            self.assertEqual([-value for value in minimum], row["groundOffset"])
            self.assertEqual(raw[row["id"]]["size"], row["hostSize"])
            self.assertEqual(raw[row["id"]]["groundOffset"], row["hostGroundOffset"])
            for axis in range(3):
                self.assertLessEqual(minimum[axis], -row["hostGroundOffset"][axis])
                self.assertGreaterEqual(maximum[axis], row["hostSize"][axis] - 1 - row["hostGroundOffset"][axis])
            for installed in evidence["placements"]:
                source = raw[installed["id"]]
                center = installed["controllerOffset"]
                size = installed.get("size", source["size"])
                ground = installed.get("groundOffset", source["groundOffset"])
                for axis in range(3):
                    self.assertLessEqual(minimum[axis], center[axis] - ground[axis])
                    self.assertGreaterEqual(maximum[axis], center[axis] + size[axis] - 1 - ground[axis])

    def test_binary_axis_orders_preserve_asymmetric_anchor(self):
        # Source [aisle,row,column] = [7,5,3], anchor [6,1,2].
        dimensions = [7, 5, 3]
        anchor = [6, 1, 2]
        for order_index, order in enumerate(itertools.permutations(range(3))):
            encoded = [dimensions[index] for index in order]
            encoded_anchor = [anchor[index] for index in order]
            a, r, w = encoded
            rows = [" " * w, " " * encoded_anchor[2] + "~" + " " * (w-encoded_anchor[2]-1)]
            indices = bytearray(a*r)
            indices[encoded_anchor[0]*r+encoded_anchor[1]] = 1
            raw = (b"GTLASB3\x01\x00\x04test" + bytes([order_index])
                   + struct.pack(">HHHH", a, r, w, 2)
                   + "".join(rows).encode("ascii") + indices)
            size, controller = generator.add_binary(raw, "~")
            self.assertEqual(size, dimensions[::-1], order_index)
            self.assertEqual(controller, anchor[::-1], order_index)

    def test_legacy_binary_uses_unsigned_short_indices(self):
        raw = b"GTLASB2\x01\x00\x04test" + struct.pack(">HHHH", 1, 1, 3, 1) + b" ~ " + b"\x00\x00"
        self.assertEqual(generator.add_binary(raw, "~"), ([3, 1, 1], [1, 0, 0]))

    def test_catalog_preserves_every_definition_and_north_transform(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        ids = [machine["id"] for machine in data["machines"]]
        self.assertEqual(len(ids), len(set(ids)))
        self.assertEqual({"gtl_enhancedcore:" + key for key in generator.OWN},
                         {key for key in ids if key.startswith("gtl_enhancedcore:")})
        self.assertEqual(40, sum(key.startswith("gtladditions:") for key in ids))
        for machine in data["machines"]:
            size, controller = machine["size"], machine["controller"]
            self.assertTrue(all(0 <= controller[i] < size[i] for i in range(3)), machine["id"])
            self.assertEqual([size[0]-1-controller[0], controller[1], size[2]-1-controller[2]],
                             machine["groundOffset"], machine["id"])
            self.assertEqual("north", machine["frontFacing"])
            self.assertEqual([0, 0, -1], machine["controllerForward"])
            self.assertNotIn("light_hunter", machine["id"])
            self.assertNotIn("nexus_satellite_factory", machine["id"])

    def test_every_live_runtime_multiblock_has_material_evidence_and_capacity(self):
        fixture = generator.runtime_inventory()
        catalog = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        sources = {row["id"]: row for row in fixture["machines"] if not generator.retired_machine(row["id"])}
        actual = {row["id"]: row for row in catalog["machines"]}
        self.assertEqual(sources.keys(), actual.keys())
        themes = {"assembly", "metallurgy", "chemistry", "energy", "computation", "biology", "cosmic", "logistics"}
        for machine_id, row in actual.items():
            self.assertEqual(sources[machine_id]["size"], row["size"], machine_id)
            self.assertEqual(sources[machine_id]["groundOffset"], row["groundOffset"], machine_id)
            self.assertEqual(sources[machine_id]["materials"], row["themeEvidence"]["materials"], machine_id)
            self.assertIn(row["theme"], themes)
            self.assertGreaterEqual(row["copies"], 1)
        for machine_id in ("gtceu:large_chemical_plant", "gtladditions:dimensionally_transcendent_chemical_plant",
                           "gtceu:chemical_distort"):
            self.assertGreaterEqual(actual[machine_id]["copies"], 4)

    def test_small_machines_share_a_free_floor_without_individual_plots(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        self.assertEqual(282, len(data["machines"]))
        for row in data["machines"]:
            w, h, d = row["size"]
            expected = "shared" if max(w, d) <= 5 and h <= 7 else "dedicated"
            self.assertEqual(expected, row["allocation"], row["id"])
        # All three axes matter; a narrow tower or long train needs its own plot.
        self.assertEqual("shared", generator.campus_allocation([5, 7, 5]))
        for size in ([6, 7, 5], [5, 8, 5], [5, 7, 6]):
            self.assertEqual("dedicated", generator.campus_allocation(size))
        by_id = {row["id"]: row for row in data["machines"]}
        self.assertEqual("shared", by_id["gtceu:electric_blast_furnace"]["allocation"])
        self.assertEqual(4, by_id["gtceu:electric_blast_furnace"]["copies"])

    def test_planning_tiers_are_explicit_reviewable_and_sorted(self):
        data = json.loads(generator.OUTPUT.read_text(encoding="utf-8"))
        rows = data["machines"]
        evidence = generator.progression_inventory({row["id"] for row in rows})
        self.assertEqual(sorted((row["planningTier"], row["id"]) for row in rows),
                         [(row["planningTier"], row["id"]) for row in rows])
        for row in rows:
            self.assertEqual(evidence["machines"][row["id"]]["planningTier"], row["planningTier"])
            self.assertEqual(evidence["machines"][row["id"]]["tierEvidence"], row["tierEvidence"])
            self.assertEqual(generator.planning_stage(row["planningTier"]), row["stage"])
            if row["allocation"] == "dedicated" and row["planningTier"] <= 3:
                self.assertGreaterEqual(row["copies"], 2, row["id"])
        by_id = {row["id"]: row for row in rows}
        for row in rows:
            for prerequisite in row["tierEvidence"].get("controllerPrerequisites", []):
                self.assertGreaterEqual(row["planningTier"], by_id[prerequisite]["planningTier"],
                                        (row["id"], prerequisite))
        self.assertEqual(9, by_id["gtceu:large_chemical_plant"]["planningTier"])
        self.assertEqual(8, by_id["gtceu:chemical_distort"]["planningTier"])
        self.assertEqual(14, by_id["gtladditions:fuxi_bagua_heaven_forging_furnace"]["planningTier"])
        # Its own construction runs at UIV, but consumes the UXV mass fabricator.
        self.assertEqual(12, by_id["gtceu:a_mass_fabricator"]["planningTier"])
        self.assertEqual(11, by_id["gtceu:a_mass_fabricator"]["tierEvidence"]["directTier"])
        self.assertEqual("unavailable", by_id["gtladditions:atomic_transmutation_core"]["tierEvidence"]["status"])
        self.assertEqual("dependency-discontinued-controller", by_id["gtladditions:atomic_transmutation_core"]["tierEvidence"]["kind"])
        self.assertTrue(any(row["tierEvidence"]["status"] == "component-floor" for row in rows))

    def test_all_runtime_axes_and_maximum_repetitions_project_exactly(self):
        axes = {"LEFT": (0, -1), "RIGHT": (0, 1), "UP": (1, 1), "DOWN": (1, -1),
                "FRONT": (2, -1), "BACK": (2, 1)}
        for source in generator.runtime_inventory()["machines"]:
            dimensions = [*source["gridSize"][:2], sum(row[1] for row in source["repeats"])]
            source_center = [*source["centerOffset"][:2], source["centerOffset"][4]]
            size, controller = [0, 0, 0], [0, 0, 0]
            for direction, dimension, point in zip(source["axes"], dimensions, source_center):
                target, sign = axes[direction]
                size[target] = dimension
                controller[target] = point if sign == 1 else dimension - 1 - point
            self.assertEqual(source["size"], size, source["id"])
            self.assertEqual(source["groundOffset"], controller, source["id"])


if __name__ == "__main__":
    unittest.main()
