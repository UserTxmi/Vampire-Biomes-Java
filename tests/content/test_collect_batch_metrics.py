import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


TOOLS = Path(__file__).resolve().parents[2] / 'tools/content'
COLLECT = TOOLS / 'collect_batch_metrics.py'
AGGREGATE = TOOLS / 'batch_metrics.py'
BASE = 1_800_000_000_000
PRIVATE = 'raw prompt/tool output not for disclosure'


class Collector(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.cwd = self.root / 'worktree'
        self.cwd.mkdir()
        self.agent = self.root / 'agent'
        # Pi stores parent sessions under a cwd-derived directory.
        bucket = '--' + str(self.cwd).lstrip('/\\').replace(':', '-').replace('/', '-').replace('\\', '-') + '--'
        self.parent = self.agent / 'sessions' / bucket / 'trace_parent.jsonl'
        self.worker = self.agent / 'gentle-agents' / 'sessions' / 'worker.jsonl'
        self.tasks = self.agent / 'gentle-agents' / 'tasks'
        self.tasks.mkdir(parents=True)
        self.markers = self.root / 'markers.json'
        self.env = dict(os.environ, PI_SESSION_FILE=str(self.parent), PI_CODING_AGENT_DIR=str(self.agent))

    def trace(self, path, session, records):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text('\n'.join(map(json.dumps, [
            {'type': 'session', 'id': session, 'cwd': str(self.cwd)}, *records,
        ])) + '\n', encoding='utf-8')

    def tool(self, end, duration, name='bash', details=None):
        return {'type': 'message', 'message': {'role': 'toolResult', 'timestamp': BASE + end,
                'durationMs': duration, 'toolName': name, 'content': PRIVATE, 'details': details}}

    def task(self, start, end, *, parent='parent', path=None, ordinal='1'):
        ticks = BASE + start
        prefix = ''
        while ticks:
            ticks, remainder = divmod(ticks, 36)
            prefix = '0123456789abcdefghijklmnopqrstuvwxyz'[remainder] + prefix
        task_id = f'{prefix}-{ordinal}-worker'
        (self.tasks / (task_id + '.json')).write_text(json.dumps({'task': {
            'id': task_id, 'parentSessionId': parent, 'cwd': str(self.cwd),
            'sessionPath': str(path or self.worker), 'createdAt': BASE + start,
            'startedAt': BASE + start + 10, 'endedAt': BASE + end if end is not None else None,
            'prompt': PRIVATE, 'result': PRIVATE,
        }}), encoding='utf-8')
        return prefix

    def invoke(self, *options):
        return subprocess.run([sys.executable, '-B', str(COLLECT), str(self.markers), *options],
                              cwd=self.cwd, env=self.env, capture_output=True, text=True, check=False)

    def test_projects_parent_and_workers_through_explicit_windows(self):
        self.trace(self.parent, 'parent', [
            self.tool(50, 10),
            {'type': 'message', 'id': 'request', 'timestamp': '2027-01-15T08:00:00.100Z',
             'message': {'role': 'user', 'timestamp': BASE + 100,
                                                         'content': PRIVATE}},
            self.tool(150, 20), self.tool(250, 10), self.tool(600, 100), self.tool(900, 20),
            self.tool(1120, 10), self.tool(1150, 10, 'bash_background', {'gentleJobs': {'jobId': 'job-1'}}),
            {'type': 'custom_message', 'customType': 'gentle-jobs.notice', 'timestamp': '2027-01-15T08:00:01.180Z',
             'details': {'gentleJobs': {'jobId': 'job-1', 'status': 'exited', 'outputPath': PRIVATE}}},
        ])
        self.trace(self.worker, 'worker', [self.tool(510, 10), self.tool(620, 20), self.tool(1000, 20)])
        launch = self.task(500, 650)
        second = self.worker.with_name('second.jsonl')
        self.trace(second, 'second', [self.tool(630, 10)])
        self.task(550, 700, path=second)
        self.task(560, 710, parent='unrelated', path=self.root / PRIVATE)
        self.task(1110, None)
        self.env['PI_SESSION_FILE'] = str(self.worker)
        self.markers.write_text(json.dumps({'parent_session': 'parent', 'request_entry': 'request',
                                            'first_gameplay_task': launch, 'batches': [
            {'kind': 'release_setup', 'windows': [{'start_ms': BASE+100, 'end_ms': BASE+200}]},
            {'kind': 'tooling_setup', 'windows': [{'start_ms': BASE+220, 'end_ms': BASE+500}]},
            {'kind': 'gameplay', 'batch': 32, 'windows': [{'start_ms': BASE+500, 'end_ms': BASE+750}]},
            {'kind': 'gameplay', 'batch': 33, 'windows': [{'start_ms': BASE+1100, 'end_ms': BASE+1200}]},
        ]}), encoding='utf-8')
        before = {p: p.read_bytes() for p in self.root.rglob('*') if p.is_file()}
        result = self.invoke()
        self.assertEqual((result.returncode, result.stderr), (0, ''))
        self.assertNotIn(PRIVATE, result.stdout)
        self.assertNotIn('parent', result.stdout)
        self.assertEqual({p: p.read_bytes() for p in self.root.rglob('*') if p.is_file()}, before)
        snapshot = self.root / 'snapshot.json'
        snapshot.write_text(result.stdout, encoding='utf-8')
        report = subprocess.run([sys.executable, '-B', str(AGGREGATE), str(snapshot)],
                                capture_output=True, text=True, check=False)
        self.assertEqual((report.returncode, report.stderr), (0, ''))
        data = json.loads(report.stdout)
        self.assertEqual(data['inclusive']['wall_seconds'], 0.73)
        self.assertEqual(data['batches'][2]['workers']['peak'], 2)
        self.assertEqual(data['batches'][2]['workers']['parallel_seconds'], 0.09)
        self.assertEqual(data['batches'][2]['direct_timing']['command']['records'], 3)
        self.assertEqual(data['batches'][3]['direct_timing']['command']['records'], 1)
        self.assertEqual(data['batches'][3]['direct_timing']['job']['union_seconds'], 0.03)
        self.assertEqual(data['batches'][3]['workers']['sum_seconds'], 'not recorded')
        self.assertEqual(data['inclusive']['direct_timing']['retry']['sum_seconds'], 'not recorded')
        timing = self.invoke('--tool-spans')
        self.assertEqual((timing.returncode, timing.stderr), (0, ''))
        self.assertEqual(json.loads(timing.stdout), {
            'parent': [[BASE+a, BASE+b] for a, b in ((130, 150), (240, 250), (500, 600), (1110, 1120), (1140, 1150))],
            'worker': [[BASE+a, BASE+b] for a, b in ((600, 620), (620, 630))],
        })
        self.assertEqual(self.markers.read_bytes(), before[self.markers])

    def test_clips_completed_worker_spans_without_counting_shared_wall_twice(self):
        self.trace(self.parent, 'parent', [
            {'type': 'message', 'id': 'request', 'timestamp': '2027-01-15T08:00:00.100Z',
             'message': {'role': 'user', 'content': PRIVATE}},
        ])
        self.trace(self.worker, 'worker', [])
        launch = self.task(500, 1200)
        self.task(750, 950, ordinal='a')
        self.task(1100, None)
        self.task(520, 1190, parent='unrelated')
        self.markers.write_text(json.dumps({'parent_session': 'parent', 'request_entry': 'request',
                                            'first_gameplay_task': launch, 'batches': [
            {'kind': 'release_setup', 'windows': [{'start_ms': BASE+100, 'end_ms': BASE+200}]},
            {'kind': 'gameplay', 'batch': 32, 'windows': [{'start_ms': BASE+500, 'end_ms': BASE+850}]},
            {'kind': 'gameplay', 'batch': 33, 'windows': [{'start_ms': BASE+800, 'end_ms': BASE+1000},
                                                        {'start_ms': BASE+1100, 'end_ms': BASE+1150}]},
        ]}), encoding='utf-8')
        before = {p: p.read_bytes() for p in self.root.rglob('*') if p.is_file()}
        result = self.invoke()
        self.assertEqual((result.returncode, result.stderr), (0, ''))
        rows = json.loads(result.stdout)['batches']
        self.assertNotIn('workers', rows[0]['windows'][0])
        self.assertEqual(rows[1]['windows'][0]['workers'], [[BASE+510, BASE+850], [BASE+760, BASE+850]])
        self.assertEqual(rows[2]['windows'][0]['workers'], [[BASE+850, BASE+1000], [BASE+850, BASE+950]])
        self.assertEqual(rows[2]['windows'][1]['workers'], [[BASE+1100, BASE+1150]])
        self.assertNotIn(PRIVATE, result.stdout)
        self.assertEqual({p: p.read_bytes() for p in self.root.rglob('*') if p.is_file()}, before)

    def test_rejects_unverified_markers_without_echo_or_changes(self):
        self.trace(self.parent, 'parent', [])
        self.markers.write_text(json.dumps({'request_entry': PRIVATE, 'first_gameplay_task': PRIVATE, 'batches': []}),
                                encoding='utf-8')
        before = self.markers.read_bytes()
        result = self.invoke()
        self.assertEqual((result.returncode, result.stdout, result.stderr),
                         (2, '', 'collect_batch_metrics: invalid or unavailable scoped timing evidence\n'))
        self.assertEqual(self.markers.read_bytes(), before)


if __name__ == '__main__':
    unittest.main()
