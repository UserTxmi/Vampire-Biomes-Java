import json
from pathlib import Path
import tempfile
import unittest

from profiled_cli_runner import run_cli


SCRIPT = Path(__file__).resolve().parents[2] / 'tools/content/batch_metrics.py'
NOT_RECORDED = 'not recorded'


def window(start, end, **evidence):
    return {'start_ms': start, 'end_ms': end, **evidence}


def gameplay(batch, windows, **evidence):
    return {'kind': 'gameplay', 'batch': batch, 'windows': windows, **evidence}


class BatchMetrics(unittest.TestCase):
    def invoke(self, payload, *, real=False):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'scoped-metadata.json'
            original = json.dumps(payload).encode()
            path.write_bytes(original)
            result = run_cli(SCRIPT, str(path), real=real)
            self.assertEqual(list(path.parent.iterdir()), [path])
            self.assertEqual(path.read_bytes(), original)
        return result

    def report(self, *batches, real=False):
        result = self.invoke({'batches': batches}, real=real)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stderr, '')
        return json.loads(result.stdout)

    def test_synthetic_regression_at_supplied_baseline_totals(self):
        # These invented intervals test arithmetic, not historical comparability.
        start = 1_700_000_000_000
        report = self.report(gameplay(26, [window(
            start, start + 9_730_000,
            workers=[[start, start + n] for n in (8_180_569, 4_000_000, 1_844_709)],
            events=[[start + 8_180_569, 'integration'], [start + 8_643_569, None]],
        )], counts={'accepted': 30}), real=True)
        self.assertEqual(report['gameplay_era'], '17-31')
        self.assertEqual(report['gameplay_batches'], [26])
        group = report['gameplay_only']
        self.assertEqual(group['wall_seconds'], 9730)
        self.assertEqual(group['workers'], {
            'records': 3, 'sum_seconds': 14025.278, 'union_seconds': 8180.569,
            'parallel_seconds': 4000, 'peak': 3, 'observed_windows': 1,
        })
        self.assertEqual(group['counts']['accepted'], {'total': 30, 'observed_batches': 1})
        self.assertEqual(group['categories']['seconds']['integration'], 463)
        self.assertEqual(group['categories']['unclassified_wall_seconds'], 9267)
        self.assertEqual(group['categories']['wall_denominator_seconds'], 9730)
        self.assertEqual(report['inclusive_status'], NOT_RECORDED)

    def test_setup_and_gameplay_charge_overlap_once_and_never_bridge_idle(self):
        complexity = {'family': 4, 'behaviors_or_variants': 2, 'dependencies': 1,
                      'shared_integration_points': 0, 'source_ambiguity': 'resolved',
                      'verification_surfaces': ['static', 'server']}
        report = self.report(
            {'kind': 'release_setup', 'windows': [window(0, 2_000,
                events=[[0, 'release_setup'], [2_000, None]])]},
            {'kind': 'tooling_setup', 'windows': [window(86_400_000, 86_404_000,
                events=[[86_400_000, 'tooling_setup'], [86_404_000, None]], workers=[])]},
            gameplay(32, [window(86_403_000, 86_406_000,
                                 events=[[86_403_000, 'implementation'], [86_406_000, None]]),
                          window(86_407_000, 86_408_000)], complexity=complexity),
        )
        self.assertEqual(report['inclusive_status'], 'observed')
        self.assertEqual(report['release_setup']['wall_seconds'], 2)
        self.assertEqual(report['tooling_setup']['wall_seconds'], 4)
        self.assertEqual(report['gameplay_only']['wall_seconds'], 4)
        self.assertEqual(report['inclusive']['wall_seconds'], 9)
        self.assertEqual(report['inclusive']['window_overlap_seconds'], 1)
        categories = report['inclusive']['categories']
        self.assertEqual(categories['seconds']['tooling_setup'], 4)
        self.assertEqual(categories['seconds']['implementation'], 3)
        self.assertEqual(categories['any_category_union_seconds'], 8)
        self.assertEqual(categories['category_overlap_seconds'], 1)
        self.assertEqual(categories['unclassified_wall_seconds'], 1)
        self.assertEqual(report['batches'][2]['complexity'], complexity)
        self.assertEqual(report['batches'][2]['windows'], [
            {'start_ms': 86_403_000, 'end_ms': 86_406_000},
            {'start_ms': 86_407_000, 'end_ms': 86_408_000},
        ])
        self.assertEqual(report['inclusive']['workers']['observed_windows'], 1)
        self.assertEqual(report['inclusive']['workers']['sum_seconds'], 0)

    def test_direct_timing_coverage_and_missing_is_not_zero(self):
        report = self.report(gameplay(33, [window(
            0, 10_000, events=[[1_000, 'validation'], [5_000, None], [8_000, 'integration']],
            workers=[[0, 2_000], [2_000, 5_000]],
            command=[[1_000, 3_000], [2_000, 4_000]], job=[[1_000, 5_000]],
            wait=[[3_000, 3_500]], retry=[],
        )]), gameplay(34, [window(12_000, 13_000)]))
        group = report['gameplay_only']
        self.assertEqual(group['window_count'], 2)
        self.assertEqual(group['workers']['peak'], 1)
        self.assertEqual(group['workers']['observed_windows'], 1)
        self.assertEqual(group['categories']['worker_overlap_seconds'], 4)
        self.assertEqual(group['categories']['seconds']['integration'], NOT_RECORDED)
        self.assertEqual(group['counts']['accepted'], {'total': NOT_RECORDED, 'observed_batches': 0})
        self.assertEqual(group['direct_timing'], {
            'command': {'records': 2, 'sum_seconds': 4, 'union_seconds': 3, 'observed_windows': 1},
            'job': {'records': 1, 'sum_seconds': 4, 'union_seconds': 4, 'observed_windows': 1},
            'wait': {'records': 1, 'sum_seconds': 0.5, 'union_seconds': 0.5, 'observed_windows': 1},
            'retry': {'records': 0, 'sum_seconds': 0, 'union_seconds': 0, 'observed_windows': 1},
        })
        self.assertEqual(report['batches'][1]['direct_timing']['command'], {
            'records': NOT_RECORDED, 'sum_seconds': NOT_RECORDED,
            'union_seconds': NOT_RECORDED, 'observed_windows': 0,
        })
        self.assertEqual(report['batches'][1]['complexity']['family'], NOT_RECORDED)

    def test_rejects_unscoped_or_invalid_metadata_without_echoing_it(self):
        secret = 'raw prompt with secret example'
        unscoped = {'batches': [gameplay(32, [window(0, 1)])], secret: secret}
        for payload in (
            unscoped,
            {'batches': [gameplay(32, [window(0, 1, events=[[0, secret], [1, None]])])]},
            {'batches': [gameplay(32, [window(0, 1)], complexity={'family': secret})]},
            {'batches': [gameplay(32, [window(0, 1, command=[[0, 2]])])]},
            {'batches': [gameplay(32, [window(1, 1)])]},
            {'batches': [gameplay(32, [window(0, 3, events=[[2, None], [1, None]])])]},
            {'batches': [gameplay(32, [window(0, 2), window(1, 3)])]},
            {'batches': [gameplay(32, [window(0, 1)]), gameplay(32, [window(1, 2)])]},
            {'batches': [gameplay(16, [window(0, 1)]), gameplay(17, [window(1, 2)])]},
            {'batches': [gameplay(31, [window(0, 1)]), gameplay(32, [window(1, 2)])]},
        ):
            with self.subTest(payload=payload):
                result = self.invoke(payload, real=payload is unscoped)
                self.assertEqual(result.returncode, 2)
                self.assertEqual(result.stdout, '')
                self.assertEqual(result.stderr, 'batch_metrics: invalid scoped timing metadata\n')


if __name__ == '__main__':
    unittest.main()
