# Structure templates

Minecraft Java 26.3 can place the bundled templates in a loaded world with
`/place template bg_vampirebiome:dead/bones/1/1 ~ ~ ~` or
`/place template bg_vampirebiome:dead/rocks/1/1 ~ ~ ~`.
Each family has variants 1–6 and source rotations 1–4, in paths
`bg_vampirebiome:dead/<bones|rocks>/<variant>/<rotation>`.
Use the default command rotation to retain the selected source orientation.
The rock templates require the mod's Rocks and Mossy Rocks registrations.
The server GameTest places `bg_vampirebiome:dead/bones/3/1` with the vanilla
command and checks that a bone block retains its source X axis.

This slice provides templates, not natural spawning. The Bedrock
`dead_structs_general` rule makes three surface-pass attempts with 70% scatter
chance, but its aggregate only reaches the weighted bones/rocks/campsite
selection after checking 64 Dead Grass surface positions. It also uses source
structure placement constraints (grounded, unburied, air-only intersection).
There is no equivalent Dead Grass terrain in this slice. Registering these in
vanilla biomes would change where they spawn rather than porting that rule.
Campsites and other unlisted structure families are not converted here.

## Profane Camp spawner diagnostic

```sh
python -B tools/world/export_profane_camp_spawners.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" /path/outside/repo/profane-camp-spawners.nbt
```

Use an existing output directory outside the repository. The exporter validates all 12 source saves and writes one gzip-compressed Java NBT diagnostic, ordered by camp variant and saved rotation. Each record contains local coordinates and a `minecraft:mob_spawner` payload with `SpawnData.entity.id` and the original short timing, count, and range fields. Source-only display, mobility, and absolute coordinates are validated but not emitted. Success is silent; invalid input exits 1 and leaves prior output untouched. This is not a structure template: it includes no camp layout, loot, or unrelated entity data. Do not check it or the source archive into the repository or bundle them in the JAR. The strict structure converter remains separate.

## Profane Camp hearth fragments

Call `tools.world.camp_block_entities.convert_hearths(data)` with one raw Bedrock `.mcstructure` member. It returns local Java fragments in source cell order and writes no files. The supported campfires are lit, dry, and on Profane Dirt; the converter checks the saved facing, the support below, the secondary layer, and zero integer timers. The Java NBT has empty `Items` and four-entry integer arrays for `CookingTimes` and `CookingTotalTimes`. Empty flower pots produce only `pos` and `state`, because Java flower pots have no block entity. Unsupported state, metadata, or placement context raises `ValueError`. This API does not convert entire camps.

## Profane Camp barrel fragments

Call `tools.world.camp_block_entities.convert_barrels(data)` with the raw bytes of one Bedrock `.mcstructure` member. It returns local Java block fragments (`pos`, `state`, `nbt`) in source cell order and writes no files. A save without barrels returns no fragments; each saved closed barrel with an explicit empty inventory retains its facing and produces `Items: []`. The source byte flags `Findable=0` and `isMovable=1` are validated, not translated into invented Java flags. Unsupported barrel metadata or state, mismatched coordinates, and missing or nonempty inventories raise `ValueError`. This is not a camp template converter and does not supply loot.

The 16 Black Roots templates use the mod's two Profane Leaves blocks. Place
one with `/place template bg_vampirebiome:profane/black_roots/1/1 ~ ~ ~`.
Variants and source rotations both run from 1–4. Leave the command rotation
at its default to keep the saved orientation. Explicit air clears its cell;
omitted cells leave existing blocks alone. Black Roots do not generate naturally.

The 16 Profane Rocks templates contain only Profane Dirt and Profane Dirt with
Bones. Place one with `/place template bg_vampirebiome:profane/rocks/1/1 ~ ~ ~`.
Variants and source rotations both run from 1–4; leave the command rotation at
its default to keep the saved orientation. This family has omitted cells but
no explicit air. The source natural placement requires a 64-position Profane
Grass check and grounded, unburied, air-only placement. This port ships only
templates, not the natural generation rules.

The four Profane Ruins templates are independent source saves, not rotations
computed from a single template. Place one with
`/place template bg_vampirebiome:profane/ruins/1/1 ~ ~ ~`; change the final
number to 1–4 and leave the command rotation at its default. The templates
require Profane Leaves and Dead Hanging Moss. They contain no explicit air,
so cells omitted in the saves leave existing blocks alone. Slabs and stairs
are converted dry. Stair corners are derived from the saved neighbors using
Java 26.3's stair rules, not read from Bedrock state. Use a dry, unobstructed
site to reproduce the tested placement; wet terrain or existing stairs can
change the result. Bedrock visual and terrain parity and natural generation
are not verified by this port.

The 12 Profane Bushes templates contain only Profane Leaves. Place one with
`/place template bg_vampirebiome:profane/bushes/1/1 ~ ~ ~`. Choose variant 1–3
and saved rotation 1–4, leaving the command rotation at its default. There is
no explicit air: omitted cells leave existing blocks alone. The converter keeps
the saved leaf flags and uses the Java default (`false`) for `updated_bit`,
which the source palettes omit. This slice does not add natural generation.

The eight Profane Fallen Logs templates contain only Profane Logs. Place one
with `/place template bg_vampirebiome:profane/fallen_logs/2/1 ~ ~ ~`. Use
variant 2 or 6 and saved rotation 1–4, leaving command rotation at its default.
Both source directories use the same filenames; the Java IDs preserve the
source directory numbers. Bedrock log faces become Java log axes, and omitted
cells leave existing blocks alone. This slice does not add natural generation.

The separate `profane-vined-fallen-logs` slice adds 24 templates from source
directories 1, 4, 5, 8, 9, and 11, each with saved rotations 1–4. Place one with
`/place template bg_vampirebiome:profane/fallen_logs/9/1 ~ ~ ~`. It preserves
log axes, vine and branch faces, and all five saved branch connection flags.
Omitted cells remain untouched. The eight log-only templates stay in their
original slice; this does not add natural generation.

The separate `profane-leafy-fallen-logs` slice adds 16 templates from directories
3, 7, 10, and 12, each with saved rotations 1–4. Place one with
`/place template bg_vampirebiome:profane/fallen_logs/3/1 ~ ~ ~`. It keeps log,
vine, and branch states and preserves natural Profane Leaves with
`persistent_bit`, `placed`, and `updated_bit` all false. Omitted cells stay
untouched; no natural generation is added.

The `profane-trees` slice adds 28 manually placeable templates: variants 1–7
and saved rotations 1–4. Place one with
`/place template bg_vampirebiome:profane/trees/6/4 ~ ~ ~`; leave the command
rotation at its default to keep the saved orientation. Both Profane Leaves
variants, log axes, vine and branch faces, and branch connections are kept.
The three explicit air cells in variant 6, rotation 4 clear existing blocks;
omitted cells leave them alone. This slice does not change natural generation
or sapling growth.

The `profane-portals` slice adds four manually placeable source saves. Use
`/place template bg_vampirebiome:profane/portals/1/1 ~ ~ ~` with a final
number from 1–4 and the default command rotation. Slabs (including doubles)
and stairs are dry; stair corners are derived from saved neighbors. Omitted
cells leave existing blocks alone. These are structure templates, not
functional portals or natural generation.

The `dead-trees` slice converts 28 saved trees (variants 1–7, rotations 1–4)
for manual placement at `bg_vampirebiome:dead/trees/<variant>/<rotation>`.
The source leaf definition declares `updated_bit` with a false default, but
the saves omit it; the converter emits that default and preserves the two
saved leaf flags. It also preserves side-flower faces, branch faces and
connections, and moss tips and middles. Omitted cells remain untouched. The
native Dead Leaves and Dead Side Flower blocks are required before these
templates can be packaged and placed; this slice adds no natural generation.

The `profane-dry-lakes` slice converts 36 saved templates (variants 1–9,
rotations 1–4). Place one with
`/place template bg_vampirebiome:profane/dry_lakes/1/1 ~ ~ ~` and leave
command rotation at its default for the saved orientation. These saves have
no omitted cells: explicit air clears existing blocks in those cells. The
converter preserves the saved vegetation and ground states. This slice adds
manual templates, not natural generation.

To regenerate from the local archive and validate, from the repository root:

```sh
# Default: 48 Dead Biome templates
python -B tools/world/convert_structures.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Dead Trees only: 28 templates (stage until the required native blocks are available)
python -B tools/world/convert_structures.py --slice dead-trees "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" "$staging_resource_root"
# Black Roots only: 16 templates
python -B tools/world/convert_structures.py --slice black-roots "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Rocks only: 16 templates
python -B tools/world/convert_structures.py --slice profane-rocks "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Ruins only: 4 templates
python -B tools/world/convert_structures.py --slice profane-ruins "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Bushes only: 12 templates
python -B tools/world/convert_structures.py --slice profane-bushes "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Fallen Logs only: 8 templates
python -B tools/world/convert_structures.py --slice profane-fallen-logs "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Vined Fallen Logs only: 24 templates
python -B tools/world/convert_structures.py --slice profane-vined-fallen-logs "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Leafy Fallen Logs only: 16 templates
python -B tools/world/convert_structures.py --slice profane-leafy-fallen-logs "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Trees only: 28 templates
python -B tools/world/convert_structures.py --slice profane-trees "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Portals only: 4 templates
python -B tools/world/convert_structures.py --slice profane-portals "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Dry Lakes only: 36 templates
python -B tools/world/convert_structures.py --slice profane-dry-lakes "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
python -B tests/world/test_structures.py
python -B tests/world/test_profane_portals.py
python -B tests/world/test_dead_trees.py
python -B tests/world/test_profane_dry_lakes.py
```

Omit `--slice` to select `dead`, or specify it once to select `dead`, `dead-trees`,
`black-roots`, `profane-rocks`, `profane-ruins`, `profane-bushes`,
`profane-fallen-logs`, `profane-vined-fallen-logs`, `profane-leafy-fallen-logs`,
`profane-trees`, `profane-portals`, or `profane-dry-lakes`. Repeating
`--slice`, even with the same value, is a CLI error (exit status 2) and leaves
output unchanged.

The converter writes only gzip-compressed Java structure NBT (DataVersion
5023), with the `id` and optional `properties` keys Java 26.3 expects in
palette entries. No source files are extracted or needed to use the checked-in
templates.

The [server GameTests](../../tests/gameplay/README.md#gametest) check manual
placement of one template from each of the Dead Bones, Black Roots, and Profane
Rocks families, all four Profane Ruins saves, and all 12 Profane Bushes saves,
not natural generation.
The Python tests verify output bounds, palette and block states, and the distinction
between omitted cells and explicit air. With the local archive present they
also independently compare every generated template's reconstructed grid to
its source. Malformed selected entries, unsupported states, entities, block
position data, and occupied secondary layers abort conversion before writes.

## Inactive ritual

The manual adapter converts only the original `bg_vb:ritual/ritual_1`; it does not convert `ritual_2` or add natural generation, automatic placement, or ritual gameplay. Toolkit 0.7.3 exported 24 structures, but none of those outputs were used for this template.

Regenerate from the repository root with the local archive (the archive is not needed to place the bundled template):

```sh
python -B tools/world/convert_inactive_ritual.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/world/test_inactive_ritual.py
```

The CLI writes `data/bg_vampirebiome/structure/ritual/ritual_1.nbt` under the given resource root. It validates the selected source before replacing the output.

In a disposable test world or an expendable, dry **9 × 3 × 9** volume, stand at the intended minimum corner and place with the default rotation:

```mcfunction
/place template bg_vampirebiome:ritual/ritual_1 ~ ~ ~
```

**Placement overwrites the entire volume**, extending from that corner in the positive X, Y, and Z directions. The 148 explicit air cells clear existing blocks. The server GameTest `vampirebiomes:port_inactive_ritual_placement` checked all 243 placed cells against the source layout, including the dry bottom slabs, upward-facing runes, and inactive altar, and verified that all 362 cells in the one-block boundary shell remained unchanged.

## Audit source template dependencies

From the repository root, run:

```sh
python -B tools/world/audit_dependencies.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon"
python -B tests/world/test_audit_dependencies.py
```

The audit reads `.mcstructure` entries under `structures/bg_vb/` in the
archive's behavior packs. It prints sorted JSON to stdout without extracting
files or writing Java resources. Families use the first two directory names
below `structures/bg_vb/` (or the available directory, or `.` for loose files).

For each family, `custom_blocks` counts how many decoded templates reference
each non-`minecraft` namespaced block in either layer. Repeated cells and
palette entries count once per template; unreferenced palette entries do not
count. This is an inventory of occupied cells, not of the whole palette and
not a test of whether a template can be converted. For example, the audit
can read little-endian signed `TAG_Short` and 64-bit `TAG_Long`, and 32-bit
`TAG_Float`, as scalars or list elements. The converter still rejects these
tags; decoding them does not make a template eligible for conversion.

Each family and the archive as a whole report `total = decoded + undecodable`.
`undecodable_reasons` accounts for every undecodable entry, including entries
using NBT tags the reader does not support. These entries contribute no
block counts. A completed inventory exits 0 even when some entries are
undecodable; failure to open or read the archive itself exits 1.
