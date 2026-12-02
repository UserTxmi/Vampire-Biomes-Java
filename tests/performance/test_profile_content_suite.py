"""Exercise the profiler CLI with generated input, never local content."""

import json
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import textwrap
import unittest


ROOT = Path(__file__).resolve().parents[2]
PROFILER = ROOT / 'tools/performance/profile_content_suite.py'
CLI_HELPERS = ROOT / 'tests/content'


class ProfileContentSuiteTest(unittest.TestCase):
    def profile(self, root, *, env=None):
        report_path = root / 'profile.json'
        result = subprocess.run([sys.executable, '-B', str(PROFILER), '-s', '.',
                                 '--json', str(report_path)], cwd=root, capture_output=True, text=True, env=env)
        self.assertEqual(result.stderr, '')
        return result, report_path.read_text(encoding='utf-8')

    def test_module_fixture_transition_counts_each_phase_once(self):
        with TemporaryDirectory() as temp:
            root = Path(temp)
            for name in ('test_a', 'test_b'):
                (root / f'{name}.py').write_text(textwrap.dedent('''\
                    from pathlib import Path
                    import time
                    import unittest

                    def setUpModule():
                        Path(__file__).read_bytes()

                    def tearDownModule():
                        time.sleep(0.05)
                        Path(__file__).read_bytes()

                    class Sample(unittest.TestCase):
                        def test_body(self):
                            pass
                    '''), encoding='utf-8')
            result, raw = self.profile(root)
        self.assertEqual(result.returncode, 0)
        self.assertIn('2 tests: OK', result.stdout)
        report = json.loads(raw)
        fixtures = [row for row in report['fixtures'] if row['phase'].startswith('module_')]
        self.assertEqual([(row['id'], row['phase']) for row in fixtures], [
            ('test_a', 'module_setup'), ('test_a', 'module_teardown'),
            ('test_b', 'module_setup'), ('test_b', 'module_teardown'),
        ])
        for row in fixtures:
            self.assertGreater(row['elapsed_ns'], 0)
            if row['phase'] == 'module_teardown':
                self.assertGreaterEqual(row['elapsed_ns'], 50_000_000)
        attributed_ns = sum(row['elapsed_ns'] for row in report['fixtures'] + report['tests'])
        self.assertLessEqual(attributed_ns, report['suite_ns'])
        operations = [row for row in report['operations'] if row['operation'] == 'file_read']
        self.assertEqual({row['phase']: row['count'] for row in operations},
                         {'module_setup': 2, 'module_teardown': 2})
        self.assertTrue(all(row['test_id'] is None for row in operations))

    def test_fast_cli_keeps_body_attribution_with_explicit_env(self):
        with TemporaryDirectory() as temp:
            root = Path(temp)
            (root / 'manifest.json').write_bytes(b'fixture')
            (root / 'reader.py').write_text('from pathlib import Path\nPath("manifest.json").read_bytes()\n',
                                           encoding='utf-8')
            (root / 'test_fast.py').write_text(textwrap.dedent('''\
                import os
                from pathlib import Path
                import unittest

                from profiled_cli_runner import run_cli

                class Sample(unittest.TestCase):
                    def setUp(self):
                        self.env = dict(os.environ, CONTENT_PROFILE_PHASE='setup', CONTENT_PROFILE_TEST='stale')

                    def test_fast(self):
                        result = run_cli(Path('reader.py'), env=self.env)
                        self.assertEqual((result.returncode, result.stdout, result.stderr), (0, '', ''))
                '''), encoding='utf-8')
            env = dict(os.environ, PYTHONPATH=str(CLI_HELPERS), PORT_TEST_REAL_CLI='0')
            result, raw = self.profile(root, env=env)
        self.assertEqual(result.returncode, 0)
        self.assertIn('1 tests: OK', result.stdout)
        report = json.loads(raw)
        self.assertEqual(report['subprocesses'], [])
        reads = [row for row in report['operations'] if row['operation'] == 'file_read' and row['kind'] == 'manifest']
        self.assertEqual([(row['process_id'], row['test_id'], row['phase'], row['count'], row['bytes'])
                          for row in reads], [('root', 'test_fast.Sample.test_fast', 'body', 1, 7)])

    def test_public_report(self):
        with TemporaryDirectory() as temp:
            root = Path(temp)
            (root / 'bedrock_port.py').write_text(
                "from pathlib import Path\nPath('private-manifest.json').read_bytes()\nraise SystemExit(3)\n",
                encoding='utf-8',
            )
            (root / 'test_sample.py').write_text(textwrap.dedent('''\
                import hashlib
                import io
                import os
                from pathlib import Path
                import subprocess
                import sys
                import unittest
                from zipfile import ZIP_DEFLATED, ZipFile
                import zlib

                Path('private-manifest.json').write_text('private-payload')
                Path('private-manifest.json').read_text()

                def setUpModule():
                    Path('private-manifest.json').read_text()

                class Sample(unittest.TestCase):
                    @classmethod
                    def tearDownClass(cls):
                        Path('private-manifest.json').read_text()

                    def setUp(self):
                        Path('private-manifest.json').read_text()
                        self.addCleanup(Path('private-manifest.json').read_text)

                    def tearDown(self):
                        Path('private-manifest.json').read_text()

                    def test_activity(self):
                        data = b'private-payload'
                        nested = io.BytesIO()
                        with ZipFile(nested, 'w', compression=ZIP_DEFLATED) as pack:
                            pack.writestr('private-member', data)
                        with ZipFile('private.jar', 'w', compression=ZIP_DEFLATED) as jar:
                            jar.writestr('private-bp.mcpack', nested.getvalue())
                        with ZipFile('private.jar') as jar:
                            self.assertIsNone(jar.testzip())
                            self.assertEqual(jar.read('private-bp.mcpack'), nested.getvalue())
                            with ZipFile(io.BytesIO(jar.read('private-bp.mcpack'))) as pack:
                                with pack.open('private-member') as member:
                                    self.assertEqual(hashlib.file_digest(member, 'sha256').digest(),
                                                     hashlib.sha256(data).digest())
                        self.assertEqual(zlib.decompress(zlib.compress(data)), data)
                        with Path('private-manifest.json').open('rb') as manifest:
                            self.assertEqual(hashlib.file_digest(manifest, 'sha256').digest(),
                                             hashlib.sha256(data).digest())
                        child = ''' + repr(textwrap.dedent('''\
                            import os, subprocess, sys
                            from pathlib import Path
                            assert os.environ['CONTENT_PROFILE_TEST'].endswith('test_activity')
                            os.environ['CONTENT_PROFILE_TEST'] = 'stale'
                            os.environ['CONTENT_PROFILE_PHASE'] = 'setup'
                            Path('private-manifest.json').read_bytes()
                            print('private-payload')
                            assert subprocess.run([sys.executable, '-B', '-m', 'bedrock_port']).returncode == 3
                            code = "import sys; assert 'sitecustomize' not in sys.modules; raise SystemExit(4)"
                            assert subprocess.run([sys.executable, '-I', '-B', '-c', code]).returncode == 4
                            raise SystemExit(7)
                        ''')) + '''
                        with subprocess.Popen([sys.executable, '-B', '-c', child], env=os.environ.copy()) as proc:
                            self.assertEqual(proc.wait(), 7)

                    def test_failing_subtest(self):
                        with self.subTest(secret='private-payload'):
                            self.fail('private-payload')

                    @unittest.skip('private-payload')
                    def test_skip(self):
                        pass
                '''), encoding='utf-8')
            result, raw = self.profile(root)
            self.assertEqual(result.returncode, 1, result.stderr)
            self.assertIn('3 tests', result.stdout)
            self.assertIn('Subprocesses', result.stdout)
            self.assertIn('Operations', result.stdout)
            for private in ('private-payload', 'private.jar', 'private-member', 'private-bp.mcpack',
                            'private-manifest.json', str(root), 'raise SystemExit'):
                self.assertNotIn(private, raw)
                self.assertNotIn(private, result.stdout)
            report = json.loads(raw)

        tests = {entry['id'].rsplit('.', 1)[-1]: entry for entry in report['tests']}
        self.assertEqual({name: entry['result'] for name, entry in tests.items()},
                         {'test_activity': 'success', 'test_failing_subtest': 'failure', 'test_skip': 'skip'})
        activity = tests['test_activity']
        self.assertGreater(activity['elapsed_ns'], 0)
        for phase in ('setup', 'body', 'teardown', 'cleanup'):
            self.assertGreater(activity['phases'][phase]['elapsed_ns'], 0)
        self.assertLessEqual(sum(row['elapsed_ns'] for row in activity['phases'].values()), activity['elapsed_ns'])
        self.assertGreater(report['discovery_ns'], 0)
        self.assertTrue({'module_setup', 'class_teardown'} <= {row['phase'] for row in report['fixtures']})
        processes = {entry['returncode']: entry for entry in report['subprocesses']}
        self.assertEqual(set(processes), {3, 4, 7})
        for code, entry in processes.items():
            self.assertEqual(entry['test_id'], activity['id'])
            self.assertEqual(entry['phase'], 'body')
            self.assertEqual(entry['category'], 'toolkit' if code == 3 else 'python')
            self.assertEqual(entry['executable'], 'python')
            self.assertEqual(entry['observer'], 'complete' if code != 4 else 'not_observed')
            self.assertGreater(entry['elapsed_ns'], 0)
        self.assertEqual(processes[7]['parent_id'], 'root')
        self.assertEqual(processes[3]['parent_id'], processes[7]['id'])
        self.assertEqual(processes[4]['parent_id'], processes[7]['id'])

        ops = report['operations']
        for code in (3, 7):
            self.assertTrue(any(row['process_id'] == processes[code]['id'] and
                                row['test_id'] == activity['id'] and row['phase'] == 'body' and
                                row['operation'] == 'file_read' and
                                row['kind'] == 'manifest' and row['bytes'] == 15 for row in ops))
        measured = {(row['operation'], row['kind']): row for row in ops
                    if row['process_id'] == 'root' and row['test_id'] == activity['id'] and row['phase'] == 'body'}
        self.assertEqual(measured['member_read', 'pack']['count'], 4)  # includes testzip's EOF read
        self.assertGreater(measured['member_read', 'pack']['bytes'], 45)
        self.assertEqual(measured['member_open', 'pack']['count'], 3)
        self.assertEqual(measured['member_read', 'member']['bytes'], 15)
        self.assertEqual(measured['archive_open', 'jar']['count'], 1)
        self.assertEqual(measured['archive_check', 'jar']['count'], 1)
        self.assertEqual(measured['file_hash', 'member']['bytes'], 15)
        self.assertEqual(measured['file_hash', 'manifest']['bytes'], 15)
        self.assertEqual(measured['hash', 'buffer']['bytes'], 30)
        self.assertGreater(measured['decompress', 'stream']['bytes'], 30)
        self.assertEqual(measured['decompress', 'buffer']['bytes'], 15)
        for row in ops:
            self.assertGreaterEqual(row['elapsed_ns'], row['exclusive_ns'])
        repeated = [row for row in report['members'] if row['kind'] == 'pack']
        self.assertEqual([(row['opens'], row['reads'], row['read_streams']) for row in repeated],
                         [(3, 4, 3)])
        self.assertEqual([row['read_streams'] for row in report['members'] if row['kind'] == 'member'], [1])
