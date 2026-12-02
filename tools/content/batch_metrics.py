"""Summarize scoped observed timing metadata without changing its input."""

import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
import sys


MISSING = 'not recorded'
SETUP = ('release_setup', 'tooling_setup')
TIMING = ('command', 'job', 'wait', 'retry')
CATEGORIES = (*SETUP, 'source_investigation', 'repeated_lookup', 'implementation',
              'test_fixture', 'handoff', 'wiring', 'rework', 'validation', 'integration')
COUNTS = ('source_lookups', 'repeated_lookups', 'tests_built', 'fixtures_built', 'fixtures_reused',
          'handoffs', 'wiring_rounds', 'rework', 'validation_runs', 'validation_reruns',
          'exported', 'adapted', 'manual', 'verified', 'accepted')
COMPLEXITY_NUMBERS = ('family', 'behaviors_or_variants', 'dependencies', 'shared_integration_points')
COMPLEXITY = (*COMPLEXITY_NUMBERS, 'source_ambiguity', 'verification_surfaces')


def require(condition):
    if not condition:
        raise ValueError('invalid scoped timing metadata')


def object_with(value, allowed, required=()):
    require(isinstance(value, dict) and set(required) <= value.keys() <= set(allowed))


def unique_object(pairs):
    result = dict(pairs)
    require(len(result) == len(pairs))
    return result


def integer(value, low=0, high=253402300799999):
    return type(value) is int and low <= value <= high


def validate_window(window):
    object_with(window, ('start_ms', 'end_ms', 'events', 'workers', *TIMING), ('start_ms', 'end_ms'))
    start, end = window['start_ms'], window['end_ms']
    require(integer(start) and integer(end) and start < end)
    for key in ('workers', *TIMING):
        intervals = window.get(key, [])
        require(isinstance(intervals, list))
        for pair in intervals:
            require(isinstance(pair, list) and len(pair) == 2)
            require(all(integer(t, start, end) for t in pair) and pair[0] < pair[1])
    events = window.get('events', [])
    require(isinstance(events, list))
    previous = start - 1
    for event in events:
        require(isinstance(event, list) and len(event) == 2)
        timestamp, category = event
        require(integer(timestamp, previous + 1, end) and (category is None or category in CATEGORIES))
        previous = timestamp


def boundary(window):
    return window['start_ms'], window['end_ms']


def cohort(batch):
    return '01-16' if batch <= 16 else '17-31' if batch <= 31 else '32-37'


def validate(payload):
    object_with(payload, ('batches',), ('batches',))
    batches = payload['batches']
    require(isinstance(batches, list) and batches)
    seen = set()
    eras = set()
    for row in batches:
        object_with(row, ('batch', 'kind', 'windows', 'counts', 'complexity'), ('kind', 'windows'))
        kind = row['kind']
        require(kind in (*SETUP, 'gameplay'))
        if kind == 'gameplay':
            key = row.get('batch')
            require(integer(key, 1, 37))
            eras.add(cohort(key))
        else:
            key = kind
            require('batch' not in row and 'complexity' not in row)
        require(key not in seen)
        seen.add(key)
        complexity = row.get('complexity', {})
        object_with(complexity, COMPLEXITY)
        for field in COMPLEXITY_NUMBERS:
            if field in complexity:
                require(integer(complexity[field], int(field == 'family')))
        if 'source_ambiguity' in complexity:
            require(complexity['source_ambiguity'] in ('none', 'resolved', 'unresolved'))
        if 'verification_surfaces' in complexity:
            surfaces = complexity['verification_surfaces']
            require(isinstance(surfaces, list) and all(s in ('static', 'server', 'client') for s in surfaces)
                    and len(surfaces) == len(set(surfaces)))
        counts = row.get('counts', {})
        object_with(counts, COUNTS)
        require(all(integer(n) for n in counts.values()))
        require(kind == 'gameplay' or 'accepted' not in counts)
        windows = row['windows']
        require(isinstance(windows, list) and windows)
        for window in windows:
            validate_window(window)
        ordered = sorted(map(boundary, windows))
        require(all(left[1] <= right[0] for left, right in zip(ordered, ordered[1:])))
    require(len(eras) <= 1 and (not eras or not seen.intersection(SETUP) or eras == {'32-37'}))
    return batches, next(iter(eras), MISSING)


def histogram(intervals):
    """Elapsed milliseconds by concurrency, with half-open interval boundaries."""
    edges = Counter()
    for start, end in intervals:
        edges[start] += 1
        edges[end] -= 1
    active = 0
    elapsed = Counter()
    for timestamp, delta in sorted(edges.items()):
        if active:
            elapsed[active] += timestamp - previous
        active += delta
        previous = timestamp
    return elapsed


def union(intervals):
    return histogram(intervals).total()


def interval_metrics(windows, key):
    observed = sum(key in window for window in windows)
    intervals = [pair for window in windows for pair in window.get(key, [])]
    elapsed = histogram(intervals)
    result = {
        'observed_windows': observed,
        'records': len(intervals) if observed else MISSING,
        'sum_seconds': sum(n * ms for n, ms in elapsed.items()) / 1000 if observed else MISSING,
        'union_seconds': elapsed.total() / 1000 if observed else MISSING,
    }
    if key == 'workers':
        result.update(peak=max(elapsed, default=0) if observed else MISSING,
                      parallel_seconds=sum(ms for n, ms in elapsed.items() if n > 1) / 1000 if observed else MISSING)
    return result


def category_metrics(windows, wall):
    intervals = defaultdict(list)
    workers = [pair for window in windows for pair in window.get('workers', [])]
    for window in windows:
        events = window.get('events', [])
        for (start, category), (end, _) in zip(events, events[1:]):
            if category is not None:
                intervals[category].append((start, end))
    all_categories = [pair for pairs in intervals.values() for pair in pairs]
    covered = union(all_categories)
    by_category = {category: union(pairs) for category, pairs in intervals.items()}
    # Inclusion-exclusion gives wall time shared by a classified interval and any worker.
    worker_overlap = covered + union(workers) - union(all_categories + workers)
    return {
        'seconds': {category: by_category[category] / 1000 if category in by_category else MISSING
                    for category in CATEGORIES},
        'events_observed_windows': sum('events' in window for window in windows),
        'wall_denominator_seconds': wall / 1000,
        'any_category_union_seconds': covered / 1000,
        'category_overlap_seconds': (sum(by_category.values()) - covered) / 1000,
        'unclassified_wall_seconds': (wall - covered) / 1000,
        'worker_overlap_seconds': worker_overlap / 1000 if intervals and any('workers' in w for w in windows) else MISSING,
    }


def summarize(rows):
    if not rows:
        return MISSING
    windows = [window for row in rows for window in row['windows']]
    bounds = list(map(boundary, windows))
    wall = union(bounds)
    counts = {}
    for key in COUNTS:
        values = [row['counts'][key] for row in rows if key in row.get('counts', {})]
        counts[key] = {'total': sum(values) if values else MISSING, 'observed_batches': len(values)}
    return {
        'batch_count': len(rows),
        'window_count': len(windows),
        'wall_seconds': wall / 1000,
        'window_overlap_seconds': (sum(end - start for start, end in bounds) - wall) / 1000,
        'categories': category_metrics(windows, wall),
        'workers': interval_metrics(windows, 'workers'),
        'direct_timing': {key: interval_metrics(windows, key) for key in TIMING},
        'counts': counts,
    }


def report(rows, era):
    gameplay = [row for row in rows if row['kind'] == 'gameplay']
    setups = {kind: [row for row in rows if row['kind'] == kind] for kind in SETUP}
    inclusive = gameplay and all(setups.values())
    return {
        'gameplay_era': era,
        'gameplay_batches': sorted(row['batch'] for row in gameplay),
        'gameplay_only': summarize(gameplay),
        **{kind: summarize(group) for kind, group in setups.items()},
        'inclusive_status': 'observed' if inclusive else MISSING,
        'inclusive': summarize(rows) if inclusive else MISSING,
        'batches': [{
            'kind': row['kind'],
            **({'batch': row['batch'], 'complexity': {
                key: row.get('complexity', {}).get(key, MISSING) for key in COMPLEXITY
            }} if row['kind'] == 'gameplay' else {}),
            'windows': [{key: window[key] for key in ('start_ms', 'end_ms')} for window in row['windows']],
            **summarize([row]),
        } for row in rows],
    }


class MetricsParser(argparse.ArgumentParser):
    def error(self, _message):
        # argparse normally echoes unrecognized arguments, which may be private.
        self.exit(2, 'batch_metrics: expected one scoped timing JSON path; see --help\n')


def main():
    parser = MetricsParser(prog='batch_metrics', description=__doc__, allow_abbrev=False)
    parser.add_argument('metadata', help='path to a scoped timing JSON file (see BATCH_METRICS.md)')
    args = parser.parse_args()
    try:
        data = json.loads(Path(args.metadata).read_text(encoding='utf-8'), object_pairs_hook=unique_object)
        rows, era = validate(data)
    except (OSError, ValueError, RecursionError):
        print('batch_metrics: invalid scoped timing metadata', file=sys.stderr)
        return 2
    print(json.dumps(report(rows, era), indent=2))
    return 0


if __name__ == '__main__':
    sys.exit(main())
