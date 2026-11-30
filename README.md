# Vampire Biomes Java

A partial native Fabric port of the Vampire Biomes Bedrock add-on for **Minecraft Java Edition 26.3**. You can try the ported blocks, crafting, consumables, and manually placed structures today. Natural world generation, mobs, and full vampire progression are not yet available.

## Port progress

![Estimated overall port completion: 21%](https://progress-bar.xyz/21/)

**21% estimated overall completion** · **358 of 807 catalog entries ported (44.36%)**. Catalog coverage counts entries, not gameplay parity.

| Source inventory | Ported / total | What's included |
|---|---:|---|
| Blocks | **67 / 145** | Includes Vampire Path, Rocks Stairs, both Rocks Wall variants, Plasmatic Bricks with slab, stair, and wall variants, Dead, Profane, and Plasmatic Logs and Wood in regular and stripped forms, Chiseled Dead Planks, Dead and Profane Planks with slab and stair variants, Dead and Profane Fences and Fence Gates, Plasmatic Planks with slab, stair, fence, and fence gate variants, Dead, Profane, and Plasmatic Branches, Profane Vine, Profane Sapling (partial gameplay), Dead Leaves, Dead Side Flower, Dead Sapling, Profane Short Grass, Profane Long Grass, Profane Grass soil, Profane Bush, Messy Profane Bush, Dark Mushroom, Torchiere, the decorative Pot, Profane Chest, Dead Dirt, Dead Grass, and Plasmatic Grass. Block-item forms are counted here only. |
| Standalone items | **8 / 173** | Five materials and three consumables. |
| Entity types | **0 / 46** | 0/20 identifiable mobs, 0/23 auxiliary types (such as vehicles, props, and projectiles), and 0/3 unclassified (`flying_entity`, `guide`, `vampire_summon`). These are parts of the same total. |
| [Structure templates](tools/world/README.md) | **240 / 311** | Manual placement only: 48 Dead, 16 Black Roots, 16 Profane Rocks, 4 Profane Ruins, 12 Profane Bush, all 48 Profane Fallen Logs templates (8 plain, 24 vined, 16 leafy), 28 Profane Trees, 4 Profane Portal rotations, 28 Dead Trees, and 36 Profane Dry Lakes (9 layouts × 4 rotations). Counts are template files, including saved variants and rotations. |
| Recipes | **43 / 132** | Includes the three active Dead Wood, Profane Wood, and Plasmatic Wood recipes, three plank recipes, four plank slab and stair recipes, four Dead and Profane fence and fence gate recipes, and five active Plasmatic Planks recipes (base planks, slab, stairs, fence, and fence gate). Also includes six registered branch recipes and the Torchiere, Pot, and Profane Chest recipes. Deprecated stripped-wood recipes are not counted. |

The structure dependency audit decoded all 311 source templates in the original Bedrock archive, with 0 undecodable. All 39 world tests passed. Decoding is an audit result, not a port or natural-generation check. The four Profane Portal rotations were verified for manual placement only, not for activation, teleportation, or natural generation.

Dead and Profane Logs and Wood support axis-oriented placement and axe stripping that preserves the axis. These are block behaviors, not natural log or tree generation. The three plank blocks use standard Java opacity rather than Bedrock's light dampening value of 4. In Java, mining a single Dead or Profane Plank Slab drops one slab, and mining a double slab drops two. Bedrock loot parity for these slabs is unconfirmed.

Each branch family has two registered recipes that use the same input: one branch of that family. All six recipes were checked independently by recipe ID; player selection between recipes with the same input was not verified. Each branch family was verified to burn for 300 ticks as fuel. Natural generation is unchanged.

Profane Sapling counts as one registered block, with no separate standalone item, recipe, or structure template. Placement on supported soil, replacement by flowing water, and tree growth were verified. Growth has a 12.5% chance per random tick and a 45% chance per bone meal use, using seven existing Profane Tree templates with runtime rotations. If growth is obstructed, the placement volume is left unchanged. Survival insertion into and removal from a vanilla flower pot were also verified: insertion consumes one sapling, and removal returns it. Neither sapling growth nor potting adds catalog entries or counts toward natural world generation. When broken without shears, Profane Leaves have an effective 2.5% chance to drop a Profane Sapling; shears drop the leaf block itself.

Dead Sapling placement, tree growth, and flower-pot insertion and removal were verified. Dead Leaves again have a 2.5% chance to drop a Dead Sapling when broken without shears. Sapling growth adds no new templates or natural world-generation credit.

Profane Short Grass placement on supported soils and replacement by water were verified. When broken, it has a 15% chance to drop wheat seeds independently of the grass block it drops when cut with shears. No natural-generation credit was added.

Profane Long Grass is a separate registered block from Profane Short Grass. Its placement, water behavior, and loot were verified separately, with no natural-generation credit.

Profane Grass is a soil block, distinct from the Short and Long Grass plants. A hoe tills it into farmland, and placing Profane Dirt or Profane Grass above it converts the covered block to Profane Dirt; ordinary Stone or Dirt cover does not. Breaking it without Silk Touch drops one Profane Dirt. The Silk Touch fallback is unconfirmed, and ambience and fog are not ported. These checks add no natural-generation credit.

Profane Bush and Messy Profane Bush were verified as distinct registered blocks. Neither adds recipes, structure templates, or natural-generation credit.

Dark Mushroom placement, water behavior, and flower-pot interaction were verified. The potted form adds no separate item, and this batch adds no structure templates or natural-generation credit.

Torchiere emits light level 14. Its verified recipe accepts coal or charcoal, but only coal unlocks it. The animation is packaged; its in-game client appearance has not been verified.

The verified decorative Pot recipe crafts one Pot from eight bricks arranged in a ring. Obtaining a brick unlocks the recipe. This adds no campsite template or natural-generation credit.

Profane Chest has 27 independent inventory slots. Tests verified that closing and reopening the chest preserves its inventory, breaking it drops the exact contents, and a structure save-and-place round trip preserves those contents. Eight Profane Planks around a vanilla chest craft a Profane Chest; obtaining Profane Planks unlocks the recipe. The model is static. These checks do not verify lid animation or initial campsite loot, and add no campsite, natural-generation, or entity credit.

Vampire Hunter is a partial port. Server tests verified entity registration, 26 health points, 0.6 × 2.4 block dimensions, and save/load for variants 0–2. The packaged geometry was verified against the active source model: 26 bones, 64 cuboids, 320 faces, and 10 zero-thickness planes. A real-client smoke test verified renderer dispatch, 320 baked faces with signed UVs, and selection of all three textures on synchronized hunters. All 84 content tests passed for the spawn egg batch. Job-176 passed 244 server GameTests and the real-client smoke test. The production JAR excludes the client test fixture. Four source locomotion clips and their gates were verified as data packaged in the JAR. A real-client playback test verified sampled hood and leg poses from all four idle and walk clips at 0.10 and 0.15 seconds, and confirmed 320 resting faces and all three skins. These samples do not establish animation timing parity or behavior for unmatched tracks. The separate non-looping jump clip lasts 0.625 seconds and contains 294 keyframes. Its variant gates were verified, and regeneration reproduced the packaged jump data byte for byte. A real-client test sampled the jump pose at 0.30 seconds on two takeoffs with skins 0 and 2, confirmed that skin 1 stayed idle, and checked landing recovery and that the clip did not loop at the negative sample. These checks do not establish exact transition timing. All 644 action animation keys and their gates were verified as data. Regeneration produced a single action resource that matched the copy packaged in the JAR byte for byte. A real-client melee playback test observed two synchronized swings, verified the sampled melee pose at 0.30 seconds for skin 1 and its recovery, and confirmed that skins 0 and 2 did not play the melee pose. A real-client reload test verified the sampled pose at 0.30 seconds layered over locomotion for skins 0 and 2, checked cancellation, and confirmed that skin 1 did not play the reload pose. The reload test does not verify a second reload. Fresh Hunters choose from three equally weighted skin/role pairs: 0/ranged, 1/melee, and 2/ranged. The saved combat role persists independently of skin, and legacy saves without a role retain that absence. Fresh Hunters receive base gear by role: an iron sword for melee or a crossbow for ranged. Loading a saved Hunter preserves empty hands and custom equipment. Enchantment and equipment-drop parity were not verified. Both roles proactively select a visible nearby Survival player tagged `isVampire`, but not an ordinary player. After being hit by an ordinary Survival player, both roles select that player as a target. Nonplayer attackers and Hunters without a combat role do not trigger this targeting response. The targeting tests do not verify a counterattack against an ordinary attacker or targeting of vampire mob families. A separate test verified that a melee-role Hunter approaches a tagged Survival player and deals damage attributed to the Hunter. Its base attack damage is 6, independent of held-item modifiers; the exact damage with equipment was not verified. Ranged-role and legacy Hunters without a role did not melee even with the matching skin and an iron sword. A ranged-role Hunter holding a crossbow fired two arrows owned by that Hunter at least 50 ticks apart with a visible selected target within 16 blocks. The ranged-role negative case without a crossbow did not fire, and melee-role and roleless Hunters did not fire even when holding a crossbow. The server tests do not establish exact firing cadence or arrow impact. A real-client test verified the shooting pose at 0.30 seconds over movement layers for skins 0 and 2 when the client tracked an arrow owned by the Hunter. Skin 1 and charge cancellation did not trigger the shooting pose. These samples do not establish late-tracking parity, and no framebuffer comparison was performed, and natural spawning and campsite behavior were not verified. The Hunter spawn egg was verified in Survival and Creative, including its Creative tab listing, original sprite, and names in four locales. The implicit spawn egg does not add a catalog entry or count toward natural generation. The Hunter placement predicate was verified: the position must be at the surface over a vanilla Grass Block, Profane Grass, Dead Grass, or Plasmatic Grass, with brightness from 0 to 5 inclusive, calculated without weather darkening. The packaged spawn list byte-matched the generated list of 34 unique exact biome IDs. It registers the Hunter in the monster category with weight 10 and group sizes of 2–5. The verified density rule caps loaded surface-origin Hunters at two in a 9 × 9 chunk area centered on the candidate chunk. They still count after moving underground or being saved and reloaded; structure-spawned Hunters are excluded. These checks do not establish observed natural spawning, spawn cadence, or parity for unloaded Hunters. The Hunter still does not count as a completed entity.

Dead Grass is now a registered soil block. Tests verified that it drops one Dead Dirt when broken without Silk Touch, converts to Vampire Path with a shovel or farmland with a hoe at a cost of one durability point, and turns into Dead Dirt when a player covers it with Dead Dirt or Dead Grass. The job-154 run passed 232 GameTests, content checks, and JAR verification. Ambient behavior, the Silk Touch fallback, and spawning were not credited.

Dead Dirt drops itself when broken in Survival. Converting it to Vampire Path with a shovel applies one point of durability damage. All 88 content tests and 228 GameTests passed. Dead Dirt counts once as a block, with no standalone-item or natural-generation credit.

Plasmatic Grass uses the Profane Dirt with Bones texture on its underside, but drops plain Profane Dirt when broken without Silk Touch. A hoe tills it into farmland; a shovel does not convert it to Vampire Path. Job-158 passed 236 GameTests, content checks, and JAR verification. This adds no spawning or natural-generation credit.

The overall estimate uses a fixed weighted rubric. The catalog scores its exact ported fraction. In each other row, named checks are equally weighted: **0** for unverified, **½** for verified partial coverage, **1** for verified source parity across the check.

| Area | Weight | Current score and evidence |
|---|---:|---|
| Catalog | 25% | **358 / 807** from the inventory above. |
| Gameplay | 35% | **2 / 7**: block interactions (shovel conversion and growth and potting for Profane and Dead Saplings), consumables (Garlic and Beef effects), survival acquisition (crafting tests), and vampire progression (plasma intake and cap) each score ½. Other item interactions, mob behavior, and auxiliary entity behavior score 0. |
| World generation | 20% | **0 / 3**: biomes and terrain, natural feature and structure placement, and natural mob spawning are unverified. Manual placement does not score here. |
| End-to-end parity | 20% | **0 / 3**: a fresh survival playthrough, save/reload continuity, and in-game visual/audio/UI comparison are unverified. |

Multiply each score fraction by its weight, add the results, and round down to a whole percent for the bar. The current weighted score is **21.09%** before flooring. After each newly verified implementation, update the relevant counts and evidence, recalculate the estimate, and publish the update together. A docs-only change does not earn port progress. **100%** requires the full catalog and verified parity across all checks.

## Build and launch

Install JDK 25 and set `JAVA_HOME`. Run these commands from the repository root:

| Task | Windows PowerShell | Linux/macOS |
|---|---|---|
| Build | `.\gradlew.bat --gradle-user-home .local/gradle build` | `sh gradlew --gradle-user-home .local/gradle build` |
| Launch the development client | `.\gradlew.bat --gradle-user-home .local/gradle runClient` | `sh gradlew --gradle-user-home .local/gradle runClient` |

To install the mod in Minecraft 26.3, use the JAR from `build/libs/` with Fabric Loader **0.20.1** or newer and Fabric API **0.167.0+26.3** (or a newer Minecraft 26.3-compatible release). Neither original Bedrock file is required. The release JAR excludes test fixtures and the test mod.

## Verify

`build` runs the headless Fabric GameTests; use `runGameTest` in place of `build` to run them separately. Server state is isolated in `.local/gametest/`; results are in `build/test-results/gameTest/results.xml`.

See the [gameplay checks](tests/gameplay/README.md), including [Vampire Path](tests/gameplay/README.md#vampire-path), [Rocks Stairs](tests/gameplay/README.md#rocks-stairs), and [Rocks Wall](tests/gameplay/README.md#rocks-wall), or try [manual structure placement](tools/world/README.md). Run `python -B -m unittest discover -s tests/content -v` for resource checks; archive reproduction is skipped if the original add-on archive is absent. Resource checks do not verify in-game rendering.
