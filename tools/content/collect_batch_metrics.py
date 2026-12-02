"""Project local Pi timing metadata into explicit batch measurement windows."""

from collections import defaultdict
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import re
import sys

from batch_metrics import MetricsParser, TIMING, integer, object_with, require, unique_object, validate


EPOCH = datetime(1970, 1, 1, tzinfo=timezone.utc)
TOKEN = re.compile(r'[a-z0-9]+(?:-[a-z0-9]+)*')
TASK_NAME = re.compile(r'([a-z0-9]{8,9})-[a-z0-9]+-[a-z0-9]+\.json')
TERMINAL_JOBS = ('exited', 'failed', 'cancelled', 'timed_out')


def token(value):
    require(isinstance(value, str) and len(value) <= 80 and TOKEN.fullmatch(value))
    return value


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'), object_pairs_hook=unique_object)


def records(path):
    with path.open(encoding='utf-8') as stream:
        for line in stream:
            if not line.endswith('\n'):
                break  # Ignore an in-flight append, never a malformed committed row.
            row = json.loads(line)
            require(isinstance(row, dict))
            yield row


def stamp(value):
    if not isinstance(value, str) or not value.endswith('Z'):
        return None
    try:
        elapsed = datetime.fromisoformat(value[:-1] + '+00:00') - EPOCH
    except ValueError:
        return None
    return elapsed // (datetime.resolution * 1000)


def at(path, folder):
    return path.suffix == '.jsonl' and path.parent == folder and path.resolve() == path


def workspace(header, cwd):
    value = header.get('cwd')
    return isinstance(value, str) and Path(value).resolve() == cwd


def tasks(agent, session, cwd, lower, upper):
    folder = agent / 'gentle-agents' / 'tasks'
    require(folder.resolve() == folder)
    for path in sorted(folder.glob('*.json')):
        match = TASK_NAME.fullmatch(path.name)
        if not match or not lower <= int(match[1], 36) < upper:
            continue  # Filename embeds createdAt; do not open historical task records.
        require(path.resolve() == path)
        row = read_json(path)['task']
        if row.get('parentSessionId') != session or not workspace(row, cwd):
            continue
        created = row.get('createdAt')
        require(row.get('id') == path.stem and created == int(match[1], 36))
        started, ended = row.get('startedAt'), row.get('endedAt')
        require((started is None or integer(started, created))
                and (ended is None or integer(ended, started or created)))
        child = row.get('sessionPath')
        if child is not None:
            require(isinstance(child, str))
            child = Path(child)
            require(at(child, agent / 'gentle-agents' / 'sessions'))
        yield path.stem, (created, started, ended, child)


def markers(path):
    document = read_json(path)
    keys = ('parent_session', 'request_entry', 'first_gameplay_task', 'batches')
    object_with(document, keys, keys)
    session, request, launch = (token(document[key]) for key in keys[:3])
    rows, era = validate({'batches': document['batches']})
    require(era == '32-37')
    windows = [(row, window) for row in rows for window in row['windows']]
    for _, window in windows:
        # Direct timings come from the trace, not preloaded values in the marker file.
        require(not window.keys() & {'workers', *TIMING})
    return session, request, launch, rows, windows


def result_span(message):
    end, duration = message.get('timestamp'), message.get('durationMs')
    if integer(end) and integer(duration, 1, end):
        return end - duration, end
    return None


def nested_job(container):
    details = container.get('details')
    job = details.get('gentleJobs') if isinstance(details, dict) else None
    if isinstance(job, dict) and isinstance(job.get('jobId'), str):
        return job
    return {}


def trace_spans(trace, ranges, scope, emit):
    """Project allowlisted timing fields only; never inspect message content or arguments."""
    launches = {}
    for row in trace:
        message = row.get('message')
        if row.get('type') == 'message' and isinstance(message, dict) and message.get('role') == 'toolResult':
            name = message.get('toolName')
            end = message.get('timestamp')
            if name == 'bash_background' and integer(end) and any(lo <= end < hi for lo, hi in ranges):
                job = nested_job(message)
                if job:
                    launches[job['jobId']] = end
            span = result_span(message)
            target = next((r for r in ranges if span and r[0] <= span[0] < span[1] <= r[1]), None)
            if target:
                emit('tool', span, scope)
                if name == 'bash':
                    emit('command', span, scope)
        elif row.get('customType') == 'gentle-jobs.notice':
            job = nested_job(row)
            if job.get('status') not in TERMINAL_JOBS:
                continue
            start, end = launches.pop(job.get('jobId'), None), stamp(row.get('timestamp'))
            if start is not None and end is not None and any(lo <= start < end <= hi for lo, hi in ranges):
                emit('job', (start, end), scope)


def collect(marker_path):
    session, request, launch, rows, windows = markers(marker_path)
    lower = min(window['start_ms'] for _, window in windows)
    upper = max(window['end_ms'] for _, window in windows)
    agent = Path(os.environ['PI_CODING_AGENT_DIR']).resolve(strict=True)
    current = Path(os.environ['PI_SESSION_FILE']).resolve(strict=True)
    cwd = Path.cwd().resolve()
    bucket = '--' + str(cwd).lstrip('/\\').replace(':', '-').replace('/', '-').replace('\\', '-') + '--'
    parent_folder = agent / 'sessions' / bucket
    child_folder = agent / 'gentle-agents' / 'sessions'
    require(at(current, parent_folder) or at(current, child_folder))
    related = dict(tasks(agent, session, cwd, lower, upper))
    if at(current, parent_folder):
        parent = current
    else:
        # The invoking worker can be newer than the provisional measurement cutoff.
        # Only use its task metadata as an identity check, not as measurement evidence.
        require(any(child == current for _, _, _, child in related.values())
                or any(child == current for _, _, _, child in tasks(agent, session, cwd, upper, 253402300800000)))
        candidates = list(parent_folder.glob(f'*_{session}.jsonl'))
        require(len(candidates) == 1 and at(candidates[0], parent_folder))
        parent = candidates[0]
    source = records(parent)
    header = next(source)
    require(header.get('type') == 'session' and header.get('id') == session and workspace(header, cwd))
    request_row = next((row for row in source if row.get('id') == request), {})
    require(request_row.get('type') == 'message' and request_row.get('message', {}).get('role') == 'user'
            and stamp(request_row.get('timestamp')) == lower)
    launch_ids = [key for key in related if key == launch or key.startswith(launch + '-')]
    require(len(launch_ids) == 1)
    first_gameplay = related[launch_ids[0]][0]
    release = next((row for row in rows if row['kind'] == 'release_setup'), None)
    require(release is not None and min(w['start_ms'] for w in release['windows']) == lower
            and min(w['start_ms'] for r, w in windows if r.get('batch') == 32) == first_gameplay
            and all(w['end_ms'] <= first_gameplay if r['kind'] != 'gameplay' else w['start_ms'] >= first_gameplay
                    for r, w in windows))
    # In overlapping windows the earlier start owns the shared portion.
    windows.sort(key=lambda item: item[1]['start_ms'])
    tool_spans = {'parent': [], 'worker': []}

    def emit(key, span, scope):
        start, end = span
        for _, window in windows:
            if window['start_ms'] <= start < end <= window['end_ms']:
                if key == 'tool':
                    tool_spans[scope].append(span)
                else:
                    window.setdefault(key, []).append(span)
                break

    trace_spans(source, [(lower, upper)], 'parent', emit)
    child_ranges = defaultdict(list)
    for _, started, ended, child in related.values():
        if started is None:
            continue
        if ended is not None:
            # Split worker elapsed time, not command/job records. Advance only
            # through owned portions so gaps do not count and overlap stays unique.
            cursor = started
            for _, window in windows:
                left = max(cursor, window['start_ms'])
                right = min(ended, window['end_ms'])
                if left < right:
                    window.setdefault('workers', []).append((left, right))
                    cursor = right
        if child is not None:
            child_ranges[child].append((started, ended if ended is not None else upper))
    for child, ranges in child_ranges.items():
        source = records(child)
        header = next(source)
        require(header.get('type') == 'session' and workspace(header, cwd))
        trace_spans(source, ranges, 'worker', emit)
    return {'batches': rows}, tool_spans


def main():
    parser = MetricsParser(prog='collect_batch_metrics', description=__doc__, allow_abbrev=False)
    parser.add_argument('markers', help='explicit local measurement markers; see BATCH_METRICS.md')
    parser.add_argument('--tool-spans', action='store_true', help='emit sanitized parent/worker tool spans instead')
    args = parser.parse_args()
    try:
        snapshot, tool_spans = collect(Path(args.markers))
    except (OSError, ValueError, KeyError, TypeError, AttributeError, StopIteration, RecursionError, RuntimeError):
        print('collect_batch_metrics: invalid or unavailable scoped timing evidence', file=sys.stderr)
        return 2
    print(json.dumps(tool_spans if args.tool_spans else snapshot, indent=2))
    return 0


if __name__ == '__main__':
    sys.exit(main())
