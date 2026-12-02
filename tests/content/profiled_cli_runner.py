"""Run the three read-only batch CLI fixtures without repeated Python startups.

Use PORT_TEST_REAL_CLI=1 to run all fixtures through their original subprocess
command. Key process contracts always use that path. The fast path is for these
serial tests only: the CLIs use Python text streams, do not start background
work or call process-only APIs, and exit with small integer status codes. An
unexpected exception fails the test rather than simulating a child traceback.
"""

from contextlib import redirect_stderr, redirect_stdout
import io
import os
from pathlib import Path
import random
import runpy
import subprocess
import sys
from unittest.mock import patch


def run_cli(script, *args, cwd=None, env=None, real=False):
    command = [sys.executable, '-B', str(script), *args]
    if real or os.environ.get('PORT_TEST_REAL_CLI') == '1':
        return subprocess.run(command, cwd=cwd, env=env, capture_output=True, text=True, check=False)

    script = Path(script).absolute()
    original_cwd = Path.cwd()
    random_state = random.getstate()
    # The collector imports this sibling by name. Never reuse or replace a
    # suite module with that name, or share the sibling's state across calls.
    dependency = 'batch_metrics' if script.name == 'collect_batch_metrics.py' else None
    missing = object()
    previous_module = sys.modules.pop(dependency, missing) if dependency else missing
    stdout, stderr = io.StringIO(newline=None), io.StringIO(newline=None)
    try:
        if cwd is not None:
            os.chdir(cwd)
        with (patch.dict(os.environ, env if env is not None else {}, clear=env is not None),
              patch.object(sys, 'argv', [str(script), *args]),
              patch.object(sys, 'path', [str(script.parent), *sys.path[1:]]),
              patch.object(sys, 'dont_write_bytecode', True),
              redirect_stdout(stdout), redirect_stderr(stderr)):
            try:
                runpy.run_path(str(script), run_name='__main__')
            except SystemExit as exc:
                if exc.code is None:
                    status = 0
                elif isinstance(exc.code, int):
                    status = int(exc.code)
                else:
                    print(exc.code, file=stderr)
                    status = 1
            else:
                status = 0
    finally:
        if dependency:
            sys.modules.pop(dependency, None)
            if previous_module is not missing:
                sys.modules[dependency] = previous_module
        random.setstate(random_state)
        os.chdir(original_cwd)
    return subprocess.CompletedProcess(command, status, stdout.getvalue(), stderr.getvalue())
