# Dead Biome structure slice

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
Campsites and the other structure families are not converted here.

To regenerate from the local archive and validate, from the repository root:

```sh
python -B tools/world/convert_structures.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/world/resources
python -B tests/world/test_structures.py
```

The converter writes only gzip-compressed Java structure NBT (DataVersion
5023), with the `id` and optional `properties` keys Java 26.3 expects in
palette entries. No source files are extracted or needed to use the checked-in
templates.
The tests verify output bounds, palette and block states, and the distinction
between omitted cells and explicit air. With the local archive present they
also independently compare every generated template's reconstructed grid to
its source. Malformed selected entries, unsupported states, entities, block
position data, and occupied secondary layers abort conversion before writes.
