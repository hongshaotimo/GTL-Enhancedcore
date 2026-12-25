"""Offline geometry and synthetic audit-input regression checks."""
import copy
from pathlib import Path
import unittest
from unittest.mock import patch

import measure
import measure_crosscheck
import measure_subspace


class MeasurementTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.baseline, cls.evidence = measure.measure()

    def setUp(self):
        self.mock_path = Path('synthetic') / 'survey.json'
        self.data = copy.deepcopy(self.baseline)
        self.checks = dict(status='PASS', failures={}, machines=len(self.data))
        self.reader = measure.read

    def reader_for_test(self, path):
        if path == self.mock_path:
            return self.data
        if path == self.mock_path.with_name('survey-checks.json'):
            return self.checks
        return self.reader(path)

    def validate(self):
        with patch.object(measure, 'read', self.reader_for_test):
            return measure.runtime_survey(self.mock_path, self.baseline)

    def test_geometry(self):
        survey = self.baseline
        self.assertEqual([-64, -1, 0, 64, 67, 132], survey[measure.ORE]['tiers']['5'])
        self.assertEqual([-40, -68, -7, 40, 68, 69],
                         survey['gtl_enhancedcore:nano_forge_series']['tiers']['4'])
        self.assertEqual([-4, -1, 0, 4, 204, 6], survey['gtceu:neutron_activator']['bounds'])
        self.assertNotIn('fallback', survey['gtceu:electric_implosion_compressor'])
        self.assertEqual(4, len(self.evidence['gtladditions:space_elevator_mkii']['aligned']))
        self.assertEqual(12, self.evidence[measure.THRONE]['linkOverlaps'])
        self.assertEqual(0, self.evidence[measure.THRONE]['solidOverlaps'])
        self.assertEqual([-7, 0, 0, 7, 16, 14], self.evidence[measure.THRONE]['moduleEnvelope'])

    def test_runtime_precedence_and_union(self):
        # Simulate a changed external structure, a reduced source replacement,
        # and an enlarged runtime visual projection. No real mod is loaded.
        external = 'gtladditions:heart_of_the_cosmos'
        self.data[external]['bounds'] = [-117, -3, -10, 82, 230, 220]
        self.data[measure.ORE]['bounds'] = [-1, -1, 0, 1, 1, 1]
        self.data[measure.ORE]['model'][3] = 69
        self.data[measure.ORE]['tiers']['3'][3] = 27
        vertical = 'gtladditions:taixu_turbid_array'
        self.data[vertical]['modelFacing'] = ['down', 'north']
        with patch.object(measure, 'read', self.reader_for_test):
            result = measure.load_survey(self.mock_path)
        self.assertEqual(-117, result[external]['bounds'][0])
        self.assertEqual(64, result[measure.ORE]['bounds'][3])
        self.assertEqual(69, result[measure.ORE]['model'][3])
        self.assertEqual(27, result[measure.ORE]['tiers']['3'][3])
        self.assertEqual(self.baseline[vertical]['model'], result[vertical]['model'])

    def test_subspace_replaces_light_hunter(self):
        self.assertEqual(300, len(self.data))
        self.assertNotIn('gtladditions:light_hunter_space_station', self.data)
        self.assertEqual(12, len(self.data[measure_subspace.HUB]['modules']))
        nexus = self.data[measure_subspace.NEXUS]
        self.assertEqual([-134, -22, -34, 177, 268, 286], nexus['bounds'])
        self.assertEqual([-152, -22, -34, 195, 268, 286], nexus['model'])
        self.assertEqual(144, len(nexus['modules']))
        self.assertEqual([-1, 0, 247], nexus['modules'][0]['controller'])
        self.assertEqual('south', nexus['modules'][0]['front'])
        for tier in measure_subspace.SATELLITES:
            self.assertEqual([0, -4, 0, 0, 2, 2], self.data[tier]['bounds'])
            self.assertEqual(36, sum(s['id'] == tier for s in nexus['modules']))

    def test_subspace_misplaced_runtime_socket(self):
        self.data[measure_subspace.NEXUS]['modules'][0]['front'] = 'north'
        with self.assertRaisesRegex(ValueError, 'runtime connectors'):
            self.validate()

    def test_subspace_rejects_wrong_variant_shape(self):
        machines = measure_subspace.load()
        machines[measure_subspace.SATELLITES[-1]]['bounds'][5] += 1
        with self.assertRaisesRegex(ValueError, 'Incompatible satellite'):
            measure_subspace.validate(machines)

    def test_failed_checks(self):
        for field, value in [('status', 'FAIL'), ('failures', {'mod:id': 'bad grid'}), ('machines', 1)]:
            with self.subTest(field=field), patch.dict(self.checks, {field: value}):
                with self.assertRaisesRegex(ValueError, 'Incomplete'):
                    self.validate()

    def test_registry_changes(self):
        self.data['other:new_multiblock'] = self.data.pop('gtladditions:arcanic_armillary')
        with self.assertRaisesRegex(ValueError, 'other:new_multiblock.*gtladditions:arcanic_armillary'):
            self.validate()

    def test_mixed_export_only_compares(self):
        evidence = copy.deepcopy(self.evidence)
        measure.audit(self.baseline, evidence, None)
        self.data['other:new'] = self.data.pop(measure.ORE)
        self.data[measure_subspace.NEXUS].pop('model')
        result = measure.comparison(self.baseline, evidence, self.data)
        self.assertEqual([measure.ORE], result['all']['absent'])
        self.assertEqual(['other:new'], result['runtimeOnly'])
        self.assertEqual(156, result['matchingSubspaceSeats'])
        self.assertEqual({'model': [measure_subspace.NEXUS]}, result['subspace']['differing'])
        self.assertEqual({}, result['crossChecked']['differing'])
        self.assertEqual(114, result['crossChecked']['matched'])
        with self.assertRaisesRegex(ValueError, 'New IDs requiring allocation'):
            self.validate()

    def test_missing_level(self):
        del self.data['gtladditions:heart_of_the_cosmos']['tiers']['3']
        with self.assertRaisesRegex(ValueError, 'incomplete upgrade tiers'):
            self.validate()

    def test_cross_checked_evidence(self):
        evidence = copy.deepcopy(self.evidence)
        summary = measure.audit(self.baseline, evidence, None)
        self.assertEqual(114, summary['crossCheckedStructures'])
        self.assertEqual(0, summary['historicalStructures'])
        label = measure_crosscheck.SOURCE
        self.assertEqual(label, evidence['gtladditions:heart_of_the_cosmos']['tierSource'])
        self.assertEqual(label, evidence['gtladditions:recursive_reverse_array']['seatSource'])
        self.assertEqual('grid', evidence[measure.ORE]['structureSource'])
        self.assertEqual('subspace-grid', evidence[measure_subspace.NEXUS]['structureSource'])
        self.data['gtladditions:exotic_chemical_complex']['tiers']['3'][0] -= 1
        with self.assertRaisesRegex(ValueError, 'reference client differs'):
            measure.audit(self.data, evidence, None)

    def test_reference_hash_covers_geometry(self):
        records = measure_crosscheck.load()
        records['gtceu:advanced_multi_smelter']['bounds'][0] -= 1
        with self.assertRaisesRegex(ValueError, 'measurements have changed'):
            measure_crosscheck.verify(records)

    def test_duplicate_seat(self):
        modules = self.data[measure.measure_subspace.NEXUS]['modules']
        modules[1]['controller'] = modules[0]['controller']
        with self.assertRaisesRegex(ValueError, 'duplicate module'):
            self.validate()

    def test_missing_module(self):
        self.data['gtladditions:recursive_reverse_array']['modules'].pop()
        with self.assertRaisesRegex(ValueError, 'expected 4 module seats'):
            self.validate()

    def test_missing_controller(self):
        self.data[measure.ORE]['bounds'][2] = 1
        with self.assertRaisesRegex(ValueError, 'invalid controller-relative box'):
            self.validate()


if __name__ == '__main__':
    unittest.main()
