"""Exercise the test-only CLI runner without any real local inputs."""

import os
from pathlib import Path
import random
import sys
from tempfile import TemporaryDirectory
import textwrap
import unittest
from unittest.mock import patch


sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'content'))
try:
    from profiled_cli_runner import run_cli
finally:
    sys.path.pop(0)


class ProfiledCliRunner(unittest.TestCase):
    def test_in_process_call_restores_state_even_on_nonzero_exit(self):
        with TemporaryDirectory() as temp, patch.dict(os.environ, {'PORT_TEST_REAL_CLI': '0'}):
            root = Path(temp)
            (root / 'batch_metrics.py').write_text('counter = 0\n', encoding='utf-8')
            script = root / 'collect_batch_metrics.py'
            script.write_text(textwrap.dedent('''\
                import os
                from pathlib import Path
                import random
                import sys
                import batch_metrics

                if __name__ == '__main__':
                    batch_metrics.counter += 1
                    assert Path(sys.argv[0]) == Path(__file__)
                    print(os.environ['PORT_TEST_SYNTHETIC'], batch_metrics.counter, sys.argv[1])
                    print('diagnostic', file=sys.stderr)
                    Path('output').write_text('artifact', encoding='utf-8')
                    os.chdir('child')
                    os.environ.clear()
                    sys.argv[:] = ['mutated']
                    sys.path.clear()
                    random.random()
                    raise SystemExit(2)
                '''), encoding='utf-8')
            cwd = root / 'cwd'
            (cwd / 'child').mkdir(parents=True)
            before = (Path.cwd(), dict(os.environ), sys.argv[:], sys.path[:], random.getstate(),
                      sys.modules.get('batch_metrics'), sys.dont_write_bytecode, sys.modules['__main__'],
                      sys.stdout, sys.stderr)
            env = {'PORT_TEST_SYNTHETIC': 'value'}
            for _ in range(2):
                result = run_cli(script, 'arg', cwd=cwd, env=env)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (2, 'value 1 arg\n', 'diagnostic\n'))
                self.assertEqual((cwd / 'output').read_bytes(), b'artifact')
                self.assertEqual(set(root.iterdir()), {script, root / 'batch_metrics.py', cwd})
                self.assertEqual(env, {'PORT_TEST_SYNTHETIC': 'value'})
                self.assertEqual((Path.cwd(), dict(os.environ), sys.argv, sys.path, random.getstate(),
                                  sys.modules.get('batch_metrics'), sys.dont_write_bytecode, sys.modules['__main__'],
                                  sys.stdout, sys.stderr), before)
