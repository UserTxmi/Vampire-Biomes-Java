"""Assemble a local batch closeout manifest from observed evidence."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import sys
from xml.etree import ElementTree
from zipfile import BadZipFile, ZipFile


TEXT_FIELDS = ('batch', 'family', 'revision', 'toolkit_version', 'scope', 'progress_credit')
CHECKS = ('python', 'gametest', 'client', 'family-report', 'export-family')
RESOURCE_ROOTS = ('assets/', 'data/')


def require(condition, message):
    if not condition:
        raise ValueError(message)


def field(obj, key):
    require(isinstance(obj, dict), f'expected an object containing {key}')
    require(key in obj, f'missing field: {key}')
    return obj[key]


def label(value, name):
    require(isinstance(value, str) and value.strip(), f'{name} must be nonempty text')
    return value


def items(value, name, *, allow_empty=False):
    qualifier = '' if allow_empty else 'nonempty '
    require(isinstance(value, list) and (value or allow_empty), f'{name} must be a {qualifier}list')
    return value


def labels(value, name, *, allow_empty=False):
    return [label(entry, name) for entry in items(value, name, allow_empty=allow_empty)]


def digest(stream):
    return hashlib.file_digest(stream, 'sha256').hexdigest()


def evidence_path(root, name):
    path = root / label(name, 'evidence path')
    require(path.is_file(), f'missing evidence file: {name}')
    return path


def file_record(root, name):
    with evidence_path(root, name).open('rb') as stream:
        return {'path': name, 'sha256': digest(stream)}


def zip_record(root, name, source_members=None):
    with evidence_path(root, name).open('rb') as stream:
        fingerprint = {'path': name, 'sha256': digest(stream)}
        try:
            with ZipFile(stream) as archive:
                files = [entry.filename for entry in archive.infolist() if not entry.is_dir()]
                require(files, f'empty ZIP: {name}')
                require(len(files) == len(set(files)), f'duplicate member in ZIP: {name}')
                if source_members is not None:
                    for member in source_members:
                        require(member in files, f'missing source member: {member}')
                    selected = source_members
                else:
                    # Validate the artifact, including classes, even though the delta only covers resources.
                    require(archive.testzip() is None, f'invalid ZIP: {name}')
                    selected = [member for member in files if member.startswith(RESOURCE_ROOTS)]
                hashes = {}
                for member in selected:
                    with archive.open(member) as content:
                        hashes[member] = digest(content)
        except (BadZipFile, NotImplementedError, RuntimeError) as exc:
            raise ValueError(f'invalid ZIP: {name}') from exc
    return fingerprint, hashes


def resource_delta(before, after):
    return {
        'added': {name: after[name] for name in after.keys() - before.keys()},
        'removed': {name: before[name] for name in before.keys() - after.keys()},
        'changed': {name: {'before': before[name], 'after': after[name]}
                    for name in before.keys() & after.keys() if before[name] != after[name]},
    }


def output_records(root, spec):
    outputs = {}
    for kind in ('manual', 'emitted'):
        key = f'outputs.{kind}'
        outputs[kind] = []
        for index, entry in enumerate(items(field(spec, kind), key, allow_empty=True)):
            path = f'{key}[{index}]'
            record = {'output': label(field(entry, 'output'), f'{path}.output')}
            if kind == 'emitted':
                record['use'] = label(field(entry, 'use'), f'{path}.use')
            record['evidence'] = [file_record(root, name)
                                  for name in labels(field(entry, 'evidence'), f'{path}.evidence')]
            outputs[kind].append(record)
    require(any(outputs.values()), 'outputs must record at least one manual or emitted result')
    return outputs


def read_log(root, attempt, channel):
    return (root / attempt[channel]['path']).read_text(encoding='utf-8-sig')


def expected_count(spec, check):
    count = field(spec, 'expected_tests')
    require(type(count) is int and count > 0, f'{check}.expected_tests must be a positive integer')
    return count


def python_result(root, spec, latest):
    count = expected_count(spec, 'python')
    logs = [read_log(root, latest, channel).strip() for channel in ('stdout', 'stderr') if channel in latest]
    text = '\n'.join(logs)
    summary = r'^Ran (\d+) tests? in \d+(?:\.\d+)?s$'
    require(re.findall(summary, text, re.MULTILINE) == [str(count)]
            and any(re.search(summary + r'\n\s*OK\Z', log, re.MULTILINE) for log in logs)
            and not re.search(r'^FAILED\b|^OK \(', text, re.MULTILINE),
            f'python: expected {count} tests and an unqualified OK')
    return {'tests': count}


def gametest_result(root, spec, latest):
    count = expected_count(spec, 'gametest')
    cases = labels(field(spec, 'required_cases'), 'gametest.required_cases')
    require('results' in latest, 'gametest: latest attempt needs results XML')
    xml = ElementTree.parse(root / latest['results']['path']).getroot()
    tests = list(xml.iter('testcase'))
    names = {entry.get('name') for entry in tests}
    require(xml.tag in ('testsuite', 'testsuites') and len(tests) == count
            and None not in names and '' not in names and set(cases) <= names
            and not any(node.tag in ('failure', 'error', 'skipped') for node in xml.iter())
            and all(node.get(key, '0') == '0' for node in xml.iter()
                    if node.tag in ('testsuite', 'testsuites') for key in ('errors', 'failures', 'skipped'))
            and all('tests' not in node.attrib or node.get('tests') == str(len(list(node.iter('testcase'))))
                    for node in xml.iter() if node.tag in ('testsuite', 'testsuites')),
            f'gametest: expected {count} passing tests including all required cases')
    return {'tests': count, 'required_cases': cases}


def client_result(root, spec, latest):
    markers = labels(field(spec, 'markers'), 'client.markers')
    require('stdout' in latest, 'client: latest attempt needs stdout')
    lines = read_log(root, latest, 'stdout').splitlines()
    for marker in markers:
        require(any(line == marker or line.endswith(']: ' + marker) for line in lines),
                f'client: missing marker: {marker}')
    return {'markers': markers}


def toolkit_result(root, check, latest):
    require('stdout' in latest, f'{check}: latest attempt needs stdout')
    stdout = read_log(root, latest, 'stdout').strip()
    require(stdout, f'{check}: empty stdout')
    # Keep Toolkit output verbatim in its evidence file. The normalized result
    # describes completion of the bounded invocation, not native gameplay parity.
    try:
        output = json.loads(stdout)
    except json.JSONDecodeError:
        return
    if isinstance(output, dict):
        status = output.get('status')
        require(status not in ('partial', 'failed', 'error'), f'{check}: stdout reports {status}')


def check_record(root, name, spec):
    attempts = []
    for entry in items(field(spec, 'attempts'), f'checks.{name}.attempts'):
        command = label(field(entry, 'command'), f'{name}.command')
        exit_code = field(entry, 'exit_code')
        require(type(exit_code) is int, f'{name}.exit_code must be an integer')
        attempt = {'command': command, 'exit_code': exit_code}
        for channel in ('stdout', 'stderr', 'results'):
            if channel in entry:
                attempt[channel] = file_record(root, entry[channel])
        require(attempt.keys() & {'stdout', 'stderr', 'results'}, f'{name}: attempt needs observed evidence')
        if 'result' in entry:
            attempt['result'] = label(entry['result'], f'{name}.result')
        attempts.append(attempt)
    latest = attempts[-1]
    require(latest['exit_code'] == 0, f'{name}: latest attempt exited with {latest["exit_code"]}')
    if 'result' in latest or name in ('family-report', 'export-family'):
        require(latest.get('result') == 'complete', f'{name}: latest result must be complete')
    if name == 'python':
        observed = python_result(root, spec, latest)
    elif name == 'gametest':
        observed = gametest_result(root, spec, latest)
    elif name == 'client':
        observed = client_result(root, spec, latest)
    else:
        toolkit_result(root, name, latest)
        observed = {}
    return {'attempts': attempts, **observed}


def recipe_export_exception(document, member, delta):
    error = 'export-family: source must declare a shapeless crafting recipe'
    try:
        recipe = document['minecraft:recipe_shapeless']
        identifier = recipe['description']['identifier']
        require(isinstance(identifier, str) and re.fullmatch(r'[a-z0-9_.-]+:[a-z0-9_./-]+', identifier)
                and isinstance(recipe['tags'], list) and 'crafting_table' in recipe['tags']
                and isinstance(recipe['ingredients'], list) and recipe['ingredients']
                and isinstance(recipe['result'], dict) and recipe['result'], error)
    except (KeyError, TypeError, AttributeError) as exc:
        raise ValueError(error) from exc
    namespace, path = identifier.split(':')
    prefix = f'data/{namespace}'
    allowed = {f'{prefix}/recipe/{path}.json', f'{prefix}/advancement/recipes/misc/{path}.json'}
    require(f'{prefix}/recipe/{path}.json' in delta['added'] and delta['added'].keys() <= allowed
            and not delta['changed'] and not delta['removed'],
            'export-family: recipe exception requires a matching recipe-only resource delta')
    return {'source_member': member, 'kind': 'recipe', 'recipe_id': identifier}


def export_exception(root, source, members, spec, delta):
    require('attempts' not in spec, 'export-family: non-applicability cannot replace recorded attempts')
    exception = field(spec, 'not_applicable')
    member = label(field(exception, 'source_member'), 'export-family.source_member')
    require(member in members, 'export-family: non-applicability requires a recorded source member')
    kind = exception.get('kind', 'built_in_cross')
    require(kind in ('built_in_cross', 'recipe'), 'export-family: unknown non-applicability kind')
    with ZipFile(root / source) as archive:
        document = json.loads(archive.read(member))
    if kind == 'recipe':
        return {'not_applicable': recipe_export_exception(document, member, delta)}
    geometry = 'minecraft:geometry.cross'
    error = 'export-family: source must declare only built-in cross geometry'
    try:
        block = document['minecraft:block']
        require(block['components']['minecraft:geometry'] == geometry and not block.get('permutations'), error)
    except (KeyError, TypeError, AttributeError) as exc:
        raise ValueError(error) from exc
    return {'not_applicable': {'source_member': member, 'geometry': geometry}}


def assemble(inputs):
    spec = json.loads(inputs.read_text(encoding='utf-8-sig'))
    root = inputs.resolve().parent
    manifest = {key: label(field(spec, key), key) for key in TEXT_FIELDS}
    manifest['limitations'] = labels(field(spec, 'limitations'), 'limitations', allow_empty=True)
    members = labels(field(spec, 'source_members'), 'source_members')
    manifest['source'], manifest['source_members'] = zip_record(root, field(spec, 'source'), members)
    manifest['baseline'], before = zip_record(root, field(spec, 'baseline'))
    manifest['candidate'], after = zip_record(root, field(spec, 'candidate'))
    manifest['resource_delta'] = resource_delta(before, after)
    manifest['outputs'] = output_records(root, field(spec, 'outputs'))
    checks = field(spec, 'checks')
    manifest['checks'] = {}
    for name in CHECKS:
        check = field(checks, name)
        if name == 'export-family' and isinstance(check, dict) and 'not_applicable' in check:
            record = export_exception(root, manifest['source']['path'], members, check, manifest['resource_delta'])
        else:
            record = check_record(root, name, check)
        manifest['checks'][name] = record
    return {'status': 'closed', **manifest}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('inputs', type=Path, help='JSON closeout inputs (see BATCH_EVIDENCE.md)')
    args = parser.parse_args()
    try:
        manifest = assemble(args.inputs)
    except (OSError, ValueError, ElementTree.ParseError) as exc:
        print(f'batch evidence: {exc}', file=sys.stderr)
        return 1
    print(json.dumps(manifest, indent=2, sort_keys=True))
    return 0


if __name__ == '__main__':
    sys.exit(main())
