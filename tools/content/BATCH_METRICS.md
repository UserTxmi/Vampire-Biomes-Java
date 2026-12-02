# Batch timing metrics

Run from the worktree root:

```sh
python -B tools/content/batch_metrics.py path/to/scoped-timing.json
python -B tests/content/test_batch_metrics.py
```

The CLI reads only the supplied UTF-8 JSON file, writes a JSON summary to stdout,
and does not change its input or create artifacts. It rejects invalid metadata
with exit 2 and no partial report. Prepare the file from observed timing evidence.
Do not supply raw sessions, logs, prompts, commands, paths to evidence, actor IDs,
or credentials. The schema accepts only fixed labels and numeric metadata; use a
non-sensitive numeric family code from your own consistent index across cohorts.
Retain the original evidence and the family-code mapping separately.

## Collect timing from the current Pi session

From the same worktree and parent session (or one of its attached workers):

```sh
python -B tools/content/collect_batch_metrics.py .local/toolkit-v080/measurement/markers.json > .local/toolkit-v080/measurement/provisional.json
python -B tools/content/batch_metrics.py .local/toolkit-v080/measurement/provisional.json
python -B tests/content/test_collect_batch_metrics.py
```

The collector reads `PI_SESSION_FILE` and `PI_CODING_AGENT_DIR`. Its local marker
file adds `parent_session` (Pi session ID), `request_entry` (the user message's
entry ID), and `first_gameplay_task` (the task ID or its unique launch prefix)
above the `batches` array described below. The collector verifies that release
setup starts at the user entry timestamp and that Batch 32 starts at task
`mx6f73r5`'s creation timestamp for this snapshot. It follows only task/session
records linked to that parent and worktree. It does not classify by reading
prompt text or tool payloads. The emitted JSON contains no trace IDs, command
strings, paths, raw prompts, or tool results. Pass `--tool-spans` to inspect the
sanitized `[start_ms, end_ms]` intervals by parent versus worker instead of
emitting the aggregator input.

At closure, extend Batch 32 to an **observed** end, and add separate windows if
there were inactive periods. The provisional end is the original gameplay
worker's recorded completion; it is not batch acceptance or proof that the
batch is closed. Add rows for Batches 33–37 using observed starts and ends; omit
unverified counts and complexity fields. Keep the initial start markers and
setup windows unchanged unless the original evidence warrants a correction.
Tool, command and job records must fit wholly inside an explicit window and go
to the earliest starting window that contains them. Completed worker spans use
started/ended task metadata and are clipped at observed window boundaries. For
each worker span the earliest starting window gets any shared portion (ties
follow marker order); gaps are excluded. Separate concurrent workers still count
separately. Worker `records` counts emitted segments, not distinct tasks. An
open task does not get an invented end. If collection fails, do not use the
redirected file as a report.

Tool intervals use recorded completion time minus recorded duration. `command`
only covers direct foreground `bash` results: nested tools with durations but
no absolute timestamps cannot safely be placed. `job` uses a background launch
acknowledgment to its matching completion notice in the same trace; it measures
that observed interval, not process CPU time. Wait and retry stay `not recorded`
without independent evidence. Categories, accepted counts, and complexity are
not inferred from tool names or payloads; add explicit event markers or counts
only where warranted by evidence.

## Input

```json
{
  "batches": [
    {
      "kind": "gameplay",
      "batch": 32,
      "complexity": {
        "family": 4,
        "behaviors_or_variants": 2,
        "dependencies": 1,
        "shared_integration_points": 0,
        "source_ambiguity": "resolved",
        "verification_surfaces": ["static", "server"]
      },
      "windows": [
        {
          "start_ms": 1700000000000,
          "end_ms": 1700000060000,
          "events": [[1700000000000, "source_investigation"], [1700000030000, null]],
          "workers": [[1700000030000, 1700000060000]],
          "command": [[1700000050000, 1700000060000]],
          "retry": []
        }
      ],
      "counts": {"source_lookups": 1, "fixtures_reused": 1, "accepted": 1}
    }
  ]
}
```

- Use one row per gameplay batch and at most one row each for `release_setup`
  and `tooling_setup`. Setup uses the same window format but has no `batch`,
  `complexity`, or `accepted` count. Use one gameplay era per file: 01–16
  (Toolkit 0.7.3 period), 17–31 (0.7.4-era workflow, not necessarily tool use in
  every batch), or 32–37 (0.8.0). Only 32–37 can be combined with this release's
  setup. The report lists actual batch numbers even if the era is incomplete.
- Use explicit nonempty, half-open windows with UTC Unix epoch timestamps in
  integer milliseconds. Windows within one row cannot overlap; windows between
  rows can. Split observed windows at offline gaps; never represent an overnight
  gap by joining two timestamped work sessions. There is no inference from job
  numbers, Git dates, or file modification timestamps.
- Events within a window must be strictly time-ordered. A labeled event assigns
  the time to the *next* event in that window to its category; use `null` for
  a boundary with no category. The first and last events do not extend to window
  edges. Categories are `release_setup`, `tooling_setup`, `source_investigation`,
  `repeated_lookup`, `implementation`, `test_fixture`, `handoff`, `wiring`,
  `rework`, `validation`, and `integration`. These are proxies, not a claim of
  continuous effort or exact command runtime.
- `workers`, `command`, `job`, `wait`, and `retry` are optional lists of observed
  `[start_ms, end_ms]` intervals entirely within that window. They can overlap;
  do not enter the same observed record twice within a timing dimension. Enter
  `[]` only for observed absence and omit any field not measured. Do not derive
  direct intervals from categories or infer waiting from command gaps. For a
  record spanning a window boundary, delimit the measurement window to contain
  it, or leave that timing unavailable rather than count fragments as records.
- Optional counts are `source_lookups`, `repeated_lookups`, `tests_built`,
  `fixtures_built`, `fixtures_reused`, `handoffs`, `wiring_rounds`, `rework`,
  `validation_runs`, `validation_reruns`, `exported`, `adapted`, `manual`,
  `verified`, and `accepted`. These are nonnegative integers transcribed from
  evidence, never calculated from event labels. Record an observed zero as 0;
  omit unavailable counts. Apply the audit's counting rules before transcribing
  historical values; a fixture, runtime run, and verified behavior are different
  units. Export, adaptation, and verified output may refer to the same item.
- Complexity fields are independently optional. Use a positive integer family
  code, nonnegative behavior/variant, dependency, and shared-integration counts,
  `none`, `resolved`, or `unresolved` for source ambiguity, and a list of required
  `static`, `server`, and/or `client` surfaces without repetitions. Missing fields
  are `not recorded`; an explicit empty list describes no required surfaces.

## Reading the report

- `wall_seconds` is the union of observed windows. `window_overlap_seconds` is
  the sum of window lengths minus their union (time counted again by overlapping
  windows). No time outside explicit windows is charged. `gameplay_only` excludes
  all setup; `inclusive` is available only when gameplay and both setup entries
  have windows and unions all three sets. One setup entry may have multiple
  windows. This does not imply the six-batch cohort is complete.
- Worker sum counts each observed interval; union counts elapsed time with any
  observed worker; parallel seconds count elapsed time with two or more workers;
  peak is simultaneous intervals. For each direct timing dimension the report
  also gives record count, sum and union. Never add worker, category, or direct
  timing totals to wall: they describe potentially overlapping views of it.
  `observed_windows` / `window_count` discloses coverage; recorded totals may be
  partial. Shared intervals should be entered only once per dimension, in the
  row that owns the evidence, or their sum and concurrency will overcount.
- Category seconds are union per label. `any_category_union_seconds` counts
  classified elapsed wall once; `category_overlap_seconds` is the category sum
  minus that union. `unclassified_wall_seconds` is the rest of the wall
  denominator, not measured idle. `worker_overlap_seconds` is the intersection
  of classified and recorded worker intervals where both kinds are available.
  `events_observed_windows` / `window_count` shows event coverage, not complete
  classification. Missing category time is `not recorded`, not zero.
- Each count reports `observed_batches` out of `batch_count` rows in its summary
  (including setup rows in the inclusive summary). For accepted work use the
  gameplay count denominator only. Do not divide partially observed counts by
  whole-cohort wall and call the result throughput. Group actual batch reports
  by the complexity fields above, explain outliers/unmatched and unknown work,
  and compare only where metric definitions, coverage, and denominators match.

## Historical baseline

The supplied Batches 26–31 summary is 9,730 s wall, 14,025.278 s worker sum,
8,180.569 s worker union, 30 accepted, peak 3, and 463 s integration. The focused
suite reproduces those totals with **invented** intervals as an arithmetic
regression. It does not recover six historical windows, prove what the original
integration denominator was, or justify a historical productivity delta. The
actual audit metric sheet and surviving evidence are required to cross-check
historical cohorts before comparison; until then, comparable values and effects
are `not recorded`.
