"""Opt-in observers shared by the suite runner and Python children."""

import atexit
from collections import defaultdict
from contextlib import contextmanager
import functools
import hashlib
import inspect
import json
import ntpath
import os
from pathlib import Path
import re
import subprocess
import sys
from threading import local
from time import perf_counter_ns
from uuid import uuid4
import zipfile
import zlib


TEST = 'CONTENT_PROFILE_TEST'
KEY = 'CONTENT_PROFILE_KEY'
DIRECTORY = 'CONTENT_PROFILE_DIRECTORY'
PROCESS = 'CONTENT_PROFILE_PROCESS'
PHASE = 'CONTENT_PROFILE_PHASE'


def token(value, key, _hash=hashlib.blake2s):
    return _hash(os.fsencode(value), key=key, digest_size=12).hexdigest()


def kind(name, default='file'):
    if not isinstance(name, (str, bytes, os.PathLike)):
        return default
    name = ntpath.basename(os.fsdecode(name)).lower()
    if name.endswith('.jar'):
        return 'jar'
    if name.endswith('.mcaddon'):
        return 'addon'
    if name.endswith(('.mcpack', '.zip')):
        return 'pack'
    if 'manifest' in name or name == 'inputs.json':
        return 'manifest'
    return default


def command_kind(args, executable, shell):
    if shell:
        return 'shell', 'shell'
    words = args if isinstance(args, (tuple, list)) else [args]
    program = executable or (words[0] if words else None)
    name = ntpath.basename(os.fsdecode(program)).lower() if isinstance(program, (str, bytes, os.PathLike)) else ''
    if re.fullmatch(r'(?:pythonw?(?:\d+(?:\.\d+)*)?|py)(?:\.exe)?', name):
        # Inspect only the Python invocation prefix, not arbitrary script arguments.
        for index, word in enumerate(words[1:], 1):
            word = os.fsdecode(word) if isinstance(word, (str, bytes, os.PathLike)) else ''
            if word == '-m':
                if index + 1 < len(words) and words[index + 1] in ('bedrock_port', b'bedrock_port'):
                    return 'toolkit', 'python'
                break
            if word.startswith('-c'):
                break
            if word and not word.startswith('-'):
                script = ntpath.basename(word).lower()
                if script == 'batch_evidence.py':
                    return 'manifest', 'python'
                if script in ('batch_metrics.py', 'collect_batch_metrics.py'):
                    return 'productivity', 'python'
                if script.startswith('generate_'):
                    return 'generator', 'python'
                break
        return 'python', 'python'
    name = name.removesuffix('.exe')
    if name in ('bedrock-port', 'bedrock_port'):
        return 'toolkit', 'bedrock-port'
    if name in ('java', 'jar', 'javac'):
        return 'java', name
    if name in ('git', 'gradle', 'gradlew', 'cmd', 'powershell', 'pwsh', 'bash', 'sh'):
        return 'tool', name
    return 'other', '<redacted>'


class Observer:
    def __init__(self, directory, key, process_id, quiet=None, *, attribution=(None, 'startup')):
        self.directory = str(directory)
        self.key = key
        self.process_id = process_id
        self.pid = os.getpid()
        self.quiet = quiet
        self.attribution = attribution
        self.frames = local()
        self.operations = defaultdict(lambda: dict(count=0, elapsed_ns=0, exclusive_ns=0,
                                                   bytes=None, chars=None, errors=0))
        self.members = defaultdict(lambda: dict(opens=0, reads=0, read_streams=0))
        self.subprocesses = []

    @contextmanager
    def scope(self, phase, test_id=None):
        previous = self.attribution
        self.attribution = test_id, phase
        try:
            yield
        finally:
            self.attribution = previous

    @contextmanager
    def measure(self, operation, category):
        test, phase = self.attribution
        frame = dict(nested=0, bytes=None, chars=None)
        previous = getattr(self.frames, 'active', None)
        self.frames.active = frame
        error = False
        start = perf_counter_ns()
        try:
            yield frame
        except BaseException:
            error = True
            raise
        finally:
            elapsed = perf_counter_ns() - start
            self.frames.active = previous
            if previous is not None:
                previous['nested'] += elapsed
            record = self.operations[test, phase, operation, category]
            record['count'] += 1
            record['elapsed_ns'] += elapsed
            record['exclusive_ns'] += elapsed - frame['nested']
            record['errors'] += error
            for unit in ('bytes', 'chars'):
                if frame[unit] is not None:
                    record[unit] = (record[unit] or 0) + frame[unit]

    def archive_identity(self, file):
        if hasattr(file, '_content_profile_member'):
            return file._content_profile_member[0], file._content_profile_member[1]
        path = file if isinstance(file, (str, bytes, os.PathLike)) else getattr(file, 'name', None)
        if isinstance(path, (str, bytes, os.PathLike)):
            full = os.path.normcase(os.path.abspath(os.fsdecode(path)))
            return token(full, self.key), kind(full, 'zip')
        return uuid4().hex, 'memory'

    def install_io(self):
        observer = self

        def path_read(original, unit):
            @functools.wraps(original)
            def read(path, *args, **kwargs):
                with observer.measure('file_read', kind(path)) as frame:
                    result = original(path, *args, **kwargs)
                    frame[unit] = len(result)
                    return result
            return read

        Path.read_bytes = path_read(Path.read_bytes, 'bytes')
        Path.read_text = path_read(Path.read_text, 'chars')
        init, member_open, testzip = zipfile.ZipFile.__init__, zipfile.ZipFile.open, zipfile.ZipFile.testzip

        @functools.wraps(init)
        def archive_init(archive, file, mode='r', *args, **kwargs):
            if mode != 'r':
                return init(archive, file, mode, *args, **kwargs)
            identity, category = observer.archive_identity(file)
            with observer.measure('archive_open', category):
                init(archive, file, mode, *args, **kwargs)
            archive._content_profile_archive = identity
            archive._content_profile_kind = category

        @functools.wraps(member_open)
        def archive_member(archive, name, mode='r', *args, **kwargs):
            if mode != 'r' or not hasattr(archive, '_content_profile_archive'):
                return member_open(archive, name, mode, *args, **kwargs)
            name_text = name.filename if isinstance(name, zipfile.ZipInfo) else name
            category = kind(name_text, 'member')
            with observer.measure('member_open', category):
                stream = member_open(archive, name, mode, *args, **kwargs)
            identity = token(archive._content_profile_archive + '/' + stream.name, observer.key)
            member = observer.members[identity, category]
            member['opens'] += 1
            stream._content_profile_member = (identity, category, member)
            return stream

        @functools.wraps(testzip)
        def archive_check(archive):
            with observer.measure('archive_check', getattr(archive, '_content_profile_kind', 'zip')):
                return testzip(archive)

        def member_read(original):
            @functools.wraps(original)
            def read(stream, *args, **kwargs):
                member = getattr(stream, '_content_profile_member', None)
                if member is None or getattr(observer.frames, 'member_stream', None) is stream:
                    return original(stream, *args, **kwargs)
                previous = getattr(observer.frames, 'member_stream', None)
                observer.frames.member_stream = stream
                try:
                    with observer.measure('member_read', member[1]) as frame:
                        result = original(stream, *args, **kwargs)
                        frame['bytes'] = result if isinstance(result, int) else len(result)
                        member[2]['reads'] += 1
                        if frame['bytes'] and not getattr(stream, '_content_profile_consumed', False):
                            member[2]['read_streams'] += 1
                            stream._content_profile_consumed = True
                        return result
                finally:
                    observer.frames.member_stream = previous
            return read

        zipfile.ZipFile.__init__ = archive_init
        zipfile.ZipFile.open = archive_member
        zipfile.ZipFile.testzip = archive_check
        # ZipFile.read calls open then ZipExtFile.read. Do not wrap it again.
        for name in ('read', 'read1', 'readinto', 'readinto1', 'readline'):
            setattr(zipfile.ZipExtFile, name, member_read(getattr(zipfile.ZipExtFile, name)))

        def buffer_operation(original, operation, category, output=False):
            @functools.wraps(original)
            def call(*args, **kwargs):
                with observer.measure(operation, category) as frame:
                    result = original(*args, **kwargs)
                    data = args[0] if args else kwargs.get('data', b'')
                    frame['bytes'] = len(result) if output else memoryview(data).nbytes
                    return result
            return call

        class Inflater:
            def __init__(self, wrapped):
                self._wrapped = wrapped
                self.decompress = buffer_operation(wrapped.decompress, 'decompress', 'stream', output=True)
                self.flush = buffer_operation(wrapped.flush, 'decompress', 'stream_flush', output=True)

            def __getattr__(self, name):
                return getattr(self._wrapped, name)

            def copy(self):
                return Inflater(self._wrapped.copy())

        decompressobj = zlib.decompressobj

        @functools.wraps(decompressobj)
        def inflater(*args, **kwargs):
            return Inflater(decompressobj(*args, **kwargs))

        zlib.decompressobj = inflater
        zlib.decompress = buffer_operation(zlib.decompress, 'decompress', 'buffer', output=True)

        # zipfile looks up the function on zlib; other previously imported aliases are not patched.
        for name in hashlib.algorithms_guaranteed:
            setattr(hashlib, name, buffer_operation(getattr(hashlib, name), 'hash', 'buffer'))

        new_hash = hashlib.new

        @functools.wraps(new_hash)
        def hash_new(name, data=b'', **kwargs):
            with observer.measure('hash', 'buffer') as frame:
                result = new_hash(name, data, **kwargs)
                frame['bytes'] = memoryview(data).nbytes
                return result

        hashlib.new = hash_new
        file_digest = hashlib.file_digest

        class HashInput:
            def __init__(self, file, frame):
                self.file = file
                self.frame = frame

            def __getattr__(self, name):
                method = getattr(self.file, name)
                if name == 'readinto':
                    return self._readinto(method)
                if name == 'getbuffer':
                    return self._getbuffer(method)
                return method

            def _readinto(self, method):
                def counted(buffer):
                    count = method(buffer)
                    if count is not None:
                        self.frame['bytes'] += count
                    return count
                return counted

            def _getbuffer(self, method):
                def counted():
                    result = method()
                    self.frame['bytes'] += result.nbytes
                    return result
                return counted

        @functools.wraps(file_digest)
        def hash_file(file, digest, /, **kwargs):
            member = getattr(file, '_content_profile_member', None)
            category = member[1] if member else kind(getattr(file, 'name', None))
            with observer.measure('file_hash', category) as frame:
                # Count the bytes fed to the digest without an extra read or exposing them.
                frame['bytes'] = 0
                return file_digest(HashInput(file, frame), digest, **kwargs)

        hashlib.file_digest = hash_file

    def install_processes(self):
        observer = self
        popen = subprocess.Popen
        original = popen.__init__
        signature = inspect.signature(original)

        @functools.wraps(original)
        def start(child, *args, **kwargs):
            bound = signature.bind(child, *args, **kwargs)
            values = bound.arguments
            category, executable = command_kind(values['args'], values.get('executable'), values.get('shell'))
            test_id, phase = observer.attribution
            record = dict(id=uuid4().hex, parent_id=observer.process_id, category=category,
                          executable=executable, test_id=test_id, phase=phase, start_ns=perf_counter_ns(),
                          elapsed_ns=None, returncode=None)
            observer.subprocesses.append(record)
            child._content_profile_child = record
            env = values.get('env')
            env = dict(os.environ if env is None else env)
            # POSIX supports explicit bytes mappings; preserve their key/value type.
            def put(name, value):
                env.pop(name, None)
                env.pop(os.fsencode(name), None)
                if value is not None:
                    env[name] = value

            if executable in ('python', 'bedrock-port'):
                path = env.get('PYTHONPATH', env.get(b'PYTHONPATH', ''))
                paths = os.fsdecode(path).split(os.pathsep) if path else []
                if observer.directory not in paths:
                    paths.insert(0, observer.directory)
                put('PYTHONPATH', os.pathsep.join(paths))
                put(DIRECTORY, observer.directory)
                put(KEY, observer.key.hex())
                put(PROCESS, record['id'])
            else:
                # A Python process launched through an opaque intermediary must not
                # reuse its ancestor's observer ID and overwrite that report.
                for name in (DIRECTORY, KEY, PROCESS):
                    put(name, None)
            put(TEST, record['test_id'])
            put(PHASE, record['phase'])
            values['env'] = env
            if observer.quiet is not None:
                # Only silence inherited descriptors; preserve explicit captures/redirection.
                for channel in ('stdout', 'stderr'):
                    if values.get(channel) is None:
                        values[channel] = observer.quiet
            try:
                original(*bound.args, **bound.kwargs)
            except BaseException:
                record['elapsed_ns'] = perf_counter_ns() - record['start_ns']
                record['launch_error'] = True
                raise

        def observe(original_method):
            @functools.wraps(original_method)
            def finish(child, *args, **kwargs):
                try:
                    return original_method(child, *args, **kwargs)
                finally:
                    record = getattr(child, '_content_profile_child', None)
                    if record and child.returncode is not None and record['returncode'] is None:
                        record['elapsed_ns'] = perf_counter_ns() - record['start_ns']
                        record['returncode'] = child.returncode
            return finish

        popen.__init__ = start
        for name in ('wait', 'poll', '_internal_poll'):
            setattr(popen, name, observe(getattr(popen, name)))

    def install(self):
        self.install_io()
        self.install_processes()

    def report(self):
        return {
            'operations': [dict(process_id=self.process_id, test_id=test, phase=phase, operation=op,
                                kind=category, **stats)
                           for (test, phase, op, category), stats in self.operations.items()],
            'members': [dict(id=identity, kind=category, **stats)
                        for (identity, category), stats in self.members.items()],
            'subprocesses': self.subprocesses,
        }


def install_child():
    directory, process_id, key = (os.environ.get(name) for name in (DIRECTORY, PROCESS, KEY))
    if not directory or not process_id or not key:
        return
    # Consume this launch's ID. A Python started without our Popen hook must
    # not inherit it and overwrite this process's report.
    os.environ.pop(PROCESS, None)
    observer = Observer(directory, bytes.fromhex(key), process_id,
                        attribution=(os.environ.get(TEST), os.environ.get(PHASE, 'startup')))
    started = Path(directory) / (process_id + '.started')
    finished = Path(directory) / (process_id + '.json')
    observer.install()
    started.touch()

    @atexit.register
    def finalize():
        if os.getpid() == observer.pid:
            finished.write_text(json.dumps(observer.report()), encoding='utf-8')
