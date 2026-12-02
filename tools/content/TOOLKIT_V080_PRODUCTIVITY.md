# Toolkit v0.8.0 productivity measurement

**Batches 32–37 closed in 9,417.047 s of uninterrupted elapsed time, 312.953 s (3.2%) less than Batches 26–31.** Charging the one-time setup makes the uninterrupted span 10,135.954 s, 405.954 s (4.2%) more than the historical span. These are descriptive differences between six-batch cohorts with different work and verification loads, not estimates of the Toolkit's effect.

## Boundaries and timing

All durations are seconds. The historical measurement is the six-batch slice **26–31**, not the full 17–31 workflow era. The 01–16 Toolkit 0.7.3 period and 17–31 0.7.4-era workflow remain separate; neither period is represented by an invented total. The earlier audit's 26–31 wall uses the prior close to the final commit; the current analogue starts at observed Batch 32 intake and ends at the Batch 37 local commit (`c6c2261`, 20:26:07 UTC, Git second resolution). It includes pauses between batches but excludes the overnight break before intake. A literal previous-cohort-commit to current-cohort-commit span is **77,309 s** and includes that break; it is not the comparison denominator. Push is a separate event.

| Measure | 26–31 historical | 32–37 current |
| --- | ---: | ---: |
| Uninterrupted six-batch wall, including inter-batch delays | 9,730 | 9,417.047 |
| Union of explicitly marked gameplay windows | Not recorded | 9,265.399 |
| Gaps excluded by gameplay windows | Not recorded | 151.648 |
| One-time release / tooling prep, separately observed | Not recorded | 135.347 / 583.528 |
| Wall union with both setup phases charged once | Not recorded | 9,984.274 |
| Uninterrupted request-to-final-commit wall, including setup and gaps | Not recorded | 10,135.954 |
| Observed worker task runs, uninterrupted gameplay | 30 | 21 |
| Worker sum / union, uninterrupted gameplay | 14,025.278 / 8,180.569 | 10,186.587 / 7,400.026 |
| Worker sum / union, explicit gameplay windows | Not recorded | 10,185.383 / 7,398.822 |
| Peak concurrency, gameplay | 3 | 2 |
| Worker sum / union / peak, explicit windows including setup | Not recorded | 11,137.180 / 7,948.815 / 3 |
| Native integration process sum (includes Python) | 463 | 1,560 |
| Recorded Python discovery process sum (subset of integration) | 79.198 | 1,200.134 |
| Commit + push process sum (separate) | 30 | 19 |

Worker runs are timestamped task records, not unique people or verified units of output. The historical audit used completed tasks wholly within its boundary; current spans are clipped to the appropriate boundary and overlapping portions are not duplicated. The worker sum includes concurrent elapsed intervals; the union counts their wall overlap once. Neither measures active CPU time. Historical accepted output under the original counting rule cannot be matched to an equivalent current count here; do not divide worker-run counts, tests, or catalog deltas into wall time as throughput.

Current integration process durations: 257, 261, 240, 27 (failed), 249 (rerun), 260, 266. The 249 s rerun is counted once. Python figures are the six retained successful discovery summaries (192.918, 186.465, 190.030, 202.714, 213.282, 214.725); not all historical or failed attempts have separately recorded Python timings. The latest integration was 266 s, including 214.725 s of Python for 235 passing checks; the latest commit/push process was 3 s. Issue publication was a separate 3 s process. The failed integration and issue publication delivered their notices much later than their recorded process durations. Do not use acknowledgment-to-notice spans as runtime, subtract them to infer queue time, or add process sums to wall. The Python increase is observed, but per-test or subprocess timing inside discovery and comparable machine/load measurements were not recorded.

## Worker activity proxies: same archived classifier

The archived calculation was recovered and its worker sum, union, count and category totals were reproduced from scoped child traces. For each completed task, assign the interval from the **previous assistant event to the current assistant action** using the current action's tool classification. The first interval starts at the recorded worker start; the post-event remainder is the tail. With no tool action use report/other; multiple distinct tool classes are mixed. The original classifier uses direct tool names plus path/command predicates in precedence order. It does not unpack nested tools; therefore grouped calls may remain inspect/other, and identical semantics executed via different tools may land in different buckets. Only counts and elapsed values were retained for this report.

| Proxy (worker seconds; interval count in parentheses) | 26–31 uninterrupted | 32–37 uninterrupted | 32–37 explicit windows |
| --- | ---: | ---: | ---: |
| Inspect / other | 4,855.675 (154) | 4,904.501 (220) | 4,903.297 (220) |
| Archive / mixed | 1,181.831 (29) | 605.304 (27) | 605.304 (27) |
| Toolkit / mixed | 171.148 (5) | 102.808 (8) | 102.808 (8) |
| Test-file actions | 4,287.949 (23) | 1,840.183 (29) | 1,840.183 (29) |
| Java-file actions (outside test classification) | 463.690 (5) | 190.057 (4) | 190.057 (4) |
| Asset / tool-file actions | 1,061.158 (8) | 747.321 (31) | 747.321 (31) |
| Docs-file actions | No interval classified | 954.141 (37) | 954.141 (37) |
| Validation command actions | 144.837 (16) | 180.112 (17) | 180.112 (17) |
| Report / other | 1,852.535 (31) | 660.112 (22) | 660.112 (22) |
| Tail | 6.455 (30) | 2.048 (21) | 2.048 (21) |

These categories partition recorded worker seconds, not calendar wall; separate workers' classifications can overlap. For example, current windowed test-action seconds total 1,840.183 but union to 1,817.003; inspect/other totals 4,903.297 but unions to 4,416.087. Even per-category unions cannot be added to derive wall. A lower test-file or archive proxy is not proof of less actual authoring or fewer repeated lookups; interval counts are classified assistant events, not test, handoff, or lookup counts.

The archived **task-level** split separately recorded 7 docs-only runs / **1,639.632 s** and 3 dedicated wiring runs / **572.127 s**. In 32–37, four independently identifiable Markdown-only closeout runs total **753.652 s** (also 753.652 s union). This is a lower bound; it excludes measurement-only or mixed implementation/closeout runs and is not the docs-file proxy above. Current wiring was mixed into other work; separate wiring time and round counts are not recorded. One confirmed unrelated fixture correction in Batch 35 covers **485.657 s** as a labeled event-to-event rework proxy, all overlapping worker intervals and separate from the rerun. This is only one of six windows with an explicit phase label, leaving 8,779.742 s of gameplay-window wall unclassified by that independent phase ledger—not idle. Distinct waits, retry overhead beyond the recorded rerun and fixture proxy, repeated lookups, and historical rework totals are not recorded.

## Complexity groups and matched comparisons

| Group | Historical | Current | Interpretation |
| --- | --- | --- | --- |
| Live client verification | **30:** 859 s previous-commit-to-commit; 905.442 worker sum, 725.304 union. Three variants, 48 poses, 288 directed faces, three GUI meshes. | **37:** 1,444 s previous-commit-to-commit (1,414.682 s intake window); 1,728.075 worker sum, 1,109.833 union. One placed cross (four faces), 98 directed GUI quads, distinct translations and source binding checks. | Both extend existing production content with live-client evidence; geometry, fixture work and integrated test load differ. Neither measured framebuffer parity. |
| Recipe + inventory unlock | **29:** 1,572 s previous-commit-to-commit; 1,744.890 worker sum, 1,344.046 union. Three shaped variants with matching unlocks, furnace fuel and reciprocal controls; initial fixture checks required correction. | **35:** 2,911 s previous-commit-to-commit (2,879.430 s intake window); 3,021.492 worker sum, 2,525.867 union. One shapeless recipe with unlock; same-ID placer conversion did not emit; unrelated shared fixture correction added a rerun. | More variants in 29, extra conversion investigation and rework in 35. Not a controlled comparison of recipe authoring or export. |
| Other scopes | 26–28 mix fuel, geometry, client and native placement/interaction; 31 includes paired placement and animation verification. | 32 inventory presentation (two variants); 33 paired water cleanup (two variants, manual source read after parser failure); 34 single-block placement/art; 36 single-block water contact across two substrates (reused exact-source reports). | Compare by variants, dependency reuse, shared integration points, source ambiguity, and static/server/client surfaces. No matched timing claimed for these mixed scopes. |

Historical pair workers are completed audit-cohort spans clipped to the two surrounding Git boundaries. Current pair workers are clipped to their published intake windows. The previous-close-to-close wall column is the boundary-aligned view; worker values are contextual and not a controlled pairwise speedup. Reference report reuse and manifest/fixture reuse are evidenced, but Toolkit output was not necessarily emitted or incorporated. Do not count static reporting, preservation tests, or client-only evidence as new gameplay parity.

## Evidence and recommendations

Sources: the archived 26–31 audit summary and action classifier, reconstructed aggregate task metadata, Git committer times, verified batch closure manifests, native job completion notices, and retained Python summaries. The integration and publication ledger uses confirmed process durations; notices establish exits and event times independently. No raw session content, identifiers for participants, or private input locations are needed to interpret the measurements.

1. Keep shared family intake and reuse verified artifacts by source digest; record reference reuse separately from adapted or emitted production content.
2. Log exact process start/end, per-test and subprocess durations where the runner supports them, and separate queue/notice timestamps. Keep measured waits distinct from unclassified wall.
3. Record phase boundaries and accepted units at each intake and close, using consistent strata for static, server and client workloads. Record wiring rounds and doc-only work explicitly rather than relying on a filename proxy.
4. Run focused, isolated fixtures early and preserve the full acceptance checks. Track actual fixture rework and reruns separately from Toolkit conversion issues and one-time setup.
