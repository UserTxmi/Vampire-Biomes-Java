# Local batch closeout

Run the project's existing checks first; this CLI does not run commands, build,
assign credit, collect productivity metrics, or publish. Keep each attempt's
output separately, including failed attempts and reruns. Use the original
Bedrock archive, the production JARs (or ZIPs) from before and after the slice,
and the native GameTest XML at `build/test-results/gameTest/results.xml`. Copy
that XML after the intended run, before another run overwrites it.

Keep `inputs.json` and the captured evidence in ignored local staging. Paths
in the JSON are absolute or relative to `inputs.json`, not the working directory.
From the repository root (Python 3.11+):

```sh
python -B tools/content/batch_evidence.py .local/batch-N/inputs.json
```

Exit 0 prints a sorted JSON manifest with `status: closed`; exit 1 emits a
reason on stderr and no manifest. The CLI writes no files. Save stdout as the
local manifest only after success; don't redirect over an existing closeout.

## Input example (illustrative)

Replace the placeholder commands, counts, case names and marker with the
actual run evidence. Set the expected test counts and required cases from the
agreed check scope, not from the resulting log alone.

```json
{
  "batch": "32",
  "family": "example",
  "revision": "candidate Git revision",
  "toolkit_version": "0.8.0",
  "source": "original.mcaddon",
  "source_members": ["Example BP/recipes/example.json"],
  "baseline": "baseline.jar",
  "candidate": "candidate.jar",
  "scope": "Bounded source-backed crafting behavior",
  "limitations": ["Natural generation is unverified"],
  "progress_credit": "One verified recipe; no block credit",
  "outputs": {
    "manual": [{"output": "Native recipe", "evidence": ["recipe-review.txt"]}],
    "emitted": [{"output": "Exported reference", "use": "Reference only", "evidence": ["export/recipe.json"]}]
  },
  "checks": {
    "python": {"expected_tests": 4, "attempts": [
      {"command": "exact Python command", "exit_code": 1, "stderr": "python-red.log"},
      {"command": "exact Python command", "exit_code": 0, "stderr": "python-green.log"}
    ]},
    "gametest": {"expected_tests": 382, "required_cases": ["vampirebiomes:example_recipe"], "attempts": [
      {"command": "exact Gradle command", "exit_code": 0, "results": "results.xml"}
    ]},
    "client": {"markers": ["Example client smoke PASS: 2 assets"], "attempts": [
      {"command": "exact client smoke command", "exit_code": 0, "stdout": "client.log"}
    ]},
    "family-report": {"attempts": [
      {"command": "exact family-report command", "exit_code": 0, "stdout": "family-report.json", "result": "complete"}
    ]},
    "export-family": {"attempts": [
      {"command": "exact export-family command", "exit_code": 0, "stdout": "export-family.json", "result": "complete"}
    ]}
  }
}
```

Each applicable check needs a chronological `attempts` list; the last attempt must exit
zero and meet the check's evidence requirements. Earlier failed/partial
attempts stay in the manifest. Every attempt needs at least one of `stdout`,
`stderr`, or `results`; keep all available evidence. The Python log must have
one `unittest` summary with the expected positive count and a plain `OK`
(no skips). GameTest XML must contain the expected positive count and all
named cases, without skipped, failed, or errored cases. Supply each full
client success line without the logger prefix. For both Toolkit commands,
provide captured stdout and record the observed result for the bounded family;
only `complete` qualifies, and a top-level JSON status of `partial`, `failed`,
or `error` in stdout vetoes closeout. Record unsupported findings in
`limitations`; don't label an incomplete required run `complete`.

If a block has only Bedrock's built-in `minecraft:geometry.cross` and no
permutations, there is no custom geometry to export. For this case only, set
`"export-family": {"not_applicable": {"source_member": "<archive block JSON path>"}}`.
The member must be in `source_members`; the CLI reads that block definition
from the original archive and records the verified geometry. Do not supply
`attempts` together with `not_applicable` or use the exception for a partial
export. For a new shapeless crafting recipe with no other resource changes, use
`"export-family": {"not_applicable": {"kind": "recipe", "source_member": "<archive recipe JSON path>"}}`.
The CLI reads the recipe ID from that recorded Bedrock member and requires a
matching added Java recipe, optionally with its `misc` unlock advancement.
Unrelated resource additions, changes, and removals disqualify this exception.
The family report and all native checks are still required.

Use `[]` for no limitations or for an unused output category; at least one
output record is required. For emitted results, say whether the output was
reused, adapted, or only consulted;
attach the output or its verification evidence. Credit is an operator record
under the existing port rubric, not calculated by the CLI. Setup earns no
credit. The manifest hashes the whole archive/JARs, selected Bedrock members,
and evidence files. The resource delta compares member bytes under `assets/`
and `data/`; added and removed entries carry one SHA-256, changed entries
carry before/after hashes. JAR hashes still account for classes and other
non-resource bytes. Hashes identify files, not which revision a command ran
or whether the port has parity; the operator must confirm provenance and scope.

Focused CLI tests:

```sh
python -B -m unittest discover -s tests/content -p test_batch_evidence.py -v
```
