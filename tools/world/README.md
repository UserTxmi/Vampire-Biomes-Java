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

To regenerate from the local archive and validate, from the repository root:

```sh
# Default: 48 Dead Biome templates
python -B tools/world/convert_structures.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Black Roots only: 16 templates
python -B tools/world/convert_structures.py --slice black-roots "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Rocks only: 16 templates
python -B tools/world/convert_structures.py --slice profane-rocks "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
# Profane Ruins only: 4 templates
python -B tools/world/convert_structures.py --slice profane-ruins "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
python -B tests/world/test_structures.py
```

Omit `--slice` to select `dead`, or specify it once to select `dead`,
`black-roots`, `profane-rocks`, or `profane-ruins`. Repeating `--slice`, even
with the same value, is a CLI error (exit status 2) and leaves output unchanged.

The converter writes only gzip-compressed Java structure NBT (DataVersion
5023), with the `id` and optional `properties` keys Java 26.3 expects in
palette entries. No source files are extracted or needed to use the checked-in
templates.

The [server GameTests](../../tests/gameplay/README.md#gametest) check manual
placement of one template from each of the Dead Bones, Black Roots, and Profane
Rocks families and all four Profane Ruins saves, not natural generation.
The Python tests verify output bounds, palette and block states, and the distinction
between omitted cells and explicit air. With the local archive present they
also independently compare every generated template's reconstructed grid to
its source. Malformed selected entries, unsupported states, entities, block
position data, and occupied secondary layers abort conversion before writes.
