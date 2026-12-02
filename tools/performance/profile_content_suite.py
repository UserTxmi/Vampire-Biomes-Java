r"""Profile local unittest discovery without changing the content tests.

From the repository root, with the existing Toolkit 0.8.0 environment (PowerShell):

    $python = '.\.local\toolkit-v080\venv\Scripts\python.exe'
    & $python -B -m unittest discover -s tests/content -v
    & $python -B tools/performance/profile_content_suite.py -s tests/content --json "$env:TEMP/content-v080.json"

Repeat the unprofiled command on the same revision, inputs, interpreter, installed
Toolkit and machine. Record wall times, inventory, input revisions, cache state
and concurrent load separately. Use the same interpreter as the baseline when
comparing timings; switching to the v080 venv is not a matched comparison unless
both runs use it. Explicit executables in tests still take precedence. The two
cohort totals (79.198 s and 1,200.134 s) are sums across different sets of retained
discovery runs, not two observations of this command under matched conditions.
"""

import argparse
from collections import defaultdict
from contextlib import redirect_stderr, redirect_stdout
import functools
import json
import os
from pathlib import Path
import shutil
import sys
from tempfile import TemporaryDirectory
from time import perf_counter_ns
import unittest

from profile_hooks import Observer


LIMITS = [
    'Timings include observer overhead. Compare performance with repeated unprofiled runs, not these timings.',
    'Test wall includes its phases and child waits; subprocess wall includes spawn through observed completion. '
    'Process start_ns uses each observer’s monotonic clock. Nested or concurrent subprocesses are not additive, '
    'and late waits can overstate runtime.',
    'Operation elapsed times are inclusive; exclusive times subtract nested observed operations on the same thread. '
    'Do not add operation timings to test/process wall or sum concurrent threads as wall.',
    'Bytes are logical outputs for file/member reads and decompression, and input for hashes. '
    'The same payload at different layers is not additive. Text reads count characters, not disk bytes.',
    'Coverage: pathlib read_bytes/read_text; hashlib constructors and file_digest; ZipFile archive/member '
    'open and testzip plus ZipExtFile reads; zlib one-shot and incremental output. No generic file streams, '
    'standalone hash updates, aliased/native operations, storage/cache hits, or CPU counters.',
    'Entire nested pack member reads are counted as pack bytes. Member identities are anonymous and only '
    'comparable within one run; in-memory reopened archives without a member stream get distinct identities. '
    'Member read_streams counts opens that returned data; reads counts API calls, including EOF.',
    'Manifest-labelled file/member operations use filename heuristics. Batch evidence generation is visible as '
    'the manifest subprocess and its measured I/O, hashes and ZIP checks, not individual JSON validation steps.',
    'Subprocesses need an observed Python Popen parent. Python children may bypass sitecustomize (-I, -E, -S, '
    'custom launcher/site); abnormal exit may prevent a child report. The temporary sitecustomize takes '
    'precedence over any later one on the child import path. Non-Python internals and unobserved descendants '
    'are opaque. Grandchildren are attributed only through an instrumented parent.',
    'Fixture times exclude nested fixture handlers, notably previous-module teardown during module setup.',
    'Operation/test scopes are process-wide; background work can outlive the test that started it. '
    'Report excludes command arguments, raw paths, payloads, test output and failure messages.',
]


class Result(unittest.TestResult):
    severity = {'incomplete': 0, 'success': 1, 'skip': 2, 'expected_failure': 3,
                'unexpected_success': 4, 'failure': 5, 'error': 6}

    def __init__(self):
        super().__init__()
        self.tests = []
        self.fixtures = []
        self.fixture_stack = []
        self.current = None

    def startTest(self, test):
        super().startTest(test)
        self.current = dict(id=test.id(), result='incomplete', phases={}, started_ns=perf_counter_ns())
        self.tests.append(self.current)

    def stopTest(self, test):
        self.current['elapsed_ns'] = perf_counter_ns() - self.current.pop('started_ns')
        self.current = None
        super().stopTest(test)

    def record(self, test, result):
        row = self.current
        if row is None and self.fixture_stack:
            row = self.fixture_stack[-1]
        if row is not None and self.severity[result] > self.severity[row.get('result', 'incomplete')]:
            row['result'] = result

    def addSuccess(self, test):
        super().addSuccess(test)
        self.record(test, 'success')

    def addFailure(self, test, err):
        super().addFailure(test, err)
        self.record(test, 'failure')

    def addError(self, test, err):
        super().addError(test, err)
        self.record(test, 'error')

    def addSkip(self, test, reason):
        super().addSkip(test, reason)
        self.record(test, 'skip')

    def addExpectedFailure(self, test, err):
        super().addExpectedFailure(test, err)
        self.record(test, 'expected_failure')

    def addUnexpectedSuccess(self, test):
        super().addUnexpectedSuccess(test)
        self.record(test, 'unexpected_success')

    def addSubTest(self, test, subtest, err):
        super().addSubTest(test, subtest, err)
        if err:
            status = 'failure' if issubclass(err[0], test.failureException) else 'error'
            self.record(test, status)


def instrument_suite(result, observer):
    def method(original, phase):
        @functools.wraps(original)
        def invoke(test, *args, **kwargs):
            if result.current is None:
                return original(test, *args, **kwargs)
            start = perf_counter_ns()
            try:
                with observer.scope(phase, result.current['id']):
                    return original(test, *args, **kwargs)
            finally:
                stats = result.current['phases'].setdefault(phase, dict(count=0, elapsed_ns=0))
                stats['count'] += 1
                stats['elapsed_ns'] += perf_counter_ns() - start
        return invoke

    def fixture(original, phase):
        @functools.wraps(original)
        def invoke(suite, *args, **kwargs):
            if args[-1] is not result:
                return original(suite, *args, **kwargs)
            entering = args[0] if len(args) == 2 else None
            current = getattr(result, '_previousTestClass', None)
            upcoming = type(entering) if entering is not None else None
            current_module = getattr(current, '__module__', None)
            upcoming_module = getattr(upcoming, '__module__', None)
            if ((phase.startswith('class') and current is upcoming)
                    or (phase.startswith('module') and current_module == upcoming_module)
                    or (phase.endswith('teardown') and current is None)):
                return original(suite, *args, **kwargs)
            owner = upcoming if phase.endswith('setup') else current
            module = getattr(owner, '__module__', None)
            fixture_id = f'{module}.{owner.__qualname__}' if module and phase.startswith('class') else module
            row = dict(id=fixture_id, phase=phase, elapsed_ns=0)
            stack = result.fixture_stack
            # unittest runs the previous module teardown inside module setup.
            # Accumulate its wall time here, then subtract it from the parent.
            stack.append(row)
            start = perf_counter_ns()
            try:
                with observer.scope(phase):
                    return original(suite, *args, **kwargs)
            finally:
                elapsed = perf_counter_ns() - start
                stack.pop()
                if stack:
                    stack[-1]['elapsed_ns'] -= elapsed
                row['elapsed_ns'] += elapsed
                result.fixtures.append(row)
        return invoke

    for name, phase in (('_callSetUp', 'setup'), ('_callTestMethod', 'body'),
                        ('_callTearDown', 'teardown'), ('doCleanups', 'cleanup')):
        setattr(unittest.TestCase, name, method(getattr(unittest.TestCase, name), phase))
    for name, phase in (('_handleClassSetUp', 'class_setup'), ('_tearDownPreviousClass', 'class_teardown'),
                        ('_handleModuleFixture', 'module_setup'), ('_handleModuleTearDown', 'module_teardown')):
        setattr(unittest.TestSuite, name, fixture(getattr(unittest.TestSuite, name), phase))


def consolidate(observer, directory):
    report = observer.report()
    # Walk the observed tree, including grandchildren from the parent's observer report.
    # The started marker distinguishes missing instrumentation from an incomplete flush.
    for entry in report['subprocesses']:
        entry['observer'] = 'not_observed'
        base = directory / entry['id']
        if not base.with_suffix('.started').is_file():
            continue
        entry['observer'] = 'incomplete'
        try:
            with base.with_suffix('.json').open(encoding='utf-8') as stream:
                data = json.load(stream)
        except (OSError, ValueError):
            continue
        entry['observer'] = 'complete'
        for key, rows in data.items():
            report[key].extend(rows)

    members = defaultdict(lambda: dict(opens=0, reads=0, read_streams=0))
    for entry in report['members']:
        total = members[entry['id'], entry['kind']]
        for key in total:
            total[key] += entry[key]
    report['members'] = [dict(id=identity, kind=kind, **stats)
                         for (identity, kind), stats in members.items()]
    return report


def run(args):
    with TemporaryDirectory(prefix='content-profile-') as scratch:
        directory = Path(scratch)
        shutil.copyfile(Path(__file__).with_name('profile_hooks.py'), directory / '_content_suite_profile_hooks.py')
        (directory / 'sitecustomize.py').write_text(
            'from _content_suite_profile_hooks import install_child\ninstall_child()\n', encoding='utf-8')
        result = Result()
        # unittest failure text and test/tool chatter are not part of the redacted report.
        with open(os.devnull, 'w', encoding='utf-8') as quiet, redirect_stdout(quiet), redirect_stderr(quiet):
            observer = Observer(directory, os.urandom(32), 'root', quiet=quiet)
            observer.install()
            instrument_suite(result, observer)
            start = perf_counter_ns()
            with observer.scope('discovery'):
                suite = unittest.TestLoader().discover(args.start_directory, args.pattern, args.top_level_directory)
            discovered = perf_counter_ns()
            with observer.scope('suite'):
                suite(result)
            finished = perf_counter_ns()
        report = consolidate(observer, directory)
        report.update(discovery_ns=discovered - start, suite_ns=finished - discovered,
                      tests=result.tests, fixtures=result.fixtures, successful=result.wasSuccessful(), limits=LIMITS)
        return report


def print_summary(report):
    def seconds(ns):
        return f'{ns / 1e9:.3f}s'

    def totals(rows, keys, elapsed):
        groups = defaultdict(lambda: [0, 0])
        for row in rows:
            group = groups[tuple(row[key] for key in keys)]
            group[0] += row.get('count', 1)
            group[1] += row[elapsed] or 0
        return sorted(groups.items(), key=lambda item: (-item[1][1], item[0]))

    outcome = 'OK' if report['successful'] else 'FAILED'
    print(f"{len(report['tests'])} tests: {outcome}; discovery {seconds(report['discovery_ns'])}; "
          f"suite {seconds(report['suite_ns'])}")
    print('Slowest tests (inclusive):')
    for row in sorted(report['tests'], key=lambda item: -item['elapsed_ns'])[:10]:
        print(f"  {seconds(row['elapsed_ns'])} {row['result']} {row['id']}")
    print('Subprocesses (inclusive, potentially overlapping):')
    for labels, (count, elapsed) in totals(report['subprocesses'], ('category', 'executable', 'observer'), 'elapsed_ns'):
        print(f"  {' / '.join(labels)}: {count} calls, {seconds(elapsed)}")
    print('Operations (exclusive, potentially concurrent):')
    for labels, (count, elapsed) in totals(report['operations'], ('operation', 'kind'), 'exclusive_ns'):
        print(f"  {' / '.join(labels)}: {count} calls, {seconds(elapsed)}")
    print(f"Repeated members: {sum(row['opens'] > 1 for row in report['members'])} reopened; "
          f"{sum(row['read_streams'] > 1 for row in report['members'])} read on multiple opens")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('-s', '--start-directory', default='tests/content', help='unittest discovery directory')
    parser.add_argument('-p', '--pattern', default='test*.py', help='unittest discovery filename pattern')
    parser.add_argument('-t', '--top-level-directory', help='unittest discovery top-level directory')
    parser.add_argument('--json', type=Path, required=True, help='output path for redacted JSON (new file)')
    args = parser.parse_args()
    # Check/write exclusively so a mistaken output path cannot overwrite input.
    try:
        stream = args.json.open('x', encoding='utf-8')
    except OSError:
        parser.error('cannot create a new JSON report at the requested location')
    with stream:
        report = run(args)
        json.dump(report, stream, indent=2)
        stream.write('\n')
    print_summary(report)
    return 0 if report['successful'] else 1


if __name__ == '__main__':
    sys.exit(main())
