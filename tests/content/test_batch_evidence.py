import hashlib
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile


CLI = Path(__file__).resolve().parents[2] / 'tools/content/batch_evidence.py'
RECIPE = 'data/vampirebiomes/recipe/example.json'
SOURCE = 'Example BP/recipes/example.json'
CASE = 'vampirebiomes:example_recipe'
GAME_XML = f'<testsuite><testsuite><testcase name="{CASE}"/><testcase name="control"/></testsuite></testsuite>'
MARKER = 'Example client smoke PASS: 2 assets'


def sha(data):
    return hashlib.sha256(data).hexdigest()


class BatchEvidenceTests(unittest.TestCase):
    def setUp(self):
        scratch = TemporaryDirectory()
        self.addCleanup(scratch.cleanup)
        self.root = Path(scratch.name)
        self.write_zip('source.mcaddon', {SOURCE: 'Bedrock recipe'})
        self.write_zip('baseline.jar', {RECIPE: 'before', 'assets/old.png': 'old', 'A.class': 'one'})
        self.write_zip('candidate.jar', {RECIPE: 'after', 'assets/new.png': 'new', 'A.class': 'two'})
        for path, content in {
            'python.log': 'test_example ... ok\n\nRan 1 test in 0.001s\n\nOK\n',
            'red.log': 'FAIL: test_example\n\nRan 1 test in 0.001s\n\nFAILED (failures=1)\n',
            'results.xml': GAME_XML,
            'client.log': f'[Render thread/INFO]: {MARKER}\nBUILD SUCCESSFUL\n',
            'report.json': '{"dependencies": []}',
            'report.err': 'Warning: reference only\n',
            'export.json': '{"emitted": ["emitted.json"]}',
            'emitted.json': '{}',
        }.items():
            self.write(path, content)
        self.spec = {
            'batch': '32', 'family': 'example', 'revision': 'a9a93e3', 'toolkit_version': '0.8.0',
            'source': 'source.mcaddon', 'source_members': [SOURCE],
            'scope': 'Recipe only', 'limitations': ['No natural generation'], 'progress_credit': 'One recipe',
            'baseline': 'baseline.jar', 'candidate': 'candidate.jar',
            'outputs': {
                'manual': [{'output': RECIPE, 'evidence': ['python.log']}],
                'emitted': [{'output': 'Intermediate recipe', 'use': 'Reference only', 'evidence': ['emitted.json']}],
            },
            'checks': {
                'python': {'expected_tests': 1, 'attempts': [
                    {'command': 'python -B -m unittest test_recipe', 'exit_code': 1, 'stdout': 'red.log'},
                    {'command': 'python -B -m unittest test_recipe', 'exit_code': 0, 'stdout': 'python.log'},
                ]},
                'gametest': {'expected_tests': 2, 'required_cases': [CASE], 'attempts': [
                    {'command': 'gradlew build', 'exit_code': 0, 'results': 'results.xml'},
                ]},
                'client': {'markers': [MARKER], 'attempts': [
                    {'command': 'gradlew runHunterClientSmoke', 'exit_code': 0, 'stdout': 'client.log'},
                ]},
                'family-report': {'attempts': [
                    {'command': 'python -m bedrock_port family-report ...', 'exit_code': 0,
                     'stdout': 'report.json', 'stderr': 'report.err', 'result': 'complete'},
                ]},
                'export-family': {'attempts': [
                    {'command': 'python -m bedrock_port export-family ...', 'exit_code': 0,
                     'stdout': 'export.json', 'result': 'complete'},
                ]},
            },
        }

    def write(self, path, content):
        (self.root / path).write_text(content, encoding='utf-8')

    def write_zip(self, path, entries):
        with ZipFile(self.root / path, 'w') as archive:
            for name, data in entries.items():
                archive.writestr(name, data)

    def run_cli(self):
        self.write('inputs.json', json.dumps(self.spec))
        before = {p.name: p.read_bytes() for p in self.root.iterdir()}
        result = subprocess.run([sys.executable, '-B', str(CLI), 'inputs.json'], cwd=self.root,
                                capture_output=True, text=True)
        self.assertEqual({p.name: p.read_bytes() for p in self.root.iterdir()}, before)
        return result

    def reject(self, message):
        result = self.run_cli()
        self.assertEqual((result.returncode, result.stdout, result.stderr),
                         (1, '', f'batch evidence: {message}\n'))

    def file_record(self, name):
        return {'path': name, 'sha256': sha((self.root / name).read_bytes())}

    def test_complete_closeout_is_reproducible_and_retains_evidence(self):
        result = self.run_cli()
        self.assertEqual((result.returncode, result.stderr), (0, ''))
        data = json.loads(result.stdout)
        self.assertEqual(data, {
            'status': 'closed', 'batch': '32', 'family': 'example', 'revision': 'a9a93e3',
            'toolkit_version': '0.8.0', 'source': self.file_record('source.mcaddon'),
            'source_members': {SOURCE: sha(b'Bedrock recipe')}, 'scope': 'Recipe only',
            'limitations': ['No natural generation'], 'progress_credit': 'One recipe',
            'baseline': self.file_record('baseline.jar'), 'candidate': self.file_record('candidate.jar'),
            'resource_delta': {
                'added': {'assets/new.png': sha(b'new')}, 'removed': {'assets/old.png': sha(b'old')},
                'changed': {RECIPE: {'before': sha(b'before'), 'after': sha(b'after')}},
            },
            'outputs': {
                'manual': [{'output': RECIPE, 'evidence': [self.file_record('python.log')]}],
                'emitted': [{'output': 'Intermediate recipe', 'use': 'Reference only',
                             'evidence': [self.file_record('emitted.json')]}],
            },
            'checks': {
                'python': {'tests': 1, 'attempts': [
                    {'command': 'python -B -m unittest test_recipe', 'exit_code': 1,
                     'stdout': self.file_record('red.log')},
                    {'command': 'python -B -m unittest test_recipe', 'exit_code': 0,
                     'stdout': self.file_record('python.log')},
                ]},
                'gametest': {'tests': 2, 'required_cases': [CASE], 'attempts': [
                    {'command': 'gradlew build', 'exit_code': 0, 'results': self.file_record('results.xml')},
                ]},
                'client': {'markers': [MARKER], 'attempts': [
                    {'command': 'gradlew runHunterClientSmoke', 'exit_code': 0,
                     'stdout': self.file_record('client.log')},
                ]},
                'family-report': {'attempts': [
                    {'command': 'python -m bedrock_port family-report ...', 'exit_code': 0,
                     'stdout': self.file_record('report.json'), 'stderr': self.file_record('report.err'),
                     'result': 'complete'},
                ]},
                'export-family': {'attempts': [
                    {'command': 'python -m bedrock_port export-family ...', 'exit_code': 0,
                     'stdout': self.file_record('export.json'), 'result': 'complete'},
                ]},
            },
        })
        self.assertEqual(result.stdout, json.dumps(data, indent=2, sort_keys=True) + '\n')

    def test_accepts_unittest_stderr_and_ignores_nonresources_in_delta(self):
        attempt = self.spec['checks']['python']['attempts'][-1]
        attempt['stderr'] = attempt.pop('stdout')
        self.write_zip('candidate.jar', {RECIPE: 'before', 'assets/old.png': 'old', 'A.class': 'two'})
        result = self.run_cli()
        self.assertEqual((result.returncode, result.stderr), (0, ''))
        data = json.loads(result.stdout)
        self.assertEqual(data['checks']['python']['attempts'][-1]['stderr'], self.file_record('python.log'))
        self.assertNotEqual(data['baseline']['sha256'], data['candidate']['sha256'])
        self.assertEqual(data['resource_delta'], {'added': {}, 'changed': {}, 'removed': {}})
        self.assertEqual(result.stdout, json.dumps(data, indent=2, sort_keys=True) + '\n')

    def test_refuses_missing_source_archive_or_member(self):
        self.spec['source'] = 'missing.mcaddon'
        self.reject('missing evidence file: missing.mcaddon')
        self.spec['source'] = 'source.mcaddon'
        self.spec['source_members'] = ['absent.json']
        self.reject('missing source member: absent.json')

    def test_refuses_unsubstantiated_outputs(self):
        self.spec['outputs']['emitted'][0]['evidence'] = ['missing.json']
        self.reject('missing evidence file: missing.json')
        self.spec['outputs']['emitted'][0]['evidence'] = []
        self.reject('outputs.emitted[0].evidence must be a nonempty list')
        self.spec['outputs'] = {'manual': [], 'emitted': []}
        self.reject('outputs must record at least one manual or emitted result')

    def test_refuses_partial_unittest_runs(self):
        for summary in ('Ran 1 test in 0.001s\n\nOK (skipped=1)', 'Ran 0 tests in 0.000s\n\nOK',
                        'Ran 2 tests in 0.001s\n\nOK', 'Ran 1 test in 0.001s\n',
                        'Ran 1 test in 0.001s\n\nOK\nRan 1 test in 0.001s\n\nFAILED (failures=1)'):
            with self.subTest(summary=summary):
                self.write('python.log', summary)
                self.reject('python: expected 1 tests and an unqualified OK')

    def test_refuses_partial_gametest_results(self):
        for report in (GAME_XML.replace('<testcase name="control"/>', ''),
                       GAME_XML.replace(CASE, 'different'),
                       GAME_XML.replace('<testsuite>', '<testsuite errors="1">', 1),
                       GAME_XML.replace('<testcase name="control"/>', '<testcase name="control"><skipped/></testcase>'),
                       GAME_XML.replace('<testcase name="control"/>', '<testcase name="control"><failure/></testcase>')):
            with self.subTest(report=report):
                self.write('results.xml', report)
                self.reject('gametest: expected 2 passing tests including all required cases')

    def test_refuses_partial_client_markers(self):
        self.spec['checks']['client']['markers'].append('Second client smoke PASS: 1 asset')
        self.write('client.log', f'[Render thread/INFO]: {MARKER}\n[Render thread/INFO]: Second client smoke PASS: 1 asset missing\n')
        self.reject('client: missing marker: Second client smoke PASS: 1 asset')

    def test_refuses_latest_failed_attempt_even_after_success(self):
        self.spec['checks']['python']['attempts'].append(self.spec['checks']['python']['attempts'][0])
        self.reject('python: latest attempt exited with 1')

    def test_refuses_explicit_partial_native_result(self):
        self.spec['checks']['client']['attempts'][0]['result'] = 'partial'
        self.reject('client: latest result must be complete')

    def test_refuses_missing_or_partial_toolkit_results(self):
        report = self.spec['checks']['family-report']['attempts'][0]
        report['result'] = 'partial'
        self.reject('family-report: latest result must be complete')
        report['result'] = 'complete'
        self.write('report.json', '{"status": "partial"}')
        self.reject('family-report: stdout reports partial')
        self.write('report.json', '')
        self.reject('family-report: empty stdout')
        self.spec['checks']['export-family']['attempts'] = []
        self.write('report.json', '{}')
        self.reject('checks.export-family.attempts must be a nonempty list')

    def builtin_cross(self):
        member = 'Example BP/blocks/example.json'
        self.source_block = {'minecraft:block': {'description': {'identifier': 'vampirebiomes:example'},
                                                 'components': {'minecraft:geometry': 'minecraft:geometry.cross'}}}
        self.write_zip('source.mcaddon', {member: json.dumps(self.source_block)})
        self.spec['source_members'] = [member]
        self.spec['checks']['export-family'] = {'not_applicable': {'source_member': member}}
        return member

    def test_allows_non_exportable_builtin_cross_from_archive(self):
        member = self.builtin_cross()
        result = self.run_cli()
        self.assertEqual((result.returncode, result.stderr), (0, ''))
        data = json.loads(result.stdout)
        self.assertEqual(data['status'], 'closed')
        self.assertEqual(data['checks']['export-family'], {'not_applicable': {
            'source_member': member, 'geometry': 'minecraft:geometry.cross',
        }})
        self.assertEqual(result.stdout, json.dumps(data, indent=2, sort_keys=True) + '\n')

    def test_refuses_export_exception_without_builtin_source_or_with_attempts(self):
        member = self.builtin_cross()
        self.spec['checks']['export-family']['not_applicable']['source_member'] = 'unrecorded.json'
        self.reject('export-family: non-applicability requires a recorded source member')
        self.spec['checks']['export-family']['not_applicable']['source_member'] = member
        block = self.source_block['minecraft:block']
        block['components']['minecraft:geometry'] = 'geometry.custom'
        self.write_zip('source.mcaddon', {member: json.dumps(self.source_block)})
        self.reject('export-family: source must declare only built-in cross geometry')
        block['components']['minecraft:geometry'] = 'minecraft:geometry.cross'
        block['permutations'] = [{'components': {'minecraft:geometry': {'identifier': 'geometry.custom'}}}]
        self.write_zip('source.mcaddon', {member: json.dumps(self.source_block)})
        self.reject('export-family: source must declare only built-in cross geometry')
        self.spec['checks']['export-family']['attempts'] = [{'result': 'partial'}]
        self.reject('export-family: non-applicability cannot replace recorded attempts')

    def recipe_only_export(self):
        member = 'Example BP/recipes/example.json'
        recipe = {'description': {'identifier': 'vampirebiomes:example'}, 'tags': ['crafting_table'],
                  'ingredients': [{'item': 'minecraft:poppy'}], 'result': {'item': 'minecraft:red_dye'}}
        self.write_zip('source.mcaddon', {member: json.dumps({'minecraft:recipe_shapeless': recipe})})
        self.spec['source_members'] = [member]
        self.spec['checks']['export-family'] = {'not_applicable': {'source_member': member, 'kind': 'recipe'}}
        self.write_zip('baseline.jar', {'example.class': 'old'})
        self.write_zip('candidate.jar', {'example.class': 'old', RECIPE: '{}',
                                         'data/vampirebiomes/advancement/recipes/misc/example.json': '{}'})
        return member

    def test_allows_source_backed_recipe_only_export_exception(self):
        member = self.recipe_only_export()
        result = self.run_cli()
        self.assertEqual((result.returncode, result.stderr), (0, ''))
        data = json.loads(result.stdout)
        self.assertEqual(data['status'], 'closed')
        self.assertEqual(data['checks']['export-family'], {'not_applicable': {
            'source_member': member, 'kind': 'recipe', 'recipe_id': 'vampirebiomes:example',
        }})
        self.assertEqual(result.stdout, json.dumps(data, indent=2, sort_keys=True) + '\n')

    def test_refuses_recipe_exception_for_unrelated_delta_or_invalid_source(self):
        member = self.recipe_only_export()
        self.write_zip('candidate.jar', {'example.class': 'old', RECIPE: '{}', 'assets/model.json': '{}'})
        self.reject('export-family: recipe exception requires a matching recipe-only resource delta')
        self.write_zip('candidate.jar', {'example.class': 'old', RECIPE: '{}'})
        self.write_zip('source.mcaddon', {member: '{"minecraft:recipe_shapeless": {}}'})
        self.reject('export-family: source must declare a shapeless crafting recipe')
        self.spec['checks']['export-family']['attempts'] = [{'result': 'partial'}]
        self.reject('export-family: non-applicability cannot replace recorded attempts')

    def test_refuses_invalid_candidate(self):
        self.write('candidate.jar', 'not a zip')
        self.reject('invalid ZIP: candidate.jar')

    def test_refuses_missing_scope_limitations_or_credit(self):
        for key in ('scope', 'limitations', 'progress_credit'):
            with self.subTest(key=key):
                value = self.spec.pop(key)
                self.reject(f'missing field: {key}')
                self.spec[key] = value


if __name__ == '__main__':
    unittest.main()
