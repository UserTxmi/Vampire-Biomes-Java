# Regenerate the native content slice

From the repository root, with the original archive kept local:

```sh
python -B tools/content/generate.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/main/resources
python -B tests/content/test_native_content.py
```

The build uses the checked-in Java resources; it does not need the `.mcaddon` or `material-data.json`. The generator writes only the selected sprites and native resource files, not either original input. It does not generate Plasma Drop or Plasmatic Beef assets or recipes owned by `src/gameplay/resources`. The tests also work without the `.mcaddon`; only the archive source and byte-for-byte regeneration checks are skipped.

The slice retains `bg_vampirebiome` IDs for four heart materials, Plasmatic Bone, Rocks, Mossy Rocks, Plasmatic Bricks, and the Skull Block. The blocks preserve their source crafting-table layouts, yields, and unlock ingredients. The stone blocks drop themselves when mined with a pickaxe; Skull Block uses Java's normal self-drop and shovel behavior. Java approximates the Bedrock per-tool mining timings and map colors.

Plasmatic Bone uses the registered gameplay Plasma Drop: eight Drops around one vanilla Bone at a crafting table make one Plasmatic Bone. Picking up either ingredient unlocks the recipe.

Plasmatic Bricks use two rows of three individual Nether Brick items (Bedrock `minecraft:netherbrick`, Java `minecraft:nether_brick`) around a row of three Plasma Drops to craft three blocks. Only picking up a Plasma Drop unlocks the recipe. The generator copies the original sprite and preserves its English, Spanish (Spain and Mexico), and Brazilian Portuguese labels. The checked-in [Plasmatic Bricks Slab](../../tests/gameplay/README.md#plasmatic-bricks-slab) and [Plasmatic Bricks Stairs](../../tests/gameplay/README.md#plasmatic-bricks-stairs) are owned by `src/gameplay/resources` apart from their entries in the generated pickaxe tag.

The hearts and bone are registered materials, but their original creature/chest acquisition and ritual uses are not implemented yet. Stair, slab, and wall recipes are outside this generator slice. The checked-in plain and mossy Rocks Stairs, slabs, and walls are owned by `src/gameplay/resources`; the generator emits only their entries in the shared pickaxe tag. No substitute recipes or loot sources are added.

## Dead Leaves, Dead Side Flower, and Dead Sapling

```sh
python -B tools/content/generate_dead_foliage.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_dead_foliage.py
```

The generator owns these blocks' visual assets and four locale files. It reads the Bedrock terrain and item atlases for the sprites. The Java-only potted state reuses the Dead Sapling block sprite and has no inventory model of its own. The native loot tables are maintained separately. Dead Leaves drop themselves with shears and have a separate 2.5% chance to drop Dead Sapling without shears. Bedrock's shared stick/apple pool has a top-level `sequence` with neither `item` nor `tag`, so the source loot resolver never selects it. Dead Side Flower and Dead Sapling use native self-drops; the potted sapling uses vanilla-style pot and sapling drops.

## Profane Short and Long Grass

```sh
python -B tools/content/generate_profane_short_grass.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tools/content/generate_profane_short_grass.py --long "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_profane_short_grass.py
```

The generator copies the archive's terrain and item sprites without duplicating a shared sprite, and emits the cross model, inventory model, and four locale files. Each separately maintained loot table rolls a 15% chance for one wheat seed independently of the guaranteed self-drop with shears.

## Dead Grass assets

```sh
python -B tools/content/generate_dead_grass.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_dead_grass.py
```

The importer resolves the top, side, and bottom sprites through the Bedrock block definition and terrain atlas. It copies the three PNGs unchanged and writes the Java blockstate, cube model, item definition, and four exact translations. The Dead Grass model uses the Dead Dirt PNG as its underside texture. The main content generator owns the shared shovel tag; the native loot table is maintained separately and yields Dead Dirt for the verified non-Silk Touch branch. The native block records player placement, supports the source hoe and shovel interactions, and converts to Dead Dirt when covered by player-placed custom soil. This does not add ambience, natural spawning, or a Silk Touch fallback.

## Dead Dirt

```sh
python -B tools/content/generate_dead_dirt.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tools/content/generate.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/main/resources
```

Run the Dead Grass asset importer first if the shared `dead_dirt.png` is missing. The Dead Dirt generator verifies that sprite against the source atlas without rewriting it, emits the blockstate, cube model, item definition, and ordinary self-drop loot table, and adds only the Dead Dirt key to each shared Ground locale. The main content generator owns the shared shovel tag. The native block uses the existing ground mining timings and converts to Vampire Path when used with a shovel. The Java fixed map palette approximates the source color. This generator does not write Dead Grass assets or add spawning behavior.

## Ritual Fountain assets

```sh
python -B tools/content/generate_ritual_fountain.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_ritual_fountain.py
```

The importer writes five models selected by liquid level, with no additional geometry for the half-level flag. It keeps the source planes, including the coincident pair at level 1, and keeps signed UV endpoints while omitting faces with zero UV area. The block item uses the level-0 model. Both the Fountain PNG and the distinct Runic particle PNG are copied unchanged, along with four localized names. These static checks do not verify in-client cutout rendering, coincident-plane ordering, or particle behavior.

## Ritual Altar block assets

From the repository root, use the verified Bedrock Port Toolkit 0.7.3 environment. Check `--help` first, then export just the altar into a **new** directory under ignored local staging. The example uses Windows PowerShell; choose another staging directory if `altar-model-repro` already exists.

```powershell
$toolkit = '.\.local\toolkit-v073\venv\Scripts\python.exe'
$archive = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
$stage = '.local/toolkit-v073/altar-model-repro'
& $toolkit -B -m bedrock_port export-models --help
New-Item -ItemType Directory -Path $stage
& $toolkit -B -m bedrock_port export-models $archive "$stage/export" --id geometry.bg_vampirebiome_ritual_altar > "$stage/report.json"
python -B tools/content/generate_ritual_altar.py $archive "$stage/export/geometry.bg_vampirebiome_ritual_altar.json" src/gameplay/resources
```

The report identifies `minecraft:geometry[0]` in `Vampire Biomes Add-On 1.0.0 RP/models/blocks/bg/ritual_altar.json` (SHA-256 `2d000759fdae743eb3ee2480195ce04bd1e65f5eac5cbe94483ceed9c48bfaeb`). It selected one model and reported `partial` because it also listed unsupported entries outside the selection. This is an intermediate geometry export, not a Java block model or a parity verdict.

The offline importer checks the export against the independently parsed source: four cuboids, zero pivots and transforms, and all 20 directed face UVs. It uses the exported cuboids and UVs, converts entity coordinates to Java 26.3 block coordinates, and keeps missing faces absent. The export contains no material or sprite, so the importer reads the original block's wildcard `alpha_test` binding and copies the exact 32 × 32 terrain PNG (not the inventory sprite). It writes only the default blockstate, one model for all 16 states, and the PNG. The build uses those Java assets without Toolkit or the original archive. These are static checks, not client rendering or item or ritual behavior verification.

The third local build passed 140 content tests and 306 server GameTests. All three outputs matched `build/manual/feature-toolkit-assisted-port/03-ritual-altar/vampirebiomes-0.1.0.jar` byte for byte. JAR SHA-256: `e93f4da94201dce15e7f7244d177448896dbaded88168bc3b159070ea3ea47ca`.

## Runic Block assets

```sh
python -B tools/content/generate_runic_blocks.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B -m unittest discover -s tests/content -p test_runic_blocks.py -v
```

Generate the Ritual Fountain assets first for a fresh output directory. The Runic Block importer resolves both block definitions by identifier and looks up their terrain atlas entries. It verifies the shared base PNG byte for byte without rewriting it and copies the activated PNG unchanged. It writes two blockstates, four models, and four locale files. Opposite facings share rotations, and both activated breakability states use the same appearance. No items, animations, or recipes are generated.

## Cursed Bricks assets

```sh
python -B tools/content/generate_cursed_bricks.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B -m unittest discover -s tests/content -p test_cursed_bricks.py -v
```

The importer resolves the block’s single static texture through Bedrock’s `blocks.json` and terrain atlas, then copies the original PNG unchanged. It writes the default Java blockstate, `cube_all` model, matching item definition, and four localized block names. It does not modify shared assets or add recipes or loot.

## Decorated Runic Block assets

```sh
python -B tools/content/generate_runic_cloth.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B -m unittest discover -s tests/content -p test_runic_cloth.py -v
```

Generate the Ritual Fountain assets first for a fresh output directory. The cloth importer checks the shared base Runic PNG against the Bedrock underside and never rewrites it. It copies the source top and side PNGs unchanged and writes six facing variants, two cube models with distinct ends, the upright block item model, and four localized names. The offering and protection states do not change the source model; this importer does not implement their gameplay effects.

## Plasma Bottle assets

```sh
python -B tools/content/generate_plasma_bottle.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_plasma_bottle.py
```

The importer resolves the original sprite through the Bedrock item atlas and copies its PNG bytes unchanged. It writes the Java item definition, generated item model, and four localized names. It does not register the item or implement drinking, crafting, or vampire effects.

## Plasma Sack assets

```sh
python -B tools/content/generate_plasma_sack.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B -m unittest discover -s tests/content -p test_plasma_sack.py -v
```

The importer resolves the Bedrock item atlas entry and copies the original PNG unchanged. It writes the Java item definition, generated model, and four localized names. It does not register the item or implement eating, crafting, or fountain use.

## Flying Bat Ritual Scroll assets

```sh
python -B tools/content/generate_flying_bat_scroll.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B -m unittest discover -s tests/content -p test_flying_bat_scroll.py -v
```

The importer resolves the original icon through the Bedrock item atlas and copies the PNG unchanged. It writes the Java item definition, generated model, and four locales with separate name and level-description keys. It does not attach a tooltip or implement a level gate or ritual.

## Plasma Sword assets

```sh
python -B tools/content/generate_plasma_sword.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_plasma_sword.py
```

The importer resolves the original PNG through the Bedrock item atlas and copies its bytes unchanged. It writes a handheld model, Java item definition, and four localized names. It does not register the item or add combat behavior.

## Plasmatic Nucleus assets

```sh
python -B tools/content/generate_plasmatic_nucleus.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_plasmatic_nucleus.py
```

The importer reads the Bedrock face rotations, terrain atlas, and four names. It copies the side PNG unchanged and checks the existing Plasmatic Log end PNG byte-for-byte without writing it. It emits the blockstate, vertical and horizontal block models, and item definition. It does not register the block or generate gameplay data.

## Plasmatic Grass assets

```sh
python -B tools/content/generate_plasmatic_grass.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_plasmatic_grass.py
```

The importer resolves the face textures through the Bedrock block mapping and terrain atlas, copies the top and side PNGs unchanged, and checks the existing Profane Dirt with Bones underside PNG byte-for-byte without rewriting it. It writes a Java blockstate, cube model, item definition, and four exact names. This importer only writes visual and language resources. The shared main content generator owns the shovel tag; the native loot table is maintained separately. The block tills to farmland and converts to plain Profane Dirt under player-placed custom soil, matching its ordinary mining drop rather than its underside sprite. It does not convert to Vampire Path. Ambience, Silk Touch fallback, and natural spawning are out of scope.

## Profane Grass soil

```sh
python -B tools/content/generate_profane_grass.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_profane_grass.py
```

The cube model copies the source top and side sprites and reuses the existing Profane Dirt bottom sprite. The main content generator owns the shared shovel tag. Bedrock's custom loot drops Profane Dirt without Silk Touch and explicitly skips its player-break handler with Silk Touch. The referenced `loot_tables/empty.json` is absent from the archive, so the built-in Bedrock fallback is unverified. The Java loot table ports the verified drop only; it does not add a Silk Touch self-drop.

## Profane Bushes

```sh
python -B tools/content/generate_profane_bushes.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_profane_bushes.py
```

Both source definitions use cross geometry; each variant has its own sprite shared between its block and item. The generator includes only these two ported members in `profane_flowers`. The separately maintained loot tables roll a 15% wheat seed chance independently of the shears self-drop. No recipe is generated.

## Dark Mushroom

```sh
python -B tools/content/generate_dark_mushroom.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_dark_mushroom.py
```

The Bedrock block uses cross geometry and shares one sprite with its inventory item. The Java potted model reuses that sprite and has no separate inventory model. The base block and item names come from the archive; the potted labels are Java additions. The source block has no explicit loot table and its script references use the mushroom as an ingredient, not as a loot override. Native loot therefore uses a self-drop and vanilla-style pot plus mushroom drops.

## Torchiere

```sh
python -B tools/content/generate_torchiere.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_torchiere.py
```

The generator converts both body cuboids and the two crossed flame planes, retaining face UVs and copying the three original sprites. Java represents the undimmed flame with unshaded, emissive model elements and animates the eight original frames at two ticks each. This matches the source settings structurally; visual parity and cutout rendering still need a client check. The native recipe yields four from two `#minecraft:coals` over four sticks, with a coal-only unlock. The block has no scripted loot override, so the native loot table uses a default-style self-drop.

## Skull with Candle block assets

```sh
python -B tools/content/generate_skull_with_candle.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_skull_with_candle.py
```

The importer writes only the four-facing blockstate, one shared block model, and the original 32 × 32 block PNG. The model preserves the five source elements (including two wick planes), all 16 defined faces, signed UVs, the exact −10.5° skull tilt, and the source shading settings. The `is_lit` state does not select different geometry. These checks verify static assets, not live rendering. No item assets are generated.

## Skull with Candle inventory assets

Run from the repository root with the original add-on archive available locally:

```sh
python -B tools/content/generate_skull_candle_item.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B -m unittest discover -s tests/content -p test_skull_candle_item.py -v
```

Bedrock Port Toolkit 0.7.3 identified the separate `skull_candles.png` inventory icon through the source item atlas. The project importer copies that PNG unchanged and generates a flat Java item model, its item definition, and four exact source item names. No Toolkit-generated files are used. The seven outputs match the verified local JAR byte for byte. This is a static prerequisite: it does not register a block item, implement placement, or verify in-game item rendering.

## Decorative Pot

```sh
python -B tools/content/generate_decorative_pot.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_decorative_pot.py
```

The generator converts the four source cuboids and their face UVs, preserving the separate block and inventory sprites and all four source names. Eight bricks in a ring craft one pot, and picking up a brick unlocks the recipe. The source block has no loot declaration or scripted override, so the Java block uses a default-style self-drop. This is the decorative block, not a plant container.

## Profane Chest

```sh
python -B tools/content/generate_profane_chest.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_profane_chest.py
```

The model uses the closed geometry and skin of the Bedrock chest entity, not its invisible placement block or the chest boat. The Java model is static: lid motion and Bedrock hit effects are not reproduced, and client rendering still needs a visual check. The inventory icon and four names come from the archive. Eight Profane Planks around a vanilla chest craft one Profane Chest; only Profane Planks unlock the recipe. Bedrock's destruction event spawns one chest item. The Java block loot table handles only that item; the native container is responsible for dropping its stored contents. The Bedrock world-spawn inventory loot table is not a block-break table and is not imported here.

## Vampire Hunter base skins

```sh
python -B tools/content/generate_vampire_hunter.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_vampire_hunter.py
```

The active Bedrock controller indexes the three 128×128 base skins by `skin_id`: 0 = default, 1 = green, 2 = brown. Its geometry array contains only `Geometry.default`; it does not select the separate brown or green geometry files. Those files are not identical to the active model: the default has 26 bones and 64 cuboids, while the alternate files each have 21 bones and 52 cuboids and omit the default arrow rig. Brown changes the hat and dagger pivots; green has a different right-hand attachment name and pivot. The renderer handoff should use the active model as the reference, not infer geometry from the texture suffix. The imported color sprites and four names do not verify rendered parity. The skin generator does not import geometry, animations, heightmaps, sounds, or a spawn egg.

### Vampire Hunter spawn egg assets

```sh
python -B tools/content/generate_vampire_hunter_spawn_egg.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_vampire_hunter_spawn_egg.py
```

The separate generator follows the client entity's `spawn_egg.texture` key through the Bedrock item atlas and copies the original 16×16 PNG unchanged. It writes the Java item definition and generated sprite model for `bg_vampirebiome:vampire_hunter_spawn_egg`, plus four exact names under `assets/vampirebiomes_hunter_spawn_egg/lang/`. It leaves the base skin generator and its locale files unchanged. This tool generates assets only; it does not register the item.

### Vampire Hunter geometry

```sh
python -B tools/content/generate_vampire_hunter_geometry.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_vampire_hunter_geometry.py
```

The separate geometry generator writes only `assets/bg_vampirebiome/models/entity/vampire_hunter.json`. It resolves the active render controller, selects its sole default geometry, and emits the 128×128 atlas size and the 26 bones in parent-first order. Bone pivots are parent-local (the root is model-local); cube origins, cube pivots, and locators are bone-local. Coordinates remain in Bedrock Y-up model units, with local differences rounded to six decimal places. The format keeps source rotation angles in degrees, signed inflation, and per-face `[u0, v0, u1, v1]` endpoints in atlas pixels, including reversed endpoints and zero-size planes. A future client baker must apply the coordinate-basis transform and render the declared faces. The JSON is conversion data, not a vanilla baked model.

### Vampire Hunter locomotion data

```sh
python -B tools/content/generate_vampire_hunter_locomotion.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_vampire_hunter_locomotion.py
```

This importer writes only `assets/bg_vampirebiome/animations/entity/vampire_hunter_locomotion.json`. It resolves `idle`, `idle2`, `walk`, and `walk2` from the shared Bedrock animation library using the Hunter's client aliases. It keeps source bone names, loop flags, durations in seconds, procedural vector expressions, and numerically ordered keyframes with explicit linear interpolation. The four locomotion controller states retain their original selectors, blend settings, and transition gates, including references to out-of-scope states. The JSON is source data; the locomotion importer does not import combat or jump clips.

### Vampire Hunter jump data

```sh
python -B tools/content/generate_vampire_hunter_jump.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_vampire_hunter_jump.py
```

The separate importer writes only `assets/bg_vampirebiome/animations/entity/vampire_hunter_jump.json`. It preserves the non-looping 0.625-second clip, all 294 keyframes, the variant selector, and the ordered transitions and blend values for entering and leaving `jump_default`. The controller's `//` comments are ignored without changing quoted expressions. Gates that reference shooting and reloading are preserved as source data; this import does not implement those actions or jump playback.

### Vampire Hunter action data

```sh
python -B tools/content/generate_vampire_hunter_actions.py "Vampire Biomes Add-On 1.0.0 (addon).mcaddon" src/gameplay/resources
python -B tests/content/test_vampire_hunter_actions.py
```

The importer writes only `assets/bg_vampirebiome/animations/entity/vampire_hunter_actions.json`. It resolves `attack` (0.75 s), `reloading` (2.5 s), and `shooting` (0.9167 s) through the original client aliases and uses the shared channel converter. It retains all 644 keyframes, constant and procedural vectors, the variant selector, and ordered entry and exit gates. Reload and shooting keep their original idle/walk layers and blend values. This is source data, not runtime playback or AI.
