# Python content suite performance profile

**The test-only optimization reduced the median of 235 content checks from 15.047 s to 12.190 s (2.857 s, 19.0%).** That is the matched local result, not an explanation of the entire historical slowdown. The unchanged subprocess route ran in both a slow and a fast regime.

## Comparison and validation

The baseline was `d5cc100074beea5ce4fe8fb897148e6b1620dd82`; the A/B comparison used the candidate worktree based on that SHA. A forced the original subprocess route (`PORT_TEST_REAL_CLI=1`); B used the default runner. Both exercised the same `tests/content` inventory and content inputs. The local reproduction environment was Windows 11 (AMD64), with Python 3.13.15 and Toolkit 0.8.0 available in the existing venv. Explicit fixture executables and already-generated Toolkit reference artifacts still take precedence. The timing files do not record OS cache state or security-scanner activity.

| Unprofiled `unittest` elapsed | Runs (s) | Median (s) |
| --- | --- | ---: |
| A — original subprocess route | 15.392, 15.047, 14.826 | 15.047 |
| B — optimized test route | 12.292, 12.190, 12.131 | 12.190 |

All six A/B logs report the same 235 passing test IDs; the three profiles also agree on IDs and outcomes. The reported 55-case CLI equivalence check covered the affected batch evidence, metrics and collector calls: exit status, stdout, stderr, and fixture-file effects. These are CLI invocations, not 55 additional discovery tests. The optimization runs the same CLI entry points in-process for repeated fixture cases and retains real subprocess coverage for representative success and rejection contracts. Invalid evidence still fails, including partial test results, malformed JAR input, and invalid or unscoped metadata. No production CLI, validation rule, assertion, or test case was dropped. The independent timing rerun is separate; the receipts summarized here are not an independent verifier's result.

## Where the time went

| Profile (single run; observer enabled) | Suite (s) | Affected 23 tests (s) | Observed children | Child time (s, inclusive) |
| --- | ---: | ---: | ---: | ---: |
| `before-profile` — slow baseline | 222.457 | 110.675 | 149 | 216.835 |
| `final-legacy` — fast, original subprocess route | 19.895 | 5.075 | 149 | 14.208 |
| `final-optimized` — fast, optimized route | 15.297 | 1.085 | 101 | 9.521 |

The uninstrumented baseline also varied: **218.719 s** initially, **14.571 s** on repeat. With identical observed subprocess counts, generator children alone fell from **98.215 s to 8.165 s** between the slow baseline and fast legacy profiles. An unchanged candlestick rejection went from **16.086 s to 0.787 s**. The slow runs concentrated time in Python child lifetimes (spawn through observed completion), but these measurements cannot distinguish startup, scheduling, filesystem/cache behavior, security scanning, or work inside the child as the source of that regime change.

The matched optimization went after repeated child launches in the productivity fixtures. Manifest CLI children fell from **37 (3.305 s) to 2 (0.171 s)** and metrics/collector children from **18 (1.525 s) to 5 (0.398 s)**; the remaining **85 generator + 9 other Python** children stayed in place. The profiled partial-unittest rejection dropped from 0.488 s to 0.048 s and invalid metadata rejection from 0.838 s to 0.115 s. Source-archive reproduction was still the slowest optimized test at 1.771 s. These profile timings include observer overhead; use the unprofiled medians for the speedup. Child and test times overlap and must not be added.

### Archive, JAR and manifest operations

The corrected profiles report the **same counts and logical volumes** in all three runs, even where the CLI moved in-process:

| Observed operation | Calls | Logical volume |
| --- | ---: | ---: |
| Add-on ZIP opens; direct add-on reads; add-on hash inputs | 198; 76; 33 | —; 15,519 B; 6,972 B |
| Ordinary ZIP member opens; member read calls | 21,617; 21,944 | —; 170,489,347 B |
| Stream decompression calls (plus 18,604 flushes) | 18,604 | 170,285,383 B output; flushes 0 B |
| JAR opens; integrity checks; direct reads; hash inputs | 65; 63; 150; 64 | —; —; 53,983 B; 22,817 B |
| Manifest-labelled file reads; ZIP member opens; ZIP member reads | 111; 22; 22 | 105,064 B and 52,532 characters; —; 12,452 B |
| Other file reads; file hash inputs | 6,997; 186 | 29,702,302 B and 46,276,182 characters; 9,493 B |

Each profile recorded 2,713 anonymous member identities reopened and 2,335 read through more than one open. This shows repeated reads, not that the extractions are dispensable. Add-on opens took about 1.2 s in each run; the JAR opens took about 0.09 s and manifest file reads at most 0.025 s of measured exclusive time. These are instrumented API operations, not disk counters: logical bytes from different layers can describe the same payload, text reads count characters, manifest labels use filename heuristics, and JSON validation is not separately timed. No Toolkit subprocess was observed in any profile. Neither the repeats nor the measured I/O volumes explain the large slow/fast difference, and this investigation did not establish a new Toolkit limitation to report upstream.

## Reproduce and inspect

From the repository root, use the same existing local fixtures, interpreter, and content for both routes. Run each command serially with no concurrent benchmark or verifier, and record run order and machine conditions. These PowerShell commands reproduce the two routes on the candidate; pass fresh JSON filenames (the profiler refuses to overwrite). On the baseline, make the same profiler scripts available without changing baseline tests and run the legacy profile command with a distinct `before-profile.json` output name.

```powershell
$python = '.\.local\toolkit-v080\venv\Scripts\python.exe'
$out = '.local/python-suite-profile'
$env:PORT_TEST_REAL_CLI = '1'
& $python -B -m unittest discover -s tests/content -v
& $python -B tools/performance/profile_content_suite.py -s tests/content --json "$out/repro-legacy.json"
Remove-Item Env:PORT_TEST_REAL_CLI
& $python -B -m unittest discover -s tests/content -v
& $python -B tools/performance/profile_content_suite.py -s tests/content --json "$out/repro-optimized.json"
```

Retained local receipts under `.local/python-suite-profile/`: `A1.log`–`A3.log`, `B1.log`–`B3.log`, and `before-profile`, `final-legacy`, and `final-optimized` (each `.log` plus `.json`). The JSON files contain per-test phases and outcomes, subprocess parent/test attribution and exit status, and operation counts, timings, and volumes; keep the raw local artifacts out of the report.

The [historical cohort report](../content/TOOLKIT_V080_PRODUCTIVITY.md) records **79.198 s vs 1,200.134 s** as sums of retained Python discovery runs for Batches 26–31 vs 32–37, not two runs of the same suite. Test inventories, missing historical and failed-run timing, and unknown historical machine/load conditions preclude attributing that gap to the Toolkit or to the productivity tooling alone.
