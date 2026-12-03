# Food consumption (Minecraft Java 26.3)

`PortGameplay.initialize()` registers `bg_vampirebiome:garlic`. Include `src/gameplay/resources` in the main mod resources. The item uses its original icon and English display name.

Bedrock `scripts/vb/index.js` imports `onConsume.js`, whose `bg_vampirebiome:garlic_effect` component is attached to `items/bg/garlic.json`. Java's `Item.finishUsingItem` is the corresponding completion hook. It delegates to vanilla eating for the food point and stack decrement, then checks the server-side entity tag `isVampire`. Only a tagged eater gets Poison I for 300 ticks (15 seconds). The item is not always edible, takes 40 ticks to eat, stacks to 64, and uses a 0.5 movement multiplier while eating.

The only item using `bg_vampirebiome:plasmatic_beef_effect` in the archive is `bg_vampirebiome:plasmatic_beef`. On completed use it restores four food points (4.8 saturation in Java) and applies Hunger I for 600 ticks (30 seconds) regardless of the eater's tag. Like Garlic, it cannot be eaten with a full food bar, takes 40 ticks to eat, stacks to 64, and uses a 0.5 movement multiplier. The icon and English, Spanish (Spain and Mexico), and Brazilian Portuguese names come from the archive.

Plasmatic Beef and `bg_vampirebiome:plasma_drop` share the `plasma_food` intake from Bedrock `main.js`. On completed server-side use, a player whose persistent vampire flag is true gains eight plasma from Beef or one from a Drop, with negative current plasma treated as zero and the result capped at five plus vampire level. Missing plasma and vampire level both default to zero. The `isVampire` entity tag alone does not grant plasma. A Plasma Drop can be eaten with a full food bar, takes 40 ticks, and grants no vanilla food points or saturation. It uses the original icon and the archive's English, Spanish (Spain and Mexico), and Brazilian Portuguese names.

At a crafting table, eight Plasma Drops around one Rotten Flesh make one Plasmatic Beef. Either ingredient unlocks the recipe in the recipe book. Natural acquisition of Plasma Drops and Garlic is not ported; use `/give` for manual checks in a cheats-enabled world. Vampire progression, the garlic crop and trades, and the garlic launcher are also outside this slice. The `isVampire` tag is a test/control surface for Garlic, not a transformation.

## GameTest

Run the Gradle wrapper's `runGameTest` task from the project root (see the [root README](../../README.md)). Loom loads `tests/gameplay` as a separate server-only test mod in `.local/gametest`; none of its classes or fixtures ship in the release JAR.

- `vampirebiomes:garlic_consumption` uses the public item-use and completion hooks to check interrupted and rejected use, item and food counts, and the exact Poison amplifier and duration.
- `vampirebiomes:plasmatic_beef_consumption` checks rejected, interrupted, and completed use through the public item hooks, including the 40-tick use duration, food and saturation, and the exact Hunger amplifier and duration. It sets up vampire data independently of entity tags to verify that plasma only changes on completion for vampire players, covering missing values, an eight-point gain below the cap, the level-based cap, and negative starting plasma.
- `vampirebiomes:plasma_drop_consumption` checks full-bar and hungry use, duration, interruption, stack and food data, and plasma gain, capping and vampire eligibility through public item hooks.
- `vampirebiomes:plasmatic_beef_crafting` uses the vanilla recipe manager to check the 3×3 ring, reject incomplete and rearranged inputs, and assemble one Beef. It fires the vanilla inventory advancement trigger to check that either ingredient independently unlocks the recipe and an unrelated item does not.
- `vampirebiomes:content_registration` checks the material entries, block state IDs, block-to-item mappings, and loaded mining tool tags.
- `vampirebiomes:plasmatic_bone_crafting` checks that eight Plasma Drops around a Bone produce one Plasmatic Bone, rejects incomplete and rearranged inputs, verifies that a Rotten Flesh center still matches Plasmatic Beef, and checks that either Plasmatic Bone ingredient independently unlocks the recipe.

- `vampirebiomes:slab_names` checks that each registered slab's item-stack hover name and block name use the same translation key. The server test checks component keys, not rendered strings. Separately, check `assets/vampirebiomes_slabs/lang` in the release JAR: `en_us`, `es_es`, `es_mx` and `pt_br` should each map `block.vampirebiomes_slabs.rocks_slab` and `block.vampirebiomes_slabs.mossy_rocks_slab` to the corresponding source-archive labels.

- `vampirebiomes:dead_bone_placement` runs vanilla `/place template` for `bg_vampirebiome:dead/bones/3/1` and checks that the source cell becomes a bone block with `axis=x`, not air or the default Y axis.

- `vampirebiomes:black_roots_placement` runs vanilla `/place template bg_vampirebiome:profane/black_roots/1/1 ~ ~ ~` on the isolated server. It verifies Blackstone, Profane Leaves with all three state flags false, and two stone markers: explicit air clears one, while an omitted cell preserves the other. This checks one template at placement time, not natural generation or subsequent leaf behavior.

- `vampirebiomes:profane_rocks_placement` runs vanilla `/place template bg_vampirebiome:profane/rocks/1/1 ~ ~ ~` on the isolated server. It verifies both Profane Dirt block IDs and their default states, plus a stone marker preserved by an omitted cell. The source has no explicit air; the Black Roots test covers explicit air separately.

- `vampirebiomes:profane_ruins_1` through `vampirebiomes:profane_ruins_4` run vanilla `/place template` for each saved `bg_vampirebiome:profane/ruins/1/<rotation>` in a dry 15×15×15 air fixture. Each checks a south-facing bottom outer-left tuff brick stair, both dry polished tuff slab halves, Dead Hanging Moss tips that survive beneath Profane Leaves and Chiseled Tuff, and a stone marker preserved at the omitted origin. These verify Java placement, not Bedrock rendering, placement on terrain, or natural generation.

- `vampirebiomes:foliage_profane` and `vampirebiomes:foliage_scary_profane` check registered states and block/item name keys, survival placement and persistence, shears loot, and gated decay without drops. Activated leaves can find support through either Profane Leaves variant at three face steps, not four; vanilla leaves do not bridge the search. A real vanilla oak-log break does not activate default foliage. Check `assets/vampirebiomes_foliage/lang` in the release JAR for both shared block/item keys in `en_us`, `es_es`, `es_mx` and `pt_br`.

### Foliage limits

Both variants are available in Natural Blocks or via `/give @s bg_vampirebiome:profane_leaves` and `/give @s bg_vampirebiome:scary_profane_leaves`. Decay only runs for nonpersistent leaves with `updated_bit=true`. Bedrock's `shouldDecay` in `scripts/vb/main.js` sets `DECAY_MAX_DISTANCE = 4` and excludes distance four, so the Java tick checks at most three face steps, without loading chunks. Bedrock's separate `setPersistence` walk after breaking a custom log or wood has no distance cap. The Java release does not register a block-break listener or automatically set `updated_bit` on log breaks: custom logs and wood have not shipped, and vanilla logs provide support but never trigger activation. Sapling drops, ambience, vampire-mob shade behavior, and natural Black Roots generation are not ported here.

## Profane ground

- `vampirebiomes:profane_ground_interactions` checks full-block placement and item consumption, vanilla shovel-tag membership, light dampening, blast resistance, mining progress for hand and all six source shovels, survival self-drops with and without a shovel, and no creative drops. It repeats the checks on two adjacent cells selected from world coordinates across a chunk boundary in the 20×8×20 air fixture. The player stays on one side, and both mining chunks must already be entity-ready with the drop queries inside the fixture.
- `vampirebiomes:profane_ground_names` checks each block and its matching BlockItem in Natural Blocks, then resolves both name keys against the four packaged language resources (`en_us`, `es_es`, `es_mx`, `pt_br`). This is a server-side check, not a client render check.

The two source dirt blocks have no explicit loot table or scripted loot entry; both drop themselves in survival, including the bones variant (no separate Bone drop). Java's map palette uses gray as the nearest available color for both.

Remaining source behaviors require follow-up ports: the bones variant's random tick above air requires the Java `bg_vampirebiome:fly` particle and client renderer; Profane Dirt's `is_profane_block` marker requires the per-player fog system. Custom-grass cover conversion requires the corresponding grass blocks and update logic. Neither dirt variant is added to world generation by this change.

## Vampire Path

Use a main-hand shovel on plain Profane Dirt, or find `bg_vampirebiome:vampire_path` in Natural Blocks. A side click works even with a solid block above the target. Once converted, the block does not revert when covered, and another shovel use on it has no effect. Profane Dirt with Bones is not eligible. The path uses the two original sprites and the Profane Dirt underside, a 15/16-high model and hitboxes, gravel block sounds, and the source digging times.

The Bedrock first-interaction listener (`main.js` 15531–15536, 15077–15093) checks the event item's shovel tag but later damages the player's then-current main-hand item (8506–8530). Java uses the tagged main-hand stack that actually triggered the interaction. It checks native build/adventure and world permissions, changes the target once on the server, and plays the Java grass placement sound (`use.grass` in the source). Java applies one point of ordinary tool damage, using native Unbreaking and break handling; Creative converts without tool damage. Secondary/sneak use follows vanilla dispatch, which bypasses block use while holding an item. These are Java choices, not claims about Bedrock off-hand, Creative, or timing behavior.

The source loot script (`main.js` 12159–12171, 8286–8326) gives one Profane Dirt for a survival break without Silk Touch when tile drops are enabled, and makes a separate 20% roll for an explosion that destroys the path. Java preserves these paths and respects the block-drops game rule; vanilla explosion decay is not applied on top. Silk Touch skips the source script, and the referenced `loot_tables/empty.json` is absent from the archive. Java supplies no fallback drop on Silk Touch; Bedrock's actual fallback is unverified. Other soils, grass-cover conversion, structures and world generation are unchanged.

- `vampirebiomes:vampire_path_use` exercises Minecraft's server player interaction controller: covered side use, main hand versus off hand, denied Adventure use, non-shovels, bones, repeat use, tool break, Creative and ordinary vanilla grass flattening.
- `vampirebiomes:vampire_path_loot` checks survival mining with an empty hand and a shovel, no scripted drop with Silk Touch or in Creative, denied Adventure mining, and the disabled block-drops rule for mining and explosions. It does not sample random explosion rolls.
- `vampirebiomes:vampire_path_registration` checks the block/item, both name keys against all four packaged locales, Natural Blocks, the shovel tag, hitboxes, light dampening, resistance, sound type, and digging times. Python checks the model references and source sprite hashes. Neither test checks client rendering.

## Plasmatic Bricks Slab

Three Plasmatic Bricks in one horizontal row at a crafting table make six Plasmatic Bricks Slabs. Getting Plasmatic Bricks unlocks the recipe. The Java slab uses native bottom, top, and double states and reuses the Plasmatic Bricks sprite. The source block defines half-height collision for either single slab and uses the Plasmatic Bricks texture. With block drops enabled, Survival mining with a pickaxe drops one slab from either single half or two from a double; an axe drops nothing. Java uses its native block loot and mining tag. This does not port Bedrock's separate slab explosion handler or establish the fallback for the source's missing `loot_tables/empty.json`.

- `vampirebiomes:plasmatic_bricks_slab_*` checks block and stack names in all four packaged locales, placement and merging from both slab halves, recipe layout, yield and unlock, and exact Survival mining drops with a pickaxe and an axe in the bounded Profane Ground fixture. The existing `vampirebiomes:slab_*` cases continue to check the two Rocks slab variants.

## Rocks Stairs

Rocks Stairs appear in the Building Blocks creative tab. Six plain Rocks in the Bedrock staircase layout (`A  ` / `AA ` / `AAA`) craft four Rocks Stairs at a crafting table. Picking up Rocks unlocks the recipe. The Java block uses the plain Rocks sprite and native stair orientation, corner models, and waterlogging. Its collision box is only the selected half, as declared in the Bedrock block definition. This does not reproduce or verify the separate Bedrock stair-collision script.

Survival mining with a pickaxe drops one stair; mining without a pickaxe drops nothing. This ports the source's `SELF_ON_PICKAXE` entry, not any unverified Silk Touch or explosion behavior. The archive does not contain the referenced empty loot table.

- `vampirebiomes:rock_stair_registration` checks block/item IDs, Building Blocks membership, both declared collision halves, the pickaxe tag, blast resistance, and block/item labels in four locales.
- `vampirebiomes:rock_stair_recipe` checks the recipe result, rejects wrong layouts and mixed Rocks, and verifies the recipe book unlocks on plain Rocks and not on Cobblestone or Mossy Rocks.
- `vampirebiomes:rock_stair_mining` checks ordinary mining progress by hand and with all six source pickaxes, then breaks the stair with the server player in Survival to check the pickaxe drop and no drop by hand or with an axe. The drop query stays inside the existing Profane Ground fixture and the mining chunk must be entity-ready.

### Mossy Rocks Stairs

`bg_vampirebiome:mossy_rocks_stair` is also in Building Blocks. Use six Mossy Rocks (not plain Rocks) in the same layout to craft four Mossy Rocks Stairs. Obtaining Mossy Rocks unlocks the recipe. The stair reuses the Mossy Rocks texture and the Java behavior of the plain variant. In survival it drops one Mossy Rocks Stair with a pickaxe, and none by hand or with an axe. The Bedrock evidence confirms the recipe, unlock, four names, and pickaxe self-drop; it does not establish separate mossy collision or mining timings.

- `vampirebiomes:mossy_rock_stair_registration` checks the native stair, its block item, Building Blocks membership, pickaxe tag, and block and item names in four locales.
- `vampirebiomes:mossy_rock_stair_recipe` checks the mossy recipe and ingredient-only unlock; it rejects mixed and incorrect layouts.
- `vampirebiomes:mossy_rock_stair_mining` checks the survival self-drop with a pickaxe and no drops by hand or with an axe. Python checks the mossy model references; client rendering is not checked.

### Plasmatic Bricks Stairs

`bg_vampirebiome:plasmatic_bricks_stair` is in Building Blocks and reuses the Plasmatic Bricks texture. Six Plasmatic Bricks in the same staircase layout craft four stairs; obtaining Plasmatic Bricks unlocks the recipe. The stair uses native orientation, corners, waterlogging, and collision. Bedrock declares a half-height collision box for each half; matching stone stairs is an intentional Java gameplay choice, not a claim about Bedrock physics. Source-derived mining timings are unchanged. Survival mining drops one stair with a pickaxe and nothing by hand or with an axe. Silk Touch and explosions are not covered.

All 310 post-fix server GameTests passed. The existing `vampirebiomes:plasmatic_bricks_stair_*` checks still cover registration, labels, crafting, unlock, and Survival drops. Python checks the model texture references. The new checks cover stone-stair parity and saved-state compatibility:

- `vampirebiomes:port_plasmatic_stair_parity_voxels`: collision and selection voxel sets match for all 40 dry combinations of facing, placed half, and straight or neighbor-derived corner shape.
- `vampirebiomes:port_plasmatic_stair_parity_movement`: eight routes with grounded starts and identical jump-free input through native `Player.travel`, ascending and descending in all four directions on straight bottom stairs.
- `vampirebiomes:port_plasmatic_stair_parity_saved_states`: all 80 combinations of facing, half, shape, and waterlogged flag round-trip through native block-state NBT.

These cases do not verify live client input or rendering, wet or corner traversal, or world save/reload. Source-code audit only: walls, fences, slabs, and plank stairs inherit their native Java shapes. Plain and mossy Rocks Stairs retain their half-height collision override. Fence gates inherit native gate shapes and add waterlogging in the port.

## Rocks Wall

Two full rows of plain Rocks at a crafting table make six Rocks Walls. Only Rocks unlock the recipe; Mossy Rocks cannot substitute for them. The wall reuses the plain Rocks texture and uses Java’s native wall connections, including connections to vanilla walls. Survival mining drops one Rocks Wall with a pickaxe and nothing by hand or with an axe.

Six Mossy Rocks in the same layout make six Mossy Rocks Walls. Only Mossy Rocks unlock that recipe. The mossy wall uses the Mossy Rocks texture, with the same native connections and pickaxe-only survival self-drop as Rocks Wall.

The `vampirebiomes:rock_wall_*` and `vampirebiomes:mossy_rock_wall_*` GameTests check each variant’s recipe and unlock, block/item names in all four source locales, native connections and disconnection, and survival drops. They do not verify client rendering.

## Dead Hanging Moss

`bg_vampirebiome:dead_hanging_moss` is available in Natural Blocks or via `/give @s bg_vampirebiome:dead_hanging_moss`. It hangs only from an underside, including beneath another Dead Hanging Moss segment. The original `scripts/vb/hanging_moss.js` makes the segment above a player placement `middle` if both IDs match, and restores a `tip` above a player break. The port keeps those triggers separate from template or direct state writes. Unsupported moss detaches without drops; water replaces it instead of waterlogging it. The source `main.js` adds one self-drop for survival players using shears without Silk Touch; the block has no ordinary loot.

- `vampirebiomes:hanging_moss_placement` checks the two synchronized states, source selection and collision, rejected face/support and item counts, both Profane Ruins supports (Chiseled Tuff and Profane Leaves), and segment and drop changes on player placement and mining. The 7×7×7 air fixture covers the drop queries, and mining asserts that its chunk is entity-ready. Detachment and water use the same bounded fixture for their no-drop assertions.
- `vampirebiomes:hanging_moss_detachment` checks that direct writes do not run player placement logic and that a stack detaches without loot when its support is removed.
- `vampirebiomes:hanging_moss_water` checks actual flowing water replacing the moss without loot.
- `vampirebiomes:hanging_moss_names` checks block/item registration, stack size, Natural Blocks membership, and both name components against the four packaged locale tables.

Both PNGs are unchanged source assets. The Java model uses the vanilla cross (double-sided in Java), a tip-texture item icon, and a fixed Java map color approximation. The other two tagged source variants (Profane and Plasmatic Hanging Moss) are not registered, so mixed-family support and break behavior are not covered. The four manual Profane Ruins templates use this block; no world-generation rule is added.

## Dead Dirt

`vampirebiomes:dead_dirt_interactions` checks native block/item registration and Natural Blocks membership, the four source names, Survival placement and consumption, full-cube collision, mining speeds, light dampening, and blast resistance. It checks one self-drop from normal hand or shovel mining (the source specifies no loot-table override) and the scripted shovel conversion to Vampire Path at one durability. The fixture requires an entity-ready mining chunk before checking exact drops. It does not check Dead Grass cover conversion or natural spawning.

## Dead Grass

- `vampirebiomes:port_dead_grass_soil_properties` checks native block/item registration, the default and player-placed states, Survival placement and consumption, collision, light dampening, blast resistance, and shovel mining speeds.
- `vampirebiomes:port_dead_grass_soil_loot` checks exactly one Dead Dirt item from ordinary Survival mining by hand, shovel, or pickaxe in an entity-ready chunk. It does not specify Silk Touch fallback.
- `vampirebiomes:port_dead_grass_soil_tools` checks side-face shovel and hoe use even with a block above: Vampire Path or farmland respectively, one durability, and no item consumption. A pickaxe must leave the block unchanged.
- `vampirebiomes:port_dead_grass_soil_cover` checks that placing a custom dirt or grass cover converts the lower Dead Grass to Dead Dirt, whether the lower block is player-placed or in its default state. Direct template-style cover placement alone and player placement of vanilla Dirt do not trigger this conversion. This does not claim parity for other update sources, ambience, or natural spawning.

## Plasmatic Grass

- `vampirebiomes:port_plasmatic_grass_soil_properties` checks native registration, default and player-placed states, Survival placement and consumption, full-cube collision, light dampening, blast resistance, and shovel mining speeds.
- `vampirebiomes:port_plasmatic_grass_soil_loot` checks that ordinary Survival mining by hand, shovel, or pickaxe drops exactly one **plain Profane Dirt**, not the Profane Dirt with Bones used for the underside texture.
- `vampirebiomes:port_plasmatic_grass_soil_tools` checks hoe-to-farmland conversion at one durability, including side-face use with a block above. A shovel does not convert Plasmatic Grass to Vampire Path.
- `vampirebiomes:port_plasmatic_grass_soil_cover` checks conversion to plain Profane Dirt under player-placed custom soil, whether the lower Plasmatic Grass itself was player-placed or in its default state. Direct template-style cover writes and player placement of vanilla Dirt do not trigger the conversion.

These checks do not cover Silk Touch fallback, ambience, natural generation, or Hunter spawning.

## Vampire Hunter spawn and persistence GameTests

- `vampirebiomes:port_vampire_hunter_spawn_roles` runs native fresh-spawn initialization with fixed entity RNG seeds. It requires exactly the source pairs `0/ranged`, `1/melee`, and `2/ranged` across those seeds, but does not pin a particular seed to a pair or measure spawn probabilities.
- `vampirebiomes:port_vampire_hunter_stored_roles` loads valid `combat_role` strings paired with deliberately different skins, then checks that both fields round-trip and the stored hand stacks are unchanged, including an empty hand and a damaged stack.
- `vampirebiomes:port_vampire_hunter_legacy_role_absent` checks that loading and saving older Hunter data does not infer a role from any skin or change the stored hand slots.

- `vampirebiomes:port_vampire_hunter_spawn_equipment` uses the same seeded native spawn path to check all three skin/role pairs. Melee Hunters must start with one base iron sword, ranged Hunters with one base crossbow, and both with an empty offhand. Loading saved Hunters must preserve both empty and custom hand slots. This checks base equipment only, not enchantment rates or combat AI.

- `vampirebiomes:port_vampire_hunter_tagged_player_acquisition` lets a Survival player and three Hunters tick in the server world. Neither active combat role may target the ordinary player; both must acquire the same visible player within 16 blocks once `isVampire` is added. A legacy Hunter with no combat role stays untargeted toward the player. The test reads the native target without provoking retaliation or dealing damage. It does not cover the Bedrock `vampire` entity family, target retention, or attack behavior.

- `vampirebiomes:port_vampire_hunter_player_retaliation` first checks that Hunters ignore an ordinary Survival player. After native server damage, both active roles must select that player as their attacker, while a role-absent Hunter and active-role Hunters hit by a nonplayer must remain without a target. The test checks the native damage and target results and requires no damage in return.

- `vampirebiomes:port_vampire_hunter_melee_action` checks that a Hunter ignores an ordinary, unprovoking Survival player, then approaches from outside melee reach and deals attributed damage once the player is tagged `isVampire`. It checks base attack damage of 6 separately from the Java sword modifier, not an exact equipped damage total. The `port_vampire_hunter_ranged_no_melee_action` and `port_vampire_hunter_legacy_no_melee_action` tests use the same equipped sword and skin but require no damage. The selection-only fixtures keep the player visible on an unreachable platform so their no-damage checks remain meaningful.

- `vampirebiomes:port_vampire_hunter_ranged_action` starts with an uncharged vanilla crossbow and an ordinary, unprovoking Survival player. Once tagged `isVampire`, the visible player is within 16 blocks and beyond melee reach. The test observes two live `minecraft:arrow` entities owned by the Hunter, at least 50 ticks apart. The observation window bounds the test, not the exact Bedrock reload or projectile timing. Separate cases reject firing without a crossbow, for a melee Hunter holding a crossbow, and for a role-absent Hunter holding a crossbow. The selection-only tests give ranged Hunters sticks so their no-damage checks do not depend on blocking line of sight.

- `vampirebiomes:port_vampire_hunter_spawn_egg` resolves `bg_vampirebiome:vampire_hunter_spawn_egg` through the item registry and uses it on solid ground in Survival and Creative. Each use must create one Hunter with a valid fresh skin/role pair and its role’s base main-hand item, leaving the offhand empty. Survival consumes one egg; Creative preserves the stack.

## Vampire Hunter natural placement eligibility GameTests

The four `port_vampire_hunter_natural_*` cases exercise Java 26.3’s public `SpawnPlacements` API with the `NATURAL` reason. They use the Bedrock Hunter spawn rule’s four allowed grass blocks, nearby Dirt controls, an open column versus solid overhead cover, and measured light levels 0, 5, and 6. The twilight case verifies that thunder actually lowers vanilla local brightness across the cutoff but does not make that position eligible. Each rejection has a valid vanilla on-ground fixture, so the unregistered predicate’s permissive default cannot pass. These are placement checks only: they do not exercise biome spawn lists, herd size, density, cadence, or natural generation.

## Vampire Hunter biome spawn-list registry GameTest

`port_vampire_hunter_biome_spawn_lists` reads the registered 26.3 biome attributes. Job-167 resolved the Bedrock tag filter against 89 biome definitions: 75 accepted IDs and 14 rejected IDs. Intersecting those IDs—not the tag names—with the 67 installed Java biome IDs yields 34 accepted exact matches (including `minecraft:ocean` and `minecraft:meadow`) and seven rejected exact matches (including `minecraft:river` and `minecraft:deep_dark`). The test expects one Monster entry (weight 10, herd 2–5) in each of those 34 biomes and none in any other biome or category. The 41 accepted Bedrock IDs without an exact Java match remain unmapped; no renamed or related biome is substituted.

Run `./gradlew.bat --gradle-user-home .local/gradle runGameTest` from the repository root. The registry test is expected RED until biome integration. Do not activate the entries before the source surface density limit of 2 has a separately verified native implementation; Java’s spawn potential and Monster category caps are not an exact per-Hunter count. A data-only mapping does not satisfy the registry test or demonstrate natural spawning.

## Vampire Hunter surface density GameTests

The `port_vampire_hunter_density_*` cases call the registered natural placement predicate, using actual Hunters initialized and inserted in the server world. They check allowance at 0/1 and rejection at 2, the square of chunk offsets −4 through +4 (including diagonal and mixed-axis negatives), and spawn-origin classification: a structure Hunter does not count toward the surface cap, while a surface Hunter moved under a roof still counts after a native save/load round trip. Each case starts with an empty loaded 9×9 Hunter census and removes its entities and temporary chunk tickets. These tests do not infer spawn-egg contribution, unloaded-entity parity, or natural spawn cadence.

## Vampire Hunter native spawn attempt GameTest

`port_vampire_hunter_native_spawn` uses the headless flat world’s actual desert biome, an open dark grass patch, and a server-side Survival player outside the 24-block exclusion. It explicitly runs at most 512 native Monster category attempts. The test constrains the fixture area, not the selected mob; the registered biome table and native placement, creation, and insertion paths remain in use. It checks the inserted Hunter’s skin/role, gear, and saved surface origin, then removes the player and all spawned mobs.

The attempts consume vanilla world RNG normally; the test never seeds or replaces it. The fixture and attempt bound are reproducible, not the exact draw or number of attempts. This does not verify passive tick scheduling, spawn frequency, or Bedrock cadence parity.

## Plasmatic Nucleus GameTests

The four `port_plasmatic_nucleus_*` cases check Survival block-item placement on all six faces, a single 300-tick burn, furnace smelting of one nucleus with separate coal fuel into exactly 16 registered Plasma Drops, and recipe unlock when a player obtains a nucleus (not an ordinary log). The Bedrock block records a signed face, but the nucleus has identical rotations for opposite faces and no observed script that distinguishes their signs for this block. Placement therefore checks the resulting visual axis, not a six-value state contract. These checks do not add chest loot or world generation.

## Ritual Fountain baked-model client smoke

Run from the repository root on a graphical desktop:

```powershell
$previous = $env:JAVA_TOOL_OPTIONS
try {
    $env:JAVA_TOOL_OPTIONS = "$previous -Dvampirebiomes.smoke.ritualFountain=true"
    .\gradlew.bat --gradle-user-home .local/gradle runHunterClientSmoke
} finally {
    $env:JAVA_TOOL_OPTIONS = $previous
}
```

This selects the fountain check instead of the Hunter assertions in the same bounded client launcher. It needs no world: after resource loading, it checks all ten baked block states for 46/48/46/46/44 nondegenerate faces, identical geometry and materials across half flags, the fountain face sprite, and the distinct Runic particle sprite. It inspects the native per-quad render layer for cutout faces in source regions with binary alpha, without requiring opaque faces to use cutout. Success prints `Ritual Fountain client smoke PASS`. This is not a framebuffer, in-world draw order, lighting, item rendering, or destruction-particle emission test.

## Runic Blocks baked-model client smoke

Run from the repository root on a graphical desktop:

```powershell
$previous = $env:JAVA_TOOL_OPTIONS
try {
    $env:JAVA_TOOL_OPTIONS = "$previous -Dvampirebiomes.smoke.runicBlocks=true"
    .\gradlew.bat --gradle-user-home .local/gradle runHunterClientSmoke
} finally {
    $env:JAVA_TOOL_OPTIONS = $previous
}
```

This selects the Runic Blocks, Skull with Candle, and Ritual Altar checks in the same bounded Fabric client launcher; no world is needed. With neither smoke property set, the launcher runs Hunter. If both block smoke properties are set, Ritual Fountain takes precedence.

Expect `Runic Blocks client smoke PASS: 114 baked states (18 base/activated, 96 cloth), 684 opaque faces, source sprites and oriented UVs` and `Skull with Candle client smoke PASS: 8 baked states, 16 faces per state including 2 wick planes, source sprite and layer checks, exact tilt and facing, lit/unlit parity` plus the Ritual Altar marker below, followed by a clean shutdown. The check covers six base facings, all six facings for each activated `is_breakable` value, and all 96 cloth states (six facings × two `accepts_offers` values × four `item_index` values × two `undestroyable` values). Each state must have one outward-facing opaque quad on each side of the unit cube. The cloth check distinguishes the cloth top, four cloth sides, and shared base Runic underside after each rotation. The loaded PNGs must match the Bedrock source hashes, and every quad must use the entire sprite in the expected orientation. The oracle uses the Java translation of the three source rotations (up/down, north/south, east/west), not another bake. This does not check ritual behavior, placement, mining, item rendering, in-world lighting, or framebuffer parity with Bedrock.

For Skull with Candle, the smoke compares all 16 native baked quads per state with source-derived vertices for three solid elements and two single-faced wick planes. The vertex oracle applies the exact −10.5° X tilt about the source pivot to both skull elements, then rotates each facing around the block center. Both lit states must bake identical quads and use the original PNG for faces and particles. The sprite as a whole has binary alpha and classifies as `CUTOUT`, but the 16 sampled UV regions are fully opaque and their native quads must be `SOLID`. This is not an in-world lighting, particle-emission, item rendering, or framebuffer check.

Expect `Ritual Altar client smoke PASS: 16 baked states, 20 faces per state, four source cuboids, source sprite and signed UVs, scroll/offer parity`. The smoke checks all eight `scroll_used` values with both `accepts_offers` values. All 16 baked states must have identical quads. The geometry oracle checks face vertices and winding against the four original cuboids, including the absent top and bottom faces of the two middle cuboids. The check compares the signed UV endpoints at each vertex and verifies that faces and particle material use the original terrain sprite. This does not verify framebuffer appearance, particle emission, item rendering, or ritual behavior.

### Ritual Altar neighbor culling

The same Runic smoke separately checks quads emitted by Minecraft’s native block tessellator, not just baked-model faces. It tests oak log and stone against all four horizontal sides of each of the 16 altar states. Air and the decorative pot must leave the neighbor face visible; solid stone must cull it. Job-44 emitted 0/128 faces beside the altar; Job-45 emitted 128/128 with the full-cube collision and outline preserved in every state. Expect `Ritual Altar neighbor culling PASS: 128 emitted oak log and stone faces, air and solid controls, full-cube collision and outline preserved`.

Job-45 also reported `Runic neighbor culling audit (emitted/tested): pot=8/8, skull_with_candle=0/64, ritual_fountain=0/80`. These were diagnostics at the time of Job-45, before the [batch 07 fixes](#skull-with-candle-and-ritual-fountain-neighbor-culling). The altar bug came from the manually registered Java block using default occlusion, not from the Bedrock Port Toolkit or the baked geometry.

**Manual visual check:** In a Minecraft Java 26.3 Fabric test world with commands enabled, place the block with `/setblock ~2 ~ ~ bg_vampirebiome:ritual_altar` (the altar has no block item). Place an oak log and a stone block flush against two horizontal sides at the same height. Look at each shared side through the space below the altar’s top slab: the bark or stone face should be visible, with no hole in the adjacent block. Move the blocks to the other two sides and repeat. This is a separate visual check; the automated smoke captures emitted quads, not framebuffer pixels.

### Skull with Candle and Ritual Fountain neighbor culling

Batch 07 turns the former diagnostics into assertions in the same Runic smoke. The test-only RED run on the real Fabric 26.3 client exited 1: Skull with Candle emitted **0/64** expected oak-log and stone faces and Ritual Fountain **0/80**. GREEN exited 0 with **64/64** and **80/80**, covering all four horizontal sides of all eight Skull states and all ten Fountain states. The Altar matched **128/128** in both runs, and all **24** air, solid stone, and decorative pot controls passed.

The targeted Toolkit 0.7.3 `export-models` run selected two normalized geometries with no unmatched IDs. Comparing them with the source and existing Java models confirmed gaps on every horizontal side in every tested state. The export was evidence only: no generated files were reused and no Toolkit change was needed. The native fix disables render occlusion only for these two blocks while retaining light dampening of 15. The smoke also asserts unchanged emission, skylight propagation flags, and full-cube collision and outline. It does not verify framebuffer appearance or in-world light propagation.

## Decorative bookshelves

`vampirebiomes:port_decorative_bookshelf_aged` and `vampirebiomes:port_decorative_bookshelf_old` check matching native block and BlockItem IDs, exact block and item translation keys, and Survival placement that consumes one item. Both verify a full-cube outline and collision, render occlusion, no light emission, light dampening of 4 on all six incoming faces, explosion resistance of 3, the axe tag, wood sounds, and native flammability registration with lava ignition enabled. Neither shelf provides enchanting power; a vanilla Bookshelf in the same position does. The tests do not measure light propagation in a world, live fire spread, mining time, or explosion outcomes. The focused archive tests verify all six face textures per block, four exact labels per block, and byte-for-byte regeneration. Neither test renders the block or item in a client.

Run from the repository root with JDK 25 and `JAVA_HOME` set (Windows PowerShell):

```powershell
.\gradlew.bat --gradle-user-home .local/gradle runGameTest
python -B -m unittest discover -s tests/content -p test_bookshelf_visuals.py -v
```

For a manual placement and appearance check in a fresh cheats-enabled world, run:

```mcfunction
/gamemode survival
/give @s bg_vampirebiome:aged_bookshelf 2
/give @s bg_vampirebiome:old_bookshelf 2
```

Place one of each. One item should remain in each stack. Compare the distinct side sprites, the shared Dead Planks ends, and the inventory names in English, Spanish (Spain and Mexico), and Brazilian Portuguese. This is a manual checklist, not an observed client result.

### Bookshelf crafting and recipe book

In a crafting table, place three Books across the middle row and five Dead Planks across the first two cells of the top row and all three cells of the bottom row. Leave the upper-right cell empty for **Aged Bookshelf** or put one String there for **Old Bookshelf**. Each recipe yields one shelf.

Obtaining either a Book or a Dead Plank unlocks Aged; only obtaining Dead Planks unlocks Old. The Bedrock archive lists these triggers. The OR mapping for Aged is supported by [Mojang's multi-entry Torch recipe](https://github.com/Mojang/bedrock-samples/blob/main/behavior_pack/recipes/torch.json) and the [Bedrock 26.20 Torch history](https://minecraft.wiki/w/Torch#Bedrock_Edition), which records that any one listed trigger is enough. The add-on itself was not replayed in Bedrock.

Batch 09 passed all 316 server GameTests. The four `vampirebiomes:port_bookshelf_recipe_*` tests check Survival pickup, exact output and consumption, rejection of an Oak Planks substitution or a misplaced top-row ingredient without changing the grid, unchanged vanilla Bookshelf crafting, and separate inventory-trigger controls for each shelf. These are server checks, not a client recipe-book UI test.

### Bookshelf furnace fuel

Aged Bookshelf and Old Bookshelf each burn for **300 ticks** (15 seconds at 20 ticks per second) in a regular furnace. The four `vampirebiomes:port_bookshelf_fuel_*` GameTests verify that each shelf is consumed with no fuel remainder and smelts exactly one of two Iron Ore into one Iron Ingot. A vanilla Bookshelf still does the same. Cobblestone is rejected by the fuel slot and, even when inserted directly by the test, does not ignite the furnace or change its contents. Batch 10 passed all 320 server GameTests. Smokers and blast furnaces were not tested.

### Bookshelf Survival drops

With block drops enabled, breaking either decorative bookshelf in Survival with a plain axe or an empty hand drops one stack of exactly three Books and no other item. The `vampirebiomes:port_bookshelf_drop_*` tests record no drops from either custom shelf in Creative, with block drops disabled, or with a Silk Touch axe. A vanilla Bookshelf still drops three Books with a plain axe, and Oak Planks still drop one plank.

The test-only run passed 321/323; both custom shelves failed because no Books dropped. After the fix, all 323 server GameTests passed. Silk Touch suppression in Java does not establish Bedrock's native loot fallback: the source points to an absent `loot_tables/empty.json`.

### Bookshelf explosion drops

For each decorative bookshelf destroyed by an explosion, the port rolls once. A roll strictly below 0.2 drops one stack of three Books, provided block drops are enabled. A roll at or above 0.2 does not add a drop. This ports the Bedrock script only, not the unknown native loot fallback.

The three `vampirebiomes:port_bookshelf_explosion_*` GameTests use seeded native explosions. They test rolls immediately below and above 0.2 for both variants, a passing roll with block drops disabled, and a two-shelf blast with one failing roll and one passing roll. Vanilla Bookshelf explosion loot and the earlier Survival drop tests still passed. Test-only RED: 323/326; GREEN: 326/326. The tests do not compare Java and Bedrock random streams.

### Bookshelf client smoke

Use the [Runic Blocks client smoke command](#runic-blocks-baked-model-client-smoke). It now opens a disposable integrated world in the isolated client run directory so Minecraft binds the item defaults. For each shelf, the smoke confirms six baked block faces and six quads submitted by its GUI item render state. Both paths use the shelf’s own source-linked sprite on all four sides and shared Dead Planks on the two caps. The loaded textures match the source hashes. The smoke also checks the block and item translation keys and their labels in the active locale; batch 13 exercised `en_us`.

The live negative control deliberately expected Old’s side sprite on Aged and failed on Aged’s north face. With the correct expectations, both block and item models passed; the retained swapped-side checks matched only the two shared caps on each model. Existing Runic, Skull with Candle, Ritual Altar, and neighbor-culling checks also passed. This verifies baked quads and GUI render-state submission, not framebuffer pixels or live localization in other languages.

## Bone Ribs

Batch 14 passed **329/329 server GameTests**, including `vampirebiomes:port_bone_ribs_placement`, `vampirebiomes:port_bone_ribs_wrong_face`, and `vampirebiomes:port_bone_ribs_states`. In the test-only run, all three failed as expected because the block or item was missing (326/329 passed).

Survival placement of `bg_vampirebiome:bone_ribs` consumes one item on the clicked UP face and stores the player’s cardinal direction in all four cases. Stone and a bottom slab were accepted. DOWN and all four side faces leave the stack, the clicked block, and the target unchanged, even with stone below the target. In every placed orientation, collision and selection occupy exactly 16 × 10.5 × 16 model pixels. Bone Ribs does not occlude adjacent faces; the stone control retains its normal occlusion setting. All four states round-trip through native NBT. The tests also check the matching BlockItem, 64-stack limit, separate block and item translation keys, Java hardness of 0.1, and blast resistance of 0.1. These properties do not establish Bedrock mining-time or pickaxe parity, actual blast outcomes, or client rendering.

The **6/6 focused content tests** validate the filtered Toolkit 0.7.3 export against the original archive and check the Java models, including all 12 cuboids and 72 signed face UVs. Two independent regenerations reproduced all ten resources: the blockstate, two models, item binding, two original 16 × 16 PNGs, and four locale files. Invalid intermediates left prior resources unchanged.

### Bone Ribs client smoke

Use the [Runic Blocks client smoke command](#runic-blocks-baked-model-client-smoke) with JDK 25. The integrated server sets each of the four horizontal Bone Ribs states and waits for the client to receive them. The live negative control swaps east and west only in the expected rotations: it exits 1 on the east-facing block’s first DOWN quad. With the source rotations restored, the run exits 0 and prints `Bone Ribs client smoke PASS`; the existing Runic, Skull with Candle, Ritual Altar, neighbor-culling, and bookshelf checks also pass.

All 288 baked block quads (72 per facing) match independently source-derived vertices, winding, and signed per-vertex UVs. Face and particle materials bind the original terrain sprite. All 62 quads submitted by the flat GUI item model use the separate source icon. Both loaded PNGs match their source hashes. The fixture sets block states directly, so it does not retest player placement. It checks baked geometry and GUI render-state submission, not framebuffer pixels, Bone Ribs neighbor culling or lighting, or a live Bedrock render.

### Bone Ribs Survival drops

The three `vampirebiomes:port_bone_ribs_drop_*` tests use the native server player break path. With block drops enabled, wood, stone, iron, gold, diamond, and netherite pickaxes each yield exactly one Bone Ribs item with no extra drops and take one durability damage. A wooden pickaxe on its last durability still yields one item and breaks in the same action. Empty hand, an iron axe, Silk Touch, Creative, and disabled block drops yield nothing. Hand-mining progress, the mined-stat increment, and food exhaustion match the prior Java behavior; vanilla Stone still yields one Cobblestone. Behavior RED: 330/332, with both positive cases missing the drop. Job 78 GREEN: 332/332.

Bedrock’s scripted `SELF_ON_PICKAXE` rule checks the pre-break tool’s `minecraft:is_pickaxe` item tag. Java uses its pickaxe item tag without adding a native harvest requirement or changing mining speed. This does not establish Bedrock mining-time or tool-wear parity. The referenced `loot_tables/empty.json` is absent from the archive, so Bedrock’s native fallback remains unknown; no fallback or explosion behavior was added or verified.

## Gothic Candlestick static floor model

Batch 17 uses the archive-validated Toolkit 0.7.4 floor intermediate to port `ground_0`: six elements and 32 signed face UVs, including both nonzero-UV sides of the wick plane. The `pedestal` and `candle` labels bind the same exact 32 × 32 terrain PNG. This is the unlit floor geometry before cardinal rotation and translation; there is no blockstate, registration, item, lighting, cutout setup, collision, or wall/other-amount behavior. No client rendering was checked.

`python -B tests/content/test_gothic_candlestick.py` passed 4/4 with the original archive and the staged 0.7.4 export available. Two clean regenerations matched the model and PNG byte for byte; corrupt geometry, UV, material, and pivot data left existing outputs untouched and created none in a fresh location. Job 2 also passed 332/332 existing server GameTests; those do not exercise the unregistered candlestick in-game.

Compared with Batch 16, the JAR adds only `assets/bg_vampirebiome/models/block/gothic_candlestick_ground_0.json` and `assets/bg_vampirebiome/textures/block/gothic_candlestick.png`. Both match the source-tree resources byte for byte; all 1,100 previous files are unchanged, with none removed. Local JAR: `build/manual/feature-toolkit-assisted-port/17-gothic-candlestick-model/vampirebiomes-0.1.0.jar`; SHA-256: `43e67a9a9639522a97d4adabe033e33f9dbc76a1bec2b87037681b5dddd4e639`. No catalog credit.

### Gothic Candlestick floor and wall models

Batch 18 uses both validated Toolkit 0.7.4 intermediates. The `up` face selects `ground_0`–`ground_3` for amounts 0–3. Other faces select `wall_0`–`wall_2` for amounts 0–2; no `wall_3` exists in the source. Lit and unlit states use the same local geometry and sprite. The models preserve the signed UVs, per-face materials, and eight local −90° rotations with their original pivots; block-facing transforms, lighting, collision, and client rendering are not covered.

Run `python -B tests/content/test_gothic_candlestick.py` with the local archive and both staged exports. Job 6 passed 8/8 focused content tests and 332/332 existing server GameTests. The focused tests checked all seven models against the archive, regenerated them byte for byte with `--wall-export`, and verified that corrupt inputs did not change or create resources. The new mode checks and reuses the Batch 17 sprite without writing it. The server tests do not exercise the unregistered candlestick.

Compared with Batch 17, the only additions under `assets/bg_vampirebiome/models/block/` are `gothic_candlestick_ground_1.json`, `gothic_candlestick_ground_2.json`, `gothic_candlestick_ground_3.json`, `gothic_candlestick_wall_0.json`, `gothic_candlestick_wall_1.json`, and `gothic_candlestick_wall_2.json`. Each matches the source tree byte for byte; all 1,102 previous files are unchanged, with none removed. Local JAR: `build/manual/feature-toolkit-assisted-port/18-gothic-candlestick-models/vampirebiomes-0.1.0.jar`; SHA-256: `fd31d9a33ef1334e691892360d34fd35f19dd7605ef11dbc11fed78789e48a22`. No block registration or catalog credit.

## Batch 19 parallel families

| Family | Integrated scope | New packaged assets |
|---|---|---:|
| Gothic Candlestick | Native `BlockItem`, flat source icon and four locales. Floor only: one unlit candle, `UP` placement, four player-relative facings. | 9 |
| Dead, Profane, and Plasmatic Doors | Static lower and upper models with original sprites for the closed, unflipped, north-facing pose. No registrations, item, blockstates, opening, or placement. | 12 |
| Tall plants | Static lower/upper visuals for Dead Tall Grass, Profane Tall Grass, Plasmatic Tall Plant, and Tear Plant, including the active Plasmatic upper texture. Eye and Soul flipbooks, registration, placement, and gameplay are out of scope. | 20 |
| Entity goals | Read-only audit of the 0.7.3/0.7.4 profiles against the archive: Deer and Mouse look goals, Gargoyle retaliation, and the unchanged Gargoyle Statue control. No executable AI or entity registration. | 0 |

The candlestick’s Survival tests cover one-item consumption, all four facings, rejection of non-`UP` clicks, stone, upper/double slabs, fences and walls (including existing mod equivalents), rejected lower slabs and partial supports, and removal after a deferred support recheck. The Java selection and collision boxes measure 10 × 14 × 10 model pixels and are derived from the source declaration and transform, not measured in Bedrock. An archive-based test compares transformed model geometry for all four facings. Wall mounting, stacking candles, ignition, drops, and live client rendering were not verified or added.

Job 11 passed **335/335** server GameTests. Local Python discovery found 174 content tests (`python -B -m unittest discover -s tests/content -v` runs them); the Job 8 log was not available to confirm its reported count and outcome. Test-only fixes aligned the axe-tag expectation with the existing two bookshelf IDs and stabilized the Hunter light fixtures by refreshing midnight/skylight and waiting for pending block-light work; neither changes production behavior. The synthetic [Toolkit #9 comment](https://github.com/UserTxmi/Bedrock-Port-Toolkit/issues/9#issuecomment-7317730070) isolates a planner diagnostic: a line comment in `RP/entity/` can turn an unparseable client entity into a reported missing dependency. It does not establish Bedrock runtime acceptance.

Compared with Batch 18, all **1,032 previous `assets/` and `data/` files** are byte-identical and none were removed. All 41 additions match the source tree. Local JAR: `build/manual/feature-toolkit-assisted-port/19-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `951f8f895b690300b941008eb9d1d4a7abd62a17b133de9b3d0aa412ce29e89f`. No catalog credit.

## Batch 20 parallel families

The existing [Runic Blocks client smoke](#runic-blocks-baked-model-client-smoke) now checks the Gothic Candlestick after four actual floor placements on the integrated server synchronize to the client. All **128 baked block quads** match source-derived vertices, signed UVs, and the terrain sprite. The reversed east/west control is rejected. Separately, the item submits **68 flat GUI quads** using its original inventory icon, not the terrain sprite. This verifies the baked and submitted geometry, not framebuffer pixels, wall placement, or lit states.

- **Doors:** 18 new models extend the Dead, Profane, and Plasmatic upper and lower halves with closed/flipped, open/unflipped, and open/flipped poses. The six original closed, unflipped models are unchanged. These are north-basis assets, not blockstates or door mechanics.
- **Eye and Soul plants:** 11 resources add four half models, four original PNGs, and three `.png.mcmeta` files for the Eye upper and both Soul flipbooks. This verifies the assets, not animation playback in the client or plant behavior.

Job 13 passed **176/176 Python content tests** and **335/335 server GameTests** together. Compared with Batch 19, all **1,151 previous JAR files** are byte-identical and none were removed; the only additions are the 29 assets above. Local JAR: `build/manual/feature-toolkit-assisted-port/20-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `88d95f593ab5d82e697b6aec8f4820dcd1edb009c7a976a6880f9399769fcbc6`. No new registration or catalog credit.

## Batch 21 parallel families

- **Dead and Profane Tall Grass:** Native Survival placement creates both halves and consumes one item. GameTests cover valid soil, rejected faces and obstructions, and removal of the pair when either half is broken or support is lost. The tests verify removal, not drops; source drops are not ported.
- **Gothic Candlestick:** Using another candlestick in the main hand adds one candle to the existing unlit floor block, up to four total (`amount=0–3`). The facing is preserved. Tests check consumption in Survival, no consumption in Creative, and rejection at the cap without placing a second block above. The existing single-candle client smoke passed again; it does not verify the stacked models in the client. Wall mounting and lit states remain out of scope.
- **Dead, Profane, and Plasmatic Doors:** Original flat inventory icons, item definitions/models, and names in four locales only. These assets do not register a door item or block or add placement or opening.

Job 15 passed **185/185 content tests** and **339/339 server GameTests**. Compared with Batch 20, the JAR adds **26 assets**: 10 grass resources, three candlestick stack models, and 13 door inventory resources. Among existing assets and data, only `assets/bg_vampirebiome/blockstates/gothic_candlestick.json` changed; no files were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/21-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `5f48f5fa552530571681969e198591410b82e22f028080f375f8a29b109e3b69`. No catalog credit.

## Batch 22 parallel families

Job 17 passed **188/188 Python content tests**, then the client timed out because the candlestick and tall-grass fixtures overlapped. Job 18 separated the fixtures and kept the original **400-client-tick readiness deadline**. The existing [Runic Blocks client smoke](#runic-blocks-baked-model-client-smoke) then passed both checks:

- **Gothic Candlestick:** 16 synchronized floor poses from player item use (four facings × four candle counts), **840 baked block faces** matching source vertices, signed UVs, and the terrain sprite, and **68 flat GUI quads** using the separate inventory icon. The reversed east/west control was rejected.
- **Dead and Profane Tall Grass:** two synchronized native pairs, **16 crossed-plane block quads**, and **204 GUI quads** using the upper sprite. The wrong-half controls were rejected.

These checks verify model geometry and sprite binding, not framebuffer pixels. Job 18 also passed **339/339 server GameTests**. The only JAR additions are `assets/bg_vampirebiome/blockstates/dead_door.json`, `plasmatic_door.json`, and `profane_door.json` (32 model bindings per file). All **1,207 previous files** are byte-identical and none were removed. The bindings do not register doors or implement door behavior. Local JAR: `build/manual/feature-toolkit-assisted-port/22-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `4d4e3c1596f14d9f7dea3a5427fce141d3a6ed8a3f8071526d3e2340605d0143`. No catalog credit.

## Batch 23 parallel families

- **Dead, Profane, and Plasmatic Doors:** Each now has a native `DoorBlock` and matching `BlockItem`. Survival tests cover both halves, all four facings, one-item consumption, and rejection of an obstructed upper half without leaving an orphan. The counterclockwise lower-door rule defaults to a right hinge; an unflipped custom neighbor or a vanilla oak door yields a left hinge, while a flipped custom neighbor does not. Opening from the upper half and closing from the lower half synchronize the pair; the adjacent door remains unchanged. Outline and collision bounds match the Java oak door in the tested poses. Redstone remains native Java behavior, not verified Bedrock parity; recipe, drops, and door-specific client rendering were not verified.
- **Gothic Candlestick:** Main-hand flint and steel lights floor stacks in all four facings; light emission is 6, 9, 12, or 15 for one through four candles, and 0 when extinguished. Survival and Creative tests cover wear on each ignition (including repeats and last-use breakage), repeated empty-hand extinguishing, and stacking while lit without losing facing or lit state. Unrelated items and the offhand are unchanged. This is block-state emission, not proof of light propagation, sound playback, lit rendering, particles, fire-charge behavior, or wall mounting.
- **Dead and Profane Tall Grass:** With block drops enabled, breaking either half in Survival with non-Silk-Touch shears removes the pair and yields exactly one matching item at the broken half, including when the shears are on their last use. Bare hand, Silk Touch shears, Creative, and disabled block drops yield none in the tested path. Other loot paths, including seed drops and support-loss or explosion loot, are not covered by this slice.

Job 20 passed **188/188 Python content tests**, **344/344 server GameTests**, and the existing client smoke. The client checks still cover the prior floor poses and paired grasses, not the new lit state, door behavior, or drops. All **1,131 packaged `assets/` and `data/` files** are byte-identical to Batch 22, with no additions or removals in those directories. Local JAR: `build/manual/feature-toolkit-assisted-port/23-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `11bd2451a59a94ddd76de15d5eb9f0e1934ba302e8989e2d97fc1b321f2c372f`. No catalog credit.

## Batch 24 parallel families

- **Gothic Candlestick recipe:** The crafting table yields one candlestick from a vertical column of a plain Candle, Iron Ingot, and Stick, in that order. Survival result pickup consumes one of each; wrong order, a horizontal row, and a dyed candle do not match. The recipe-book inventory trigger accepts Iron Ingot, not Candle or Stick. The shaped item-unlock limitation is already tracked in [Toolkit #17](https://github.com/UserTxmi/Bedrock-Port-Toolkit/issues/17); no duplicate was opened.
- **Dead and Profane Tall Grass:** Each seed path requires two successive `nextDouble() < 0.15` checks, not a single 15% roll. Deterministic GameTests break real pairs in Survival: both checks passing yield one wheat seed by hand or a seed plus the grass item with shears; failure of either check suppresses the seed while a qualifying shears drop remains independent. Silk Touch, Creative, and disabled block drops suppress both pools in the tested path. This checks specific outcomes, not measured drop frequencies.
- **Doors:** The live client synchronized 24 placed Dead, Profane, and Plasmatic doors closed and open. It verified 492 baked faces against the archive and 150 GUI quads across three distinct source icons, not framebuffer pixels. The three upper closed/flipped models were corrected in the local generator: the cap’s transformed direction and signed UV corner order were wrong. This was not a Toolkit export defect.

Job 23 exposed an unrelated candlestick air-click fixture issue: native placement can target the clicked replaceable cell, which still had support below it. The test now clears that support and checks the actual target; production placement behavior did not change. Job 24 passed **189/189 Python content tests**, **348/348 server GameTests**, and the live door check.

Relative to Batch 23, the only `assets/` or `data/` additions are `data/bg_vampirebiome/recipe/gothic_candlestick.json` and `data/bg_vampirebiome/advancement/recipes/building_blocks/gothic_candlestick.json`. The three `*_door_top_closed_flipped.json` models changed; the other 1,128 prior resources are byte-identical, and none were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/24-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `b4fe8bbc821d3baaa7f3a6699e10a156cd4ebdd265e866fac7a86c839f1d05d3`. One recipe receives catalog credit; none for blocks, items, or families.

## Batch 25 parallel families

- **Recipes:** Bone Ribs uses a 3-wide × 2-high rectangle of six Bones. The Dead, Profane, and Plasmatic Doors each use a 2-wide × 3-high rectangle of six matching Planks. Each recipe yields one item. Native crafting tests verify pickup, exact ingredient consumption and invalid grids; separate recipe-book tests verify the Bone or matching-Planks inventory unlock. [Toolkit #17](https://github.com/UserTxmi/Bedrock-Port-Toolkit/issues/17) already tracks shaped recipes with item-based unlocks.
- **Gothic Candlestick:** The direct Bedrock Survival player-break callback emits `amount + 1` candlesticks, independent of the tool and block-drops gamerule, unlike the general loot handler. Java tests verify one stack of 1–4 for all floor amounts, lit and unlit, including bare hand, a last-use Silk Touch pickaxe, and disabled block drops. Creative emits none. This does not cover support-loss or explosion drops.

Job 27 passed **356/358** GameTests: the mock player reported Creative independently of its breaking controller, so the two candlestick drop cases did not exercise the intended Survival path. Job 28 corrected the fixture and passed **358/358** without loosening assertions.

Compared with Batch 24, the only resource additions are four recipe JSONs and their four recipe-book advancements. All **1,133 previous `assets/` and `data/` files** are byte-identical; none were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/25-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `11e46ae2bdd5f8e9f62a06d2211eb6ce60a427c9b818000273be2c842e9c6544`. Only the four recipes earn catalog credit.

## Batch 26 parallel families

- **Wooden doors as fuel:** A real furnace burns each Dead, Profane, or Plasmatic Door for exactly 300 ticks, smelts one of two Iron Ore into one Iron Ingot, and leaves no fuel remainder. Vanilla Oak Door still burns for 200 ticks, and Iron Door is rejected as fuel.
- **Lit Gothic Candlestick:** Four floor models retain the same source-backed geometry, signed UVs, and sprites as their unlit counterparts. Only candle elements use Java 26.3’s `shade_direction_override: up`; the pedestal is unchanged. This equalizes directional shading without making the model emissive. The blockstate binds all four amounts and facings for lit and unlit. Existing client smoke passed but does not establish lit visual parity.
- **Trapdoors:** Three north-facing, closed-bottom models and three original sprites for Dead, Profane, and Plasmatic Trapdoors. No registrations, blockstates, items, open or top poses, or gameplay. The block cuboid was read directly from the archive: v0.7.4 rejects the geometry’s GUI-only `item_display_transforms` field. A synthetic resource-pack control exported the cube; adding only that field yielded `no_artifacts` despite exit 0. The reproduction is recorded in [Toolkit #19](https://github.com/UserTxmi/Bedrock-Port-Toolkit/issues/19).

Verification passed **196/196 Python content tests**, **363/363 server GameTests**, and the existing client smoke. Compared with Batch 25, the JAR adds ten assets (four lit models and six trapdoor resources). The candlestick blockstate is the only changed prior resource; the other 1,140 `assets/` and `data/` files are byte-identical and none were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/26-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `2736922a5b6b112849bfa102f5d6e8c4a7c4cd57deb317cda23c4e23dc0593e0`. No catalog credit.

## Batch 27 parallel families

- **Lit Gothic Candlestick:** The live client synchronized 16 floor ignitions from player item use (four facings × four counts). It checked emission values 6/9/12/15 and 840 baked faces against the source geometry and signed UVs. Only candle elements had the UP shade override; the pedestal did not. This is baked-model and state evidence, not a framebuffer comparison or a light-propagation check.
- **Wooden-door drops:** Java Survival breaks of either half of each custom wooden door remove both halves and yield exactly one matching item at the lower half with block drops enabled. Bare hand, iron axe, and Silk Touch axe all passed; Creative and disabled block drops yielded none. This proves direct player breaks in Java, not an observed Bedrock fallback or support-loss or explosion loot.
- **Trapdoor resources:** Nine pose models and three blockstate files complete the static open/closed, top/bottom bindings for Dead, Profane, and Plasmatic Trapdoors. There are 48 bindings total (16 per family); no trapdoor registration or runtime behavior.

Job 33 passed **197/197 Python content tests**, **366/366 server GameTests**, and the live client check. The JAR adds only the 12 trapdoor resources under `assets/` and `data/`; all 1,151 prior files in those directories are byte-identical and none were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/27-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `96f7889965536752349481d5ecbfbd04f4ca4708b016df1afc3fd2f5ed71b810`. No catalog credit.

## Batch 28 parallel families

- **Dead, Profane, and Plasmatic Trapdoors:** Native blocks and matching 64-stack `BlockItem`s. The Survival GameTest checks 24 dry, unpowered side placements (three families × four facings × two halves), one item consumed each, and manual opening and closing. The tested outline and collision bounds match the **vanilla Java oak trapdoor** and the source plate side and thickness. This is not a claim about powered or waterlogged states, full Bedrock parity, or trapdoor-specific client rendering.
- **Gothic Candlestick particles:** Server tests capture outgoing packets for all 16 floor facings/counts. At ticks 10 and 20, each source-derived offset emits one flame and then one smoke, in order, with no spread or added velocity. The test checks exactly two cycles and no additional emissions after extinguishing. It does not prove client particle rendering or framebuffer parity. The existing client smoke passed separately.

Job 35 passed **200/200 content tests** and **368/368 server GameTests**. The JAR adds ten inventory and locale resources (three item definitions, three item models, and four locale files). All 1,163 previous `assets/` and `data/` files are byte-identical and none were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/28-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `37c167cf138625184447c8252716f6df9376339882bdc08c5cfef268b261063b`. No catalog credit.

## Batch 29 parallel families

- **Recipes and unlocks:** Dead, Profane, and Plasmatic Trapdoors each use two rows of three matching Planks and yield one matching trapdoor. Native Survival tests verify pickup and consumption; the inventory unlock requires the matching plank. The 3-wide × 2-high trapdoor and 2-wide × 3-high door patterns yield different products.
- **Furnace fuel:** Each custom trapdoor and the vanilla Oak Trapdoor burns for exactly 300 ticks, smelts one of two Iron Ore into one Iron Ingot, and leaves no fuel remainder. The Iron Trapdoor is rejected and does not ignite the furnace.

Job 37 initially passed **373/379** GameTests. Its six reciprocal recipe controls incorrectly expected an empty result for a transposed grid that now matches the other recipe. The corrected controls assert the exact alternate product, no pickup, and unchanged inputs without weakening the genuine invalid-grid tests. Job 38 passed **379/379**. The saved client log confirms the existing smoke checks, not trapdoor-specific client rendering. The original Job 37 log confirms **203/203 Python content tests** (`job-37.log:206–208`, 14.102 seconds, `OK`).

Compared with Batch 28, the only added resources are the three trapdoor recipes and their three recipe-book advancements. All **1,173 previous `assets/` and `data/` files** are byte-identical and none were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/29-parallel-families/vampirebiomes-0.1.0.jar`; SHA-256: `e4b2a9eea737591ebf0d52a22f3e9e2192d892faef1baa5c8bdcc17630e5ffc7`. Only the three recipes earn catalog credit.

## Batch 30 trapdoor client smoke

The [Runic Blocks client smoke](#runic-blocks-baked-model-client-smoke) now verifies Dead, Profane, and Plasmatic Trapdoors in the live client: **48 visual poses** across four facings, two halves and open/closed states, with **288 directed baked block faces** matched against the original archive. The **three GUI meshes (18 directed faces)** use the original terrain sprites and match the source GUI translation. This checks geometry, sprite binding, and GUI transforms, not framebuffer pixels.

Verification passed **203/203 Python content tests** and **379/379 server GameTests**. The production JAR is byte-identical to Batch 29: `build/manual/feature-toolkit-assisted-port/30-trapdoor-client/vampirebiomes-0.1.0.jar`; SHA-256: `e4b2a9eea737591ebf0d52a22f3e9e2192d892faef1baa5c8bdcc17630e5ffc7`. No production change or catalog credit. Gothic Candlestick fire-charge ignition remains deferred pending a Bedrock runtime observation.

## Batch 31 animated tall plants

Eye Tall Plant and Soul Plant now place as native dry pairs in Survival. A successful top-face use consumes one item for both halves. The tests cover invalid faces, blocked headroom, farmland rejection and no same-species replant; both plants accept tested Profane Grass and Rooted Dirt supports, and only Soul Plant accepts Plasmatic Grass. The fixtures check pair cleanup after breaking a half or replacing valid support with Stone. Wet placement, source drops, special interactions, and natural generation are not verified.

Job 42’s Python run passed; local discovery found 203 content tests, but the original execution log was unavailable to confirm the job count. The client initially used the wrong atlas key; Job 43 corrected the lookup and passed **381/381 server GameTests** and the live atlas check. It checks four source-selected sprites: Eye lower is static, Eye upper cycles seven frames at four ticks each, and each Soul half cycles 32 frames at three ticks each. This verifies live atlas timing, not rendered plants in a world or framebuffer pixels.

Compared with Batch 30, the only resource additions are `assets/bg_vampirebiome/blockstates/eye_tall_plant.json` and `assets/bg_vampirebiome/blockstates/soul_plant.json`. All 1,179 prior `assets/` and `data/` files are byte-identical and none were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/31-animated-tall-plants/vampirebiomes-0.1.0.jar`; SHA-256: `2abc1a3098397f5547e3fd1c15914625107411303c278e2b19407127d62382d0`. No catalog credit.

## Batch 32 animated plant inventory

The native items now use flat GUI models: Eye Tall Plant shares its source-backed seven-frame upper-block atlas sprite; Soul Plant uses its separate static source inventory sprite. The Runic Blocks client smoke verified two submitted GUI models (162 quads), both sprite bindings, distinct `en_us` item and block translation keys, and the existing live atlas cycles. Python checked the original asset bindings and four locales. This does not verify framebuffer pixels, in-world animation, wet placement, drops, special interactions, or natural generation.

The integrated run passed **226/226 Python checks** and **381/381 server GameTests**, including both existing native plant cases. Compared with Batch 31, the JAR adds exactly nine resources (two item definitions, two item models, one Soul PNG, and four locale files); all 1,181 prior resource entries are unchanged and none were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/32-plant-inventory/vampirebiomes-0.1.0.jar`; SHA-256: `afcb42a868199068a81783dcc1dc4b63d0b76decc5c356f402f1776539d5c3a7`. No catalog credit or publication.

## Batch 33 animated plant water contact

`vampirebiomes:port_animated_plant_break_water` verifies both pairs stay intact while dry. When horizontal flowing, non-source water reaches the lower half, water replaces it and the upper half clears; the Dirt support and adjacent water remain. The original Bedrock block definitions statically declare `on_liquid_touches: popped` for water. This is not a Bedrock runtime observation and does not verify upper-half first contact, bucket interaction, underwater placement, lava, or drops.

**226/226 Python checks, 382/382 server GameTests, and all 14 client smoke markers** passed. All 381 previous server cases and 14 previous client markers were retained; the client checks preserve inventory presentation and atlas timing, not water behavior. All 1,190 `assets/` and `data/` entries are byte-identical to Batch 32. The only changed JAR entry is `NativeAnimatedTallPlantFamily.class`. Local JAR: `build/manual/feature-toolkit-assisted-port/33-plant-water/vampirebiomes-0.1.0.jar`; SHA-256: `13138b11a91e2c765d12aea66b0feef02ddc58c6bd263a7c1e864928439c25f5`. No catalog credit or publication.

## Batch 34 Red Spider Lilly

The same-ID BlockItem places Red Spider Lilly on tested Rooted Dirt, Profane Grass, and Dead Dirt in Survival, consuming one item. `vampirebiomes:port_spider_lilly_placement` verifies the 64-stack limit, distinct translation keys, empty collision, 12×12×12 selection, support-loss cleanup, and rejection without consumption on invalid support, side use, or blocked space. Vanilla Poppy placement remains unchanged. The original PNG is shared by the native crossed block and flat item models. Python checks the archive bindings and four locales. No potting, water reaction, drops, natural generation, or new live visual check was verified.

**228/228 Python checks, 383/383 server GameTests, and 14/14 existing client smoke markers** passed. All 382 Batch 33 server cases and all 14 client markers remained. The JAR adds nine assets; all 1,190 prior asset/data entries are byte-identical and none were removed. Local JAR: `build/manual/feature-toolkit-assisted-port/34-spider-lilly/vampirebiomes-0.1.0.jar`; SHA-256: `388573d13f1115e777d2a87f3aff9d0818bc2d9cc36f9218c014428eeda24d2c`. Credit: one block, no separate item or other catalog entry.

## Batch 35 Spider Lilly dye

One Red Spider Lilly crafts one Red Dye in Survival. The native crafting and unlock cases verify ingredient consumption, the flower-only recipe-book unlock, rejection of wrong inputs, and preservation of existing red-dye recipes. Toolkit's scoped recipe report identified the source, but conversion emitted nothing: the unlock item was unresolved, and including the original same-ID block and replacement item also triggered duplicate-ID diagnostics ([Toolkit #20](https://github.com/UserTxmi/Bedrock-Port-Toolkit/issues/20)). The Java recipe and advancement were written manually; model export does not apply.

The first integration and `server-red.xml` reproduction failed only the existing Gothic Candlestick particle fixture: the tested position was Obsidian rather than the candlestick. After giving that test a dedicated structure, the final run passed **233/233 Python checks, 385/385 server GameTests, and all 14 existing client smoke markers**. All 383 previous server cases were retained. The JAR adds exactly the recipe and its unlock advancement; all 1,199 prior resources and all other JAR entries are byte-identical. Local JAR: `build/manual/feature-toolkit-assisted-port/35-spider-lilly-dye/vampirebiomes-0.1.0.jar`; SHA-256: `a04f6431016f3ccf8e87a24592771a76faa2de61a47a668fd9ae5136390a8757`. One recipe earns catalog credit. No publication.

## Batch 36 Spider Lilly water contact

`vampirebiomes:port_spider_lilly_water` verifies that horizontal flowing, non-source water replaces Red Spider Lilly on Dirt and Profane Grass. The two supports and adjacent water sources remain, and an isolated dry control stays intact. The original block declares `on_liquid_touches: popped` for water; that is static source evidence, not a Bedrock runtime observation. Buckets, underwater placement, lava, drops, potting, and natural generation were not verified.

The supplied run passed **235/235 Python checks, 386/386 server GameTests, and all 14 existing client smoke markers**. All 385 prior server cases were retained; the client checks are preservation, not Lilly water coverage. The JAR changes only `NativeSpiderLillyBlock.class`; all 1,201 asset and data entries are byte-identical. Local JAR: `build/manual/feature-toolkit-assisted-port/36-spider-lilly-water/vampirebiomes-0.1.0.jar`; SHA-256: `88cc1c331e2c1ac472972d46600b7c93b99a25ed41fc1b9ba47b6fdf84505610`. No additional catalog credit.

## Batch 37 Spider Lilly client

The live client check observes synchronized player placement and verifies the four directed cross faces, 98 GUI quads with directed front/back UVs, the shared original PNG, and distinct `en_us` item and block translation keys. It checks submitted geometry and bindings, not framebuffer pixels.

> Red Spider Lilly client smoke PASS: synchronized player placement, 4 directed cross faces, 98 GUI quads with directed front/back UVs, shared source PNG and distinct en_us keys

**235/235 Python checks, 386/386 server GameTests, and 15/15 client smoke markers** passed. All Batch 36 server cases and 14 prior client markers were retained. The production JAR is byte-identical to Batch 36, with all 1,201 asset/data entries unchanged. Local JAR: `build/manual/feature-toolkit-assisted-port/37-spider-lilly-client/vampirebiomes-0.1.0.jar`; SHA-256: `88cc1c331e2c1ac472972d46600b7c93b99a25ed41fc1b9ba47b6fdf84505610`. No additional catalog credit.

## Batch 38 flora and dyes

The grouped port adds Dead Flower, Despair Flower, and Midnight Flower; Lost Plant and paired Tear Plant; and seven shapeless dye recipes with source-backed inventory unlocks. The native cases cover placement and support controls, understory water contact, Despair proximity, and Survival dye crafting and unlocks. The client run preserves existing smoke assertions; it adds no flora rendering or framebuffer claim. Tear reuses the existing static half assets. The scoped block report missed Tear's commented JSON ([Toolkit #9](https://github.com/UserTxmi/Bedrock-Port-Toolkit/issues/9)); the dye recipes were built from the archive, not Toolkit conversion output ([known issue #20](https://github.com/UserTxmi/Bedrock-Port-Toolkit/issues/20)). No fresh geometry export.

Job 24 passed **241/241 Python checks (63.498 s), 395/395 server GameTests, and all 15 existing client smoke markers**. All 386 prior server cases remained, with nine added. The integration receipt spans 119 s; Gradle reported 51 s. Those durations are not additive. The production JAR adds 47 resources (33 assets and 14 recipe/advancement files) and four classes, changes three class entries, and removes nothing. All 1,201 prior resources are byte-identical. Local JAR: `build/manual/feature-toolkit-assisted-port/38-flora-and-dyes/vampirebiomes-0.1.0.jar`; SHA-256: `c3260a0059bc40c8eccfd9d5b4aadcb5ab1f192a4fdc6aacdb0cc8b4ec45ad74`. Credit: five blocks and seven recipes, with no separate BlockItem or natural-generation credit.

## Batch 39 chests and bone soils

Dead and Plasmatic Chests each have a same-ID BlockItem and an independent 27-slot menu. The native cases cover Survival placement and facing in four directions, one-item consumption, adjacent chests staying separate, and exact inventory transfer. A native structure serialization round trip preserves facing, block-entity identity and inventory; this is not a server restart. Seeded loot, lid animation, and new live chest rendering were not verified. The two shaped recipes and their unlock advancements were checked against the archive **statically only**; crafting, consumption, and unlock were not exercised at runtime.

The bone-soil case compares new Dead Dirt with Bones with the existing Profane variant: Survival placement and item consumption, full-cube outline and collision, light dampening 4, explosion resistance 0.65, shovel tagging, hand and six shovel break-progress checks, and support for Red Spider Lilly. It does not verify loot or natural generation.

Job 26 passed **243/243 Python checks (26.122 s), 398/398 server GameTests, and all 15 existing client markers**. The three new cases retain all 395 prior server cases. Integration elapsed 83 s; Gradle reported 52 s. Compared with Batch 38, the JAR adds 28 resources and one class, changes the shared shovel tag and nine classes, and removes nothing. Local JAR: `build/manual/feature-toolkit-assisted-port/39-chests-and-bone-soils/vampirebiomes-0.1.0.jar`; SHA-256: `a791efe4497ef5ac6ed6915f90b2009ae9dd5b0dfa4732b7c0295277bb282d9f`. Credit: three blocks, no separate BlockItems or recipes.

## Batch 40 short grass and chests

The Dead and Plasmatic Chest recipes and their inventory unlocks now have native Survival GameTests. Each uses a ring of matching planks around its existing center ingredient (vanilla chest for Dead, gold ingot for Plasmatic); the tests also preserve the Profane recipe and unlock. All three packaged recipes and advancements are unchanged. This adds runtime recipe evidence, not a restart, seeded-loot, or lid-animation check.

Dead Short Grass is new; Profane Short Grass keeps its registry ID. The shared server cases cover placement, unsupported soil cleanup, flowing water and loot controls. The Profane loot update gates the Survival drops and uses a source-derived 2.25% seed chance; the test checks allowed quantities, not the observed long-run rate. Chiseled Dead Planks keep their ID and recipe; the lighting test checks zero emission, light dampening 4 and full collision, with plain plank behavior preserved. No new client or framebuffer assertion.

Job 28 passed **412/413 GameTests**; only the existing Gothic Candlestick particle test failed (7 ticks where 10 were expected). The lighting fixture had written outside its structure and could leave a pending block tick in the particle grid. Job 29 bounded the lighting fixture, moved the particle grid to a separate height, and checks for queued ticks before placement; the cadence expectation remains 10. Job 29 passed **413/413 GameTests, 244/244 Python checks (55.967 s), and all 15 existing client markers**. All 398 prior server cases remained.

Against Batch 39 the JAR adds 10 resources and two classes, changes the Profane Short Grass loot table and four classes, and removes nothing. Local JAR: `build/manual/feature-toolkit-assisted-port/40-short-grass-and-chests/vampirebiomes-0.1.0.jar`; SHA-256: `3a1262df8cbda051c389e77078f686f2e49c0d717da9326d0c57d91d96b1a844`. Credit: one block and two recipes; existing Profane Short Grass, Chiseled Dead Planks, and Profane Chest recipe are not counted again.

## Batch 41 long grass and chest recovery

Dead Long Grass is a new single-cell block with a matching BlockItem; Profane Long Grass retains its existing ID. The six new grass cases check placement and support for both forms, plus flowing-water contact and loot for Dead. The Profane loot-table update is packaged, and prior Profane loot coverage is retained. No long-run seed rate or new live grass visual comparison is claimed.

The three chest recovery cases break a filled Dead, Plasmatic, or Profane Chest with an iron axe in Survival. Each break yields exactly one chest, 25 carrots, and two apples. The recovered chest is empty when placed again. Dead and Plasmatic gain self-drop tables; Profane retains its table. This is not seeded loot, server-restart persistence, lid animation, or general break-tool parity.

Job 31 passed **422/422 server GameTests, 246/246 Python checks (27.181 s), and all 15 existing client markers**. All 413 prior server cases remained; nine cases were added. The recorded integration window was 91 s; Gradle reported one minute. The JAR adds 12 resources (nine assets and three loot tables), changes the Profane Long Grass loot table and four classes, and removes nothing. Local JAR: `build/manual/feature-toolkit-assisted-port/41-long-grass-and-chest-recovery/vampirebiomes-0.1.0.jar`; SHA-256: `d9cfbd85b7a6c6236c10a5985f5838f46aaad5bcb90da12dd71e40e397d063a4`. Only Dead Long Grass earns credit; no existing block, BlockItem, or recipe is counted again. Development is paused after this batch.

## Vampire Hunter automated client smoke

From the repository root, run `./gradlew.bat --gradle-user-home .local/gradle runHunterClientSmoke` on a machine with a graphical desktop. This opt-in client-only test mod uses `.local/hunter-client-smoke/`, not the usual client or server GameTest directories. Gradle bounds the run to three minutes.

After client resources load, the test queries the real render dispatcher for `bg_vampirebiome:vampire_hunter`. Before renderer registration, it must fail with `Hunter client smoke: missing living renderer for bg_vampirebiome:vampire_hunter`. Once a renderer exists, the test creates a fresh seed-73 integrated world, spawns three Hunters on the integrated server with native load data (`variant` 0, 1, 2), then waits up to 200 client ticks for their IDs and synchronized variants before checking render-state texture selection. It separately captures quad vertices emitted by the renderer's model, comparing all 320 quads, including planes, against the packaged geometry's transforms and signed UV endpoints. The mesh oracle expects Java model units at 16 units per block and feet at model Y=24. The rest check still compares every quad before calling animation setup. The separate locomotion check calls the registered model's animation setup with tracked variant entities at ages 2 and 3 ticks (0.10 and 0.15 seconds). It uses archived numeric samples for the upper body, right hood, and right leg and checks the resulting hood and leg quads. Fixture inputs use the native walk-animation speed as the movement-speed input; they cover both ranged variants at 0, 0.1 and 0.2, plus alternate idle below 0.05, the airborne entry gate, and walk at 0.05. Source bone names `upper_body`, `right_hood`, and `rightLeg` bind exactly; the source's `right_leg`, `left_leg`, `left_hand`, `right_hand`, `leftarm` and `rightarm` do not match the active geometry byte-for-byte. The test does not infer aliases or claim that unresolved channels are bound. The jump check uses two grounded-to-airborne transitions per tracked Hunter (ages 101 and 149 ticks), samples the root and right-leg transforms from the original clip at 0.30 seconds after each takeoff, and checks an idle leg pose after landing. Skins 0 and 2 must play the sampled jump; skin 1 must retain idle. At 0.925 seconds airborne, the fixture rejects a repeated 0.30-second jump pose because the 0.625-second source clip is non-looping. It does not require a held terminal frame. The melee fixture requests two rounds of native server swings and waits for each tracked client Hunter to observe the swing. It compares hood and leg quads to the archived attack pose 0.30 seconds after entry, past the source's 0.25-second transition. Only skin 1 should show the attack; skins 0 and 2 retain idle. After each swing ends it checks idle recovery, then repeats to verify the clip timer resets. This verifies visual swing playback only, not damage or AI. The reload fixture equips charged vanilla crossbows on the integrated server, waits for the tracked client equipment, and checks the source reload pose at 0.30 seconds with half idle and half walk on skins 0/2. Skin 1 must remain in idle. Replacing the equipped stacks with uncharged crossbows checks the source exit when neither charged nor using an item. The fixture does not start use on a charged crossbow: vanilla firing does not set the synchronized item-use flag, so manufacturing that combination would not test an actual firing signal. The shooting fixture then fires real vanilla crossbows from all three integrated-server Hunters. It waits for a tracked `minecraft:arrow` with each Hunter as its owner before sampling the archived shooting pose 0.30 seconds later. Skins 0/2 layer shooting over half idle and half walk; skin 1 must retain idle despite a genuine shot. The earlier charge-clear fixture still requires locomotion recovery without a shot. Expect `Hunter client smoke PASS: dispatcher, 320 rest faces, three variant textures, locomotion, jump, melee, reload and shooting samples` followed by a clean shutdown. This is not a framebuffer or impact-damage check.

## Client smoke check

1. In a fresh cheats-enabled world with the mod, run `/gamemode survival`, `/difficulty normal`, and `/give @s bg_vampirebiome:garlic 3`. Check that the stack is named **Garlic** and renders with the garlic icon.
2. With a full food bar, try eating the garlic. It should not start eating, use an item, or apply Poison. If the food bar is already low, try this in a fresh world first.
3. Lower your food bar by sprinting and jumping. Run `/tag @s remove isVampire` if needed, then start and release use before two seconds. The stack and food bar should be unchanged and no Poison should appear.
4. Hold use to completion. The stack should decrease by one, the food bar should gain half a shank, and no Poison should appear.
5. Run `/tag @s add isVampire` and eat another garlic while hungry. The same nutrition and stack change should occur, and Poison I should appear for 15 seconds. Remove the tag with `/tag @s remove isVampire` when finished.
6. Run `/give @s bg_vampirebiome:plasmatic_beef 2`. Check the **Plasmatic Beef** name and icon, then eat one while hungry. The stack should decrease by one, the food bar should gain two shanks (up to full), and Hunger I should appear for 30 seconds. Repeat with `isVampire` to check it makes no difference.
7. Run `/give @s bg_vampirebiome:plasma_drop 9` and `/give @s minecraft:rotten_flesh`. Eat one Drop with a full food bar, then put the eight remaining Drops around the Rotten Flesh at a crafting table. The result should be one Plasmatic Beef. This checks consumption and crafting, not the persistent vampire flag or natural acquisition.
