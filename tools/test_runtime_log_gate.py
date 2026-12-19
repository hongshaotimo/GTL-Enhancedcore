"""Regression for late lifecycle exceptions after an audit helper has already written PASS."""
import tempfile
import unittest
from pathlib import Path
from frame_pacing_client import runtime_failure_signals


class RuntimeLogGateTest(unittest.TestCase):
    def signals(self, text):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'client.log'
            path.write_text(text, encoding='utf-8')
            return runtime_failure_signals(path)

    def test_pass_before_unload_exception_still_fails(self):
        signals = self.signals('Helper status PASS\n[Server thread/ERROR] Exception caught during firing event: bad cast\n'
                               'java.lang.ClassCastException: ChunkEvent$Unload cannot be cast to LevelEvent$Unload\n')
        self.assertEqual([2, 3], [item['line'] for item in signals])

    def test_client_task_and_server_shutdown_errors_fail(self):
        signals = self.signals('[Render thread/ERROR] Error executing task on Client\n'
                               '[Server thread/ERROR] Encountered an unexpected exception\n')
        self.assertEqual(2, len(signals))

    def test_normal_startup_warnings_and_clean_exit_pass(self):
        self.assertEqual([], self.signals('[WARN] Missing optional resource\n'
                                          'Helper status PASS\nAll dimensions are saved\nStopping worker threads\n'))


if __name__ == '__main__':
    unittest.main()
