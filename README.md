# Vampire Biomes Java

## Port progress · Fabric 26.3

**1 of 10 completion milestones** · `■□□□□□□□□□` **10%**

Each segment is one **finished and verified milestone**, not an estimate of hours or a count of commits. Partial work is shown below but earns no full segment. Update the evidence with every verified feature before pushing it; move the bar only when a milestone passes its finish check.

| Milestone | State | Evidence or finish check |
|---|---|---|
| 01 · Fabric runtime | **Verified** | Java 26.3 build, client resource load, and isolated server GameTests passed. |
| 02 · Blocks and items | In progress | 12 blocks, 5 standalone materials, and 3 consumables registered and tested; finish the source catalog. |
| 03 · Survival acquisition | In progress | 8 of 132 source recipes ported. Rocks Stairs, Plasmatic Bone, and Plasmatic Beef crafting and their ingredient unlocks passed server tests; natural Plasma Drop acquisition is pending. |
| 04 · Structure templates | In progress | 84/311 templates for manual placement: 48 Dead, 16 Black Roots, 16 Profane Rocks, and 4 Profane Ruins. Each Ruin uses its own source grid. Placement tests check a stair corner, both slab halves, both hanging moss supports, and preservation of an existing block at an omitted cell in each Ruin. |
| 05 · Terrain and placement | Open | Verify the biomes and their natural feature and structure placement in generated worlds. |
| 06 · Creatures and spawning | Open | Verify native entities, spawn rules, AI, and encounters against the source. |
| 07 · Scripted interactions | In progress | GameTests cover both `onConsume.js` effects and shovel conversion of plain Profane Dirt to Vampire Path; finish remaining item, block, and world interactions. |
| 08 · Vampire progression | In progress | Beef and Plasma Drop intake and the level cap tested; finish transformation, progression, and persistence checks. |
| 09 · Client presentation | In progress | Resource loading verified; finish in-world models, animation, sound, and UI checks. |
| 10 · End-to-end parity | Open | Play through the port in a fresh survival world and verify save/reload on the target release. |

A partial native Fabric port of Vampire Biomes for **Minecraft Java Edition 26.3**. The current working-tree candidate includes five material items, twelve blocks with matching items, recipes and loot, and three consumables. Garlic applies Poison I for 15 seconds to an eater tagged `isVampire`; the tag is not a vampire transformation. Plasmatic Beef applies Hunger I for 30 seconds to any eater. It also restores up to eight plasma to players marked as vampires in their player data; the `isVampire` entity tag alone does not qualify. The mod also includes [84 manually placeable Dead, Black Roots, Profane Rocks, and Profane Ruins templates](tools/world/README.md). Plasma Drops grant vampires one plasma even at full hunger, without restoring vanilla food points. Surround a bone with eight drops to craft Plasmatic Bone, or use rotten flesh in the center for Plasmatic Beef. Natural sources of Garlic and Plasma Drops, natural world generation, mobs, and full vampire progression are still pending. See [gameplay checks](tests/gameplay/README.md) to try the consumables in a fresh world.

Craft six rock slabs from a row of three matching Rocks or Mossy Rocks. Both inventory labels use the same translation as the placed block, with English, Spanish (Spain and Mexico), and Brazilian Portuguese names.

Craft four [Rocks Stairs](tests/gameplay/README.md#rocks-stairs) from six plain Rocks in a staircase shape. Picking up Rocks unlocks the recipe. The stairs appear in Building Blocks and drop themselves when mined with a pickaxe in survival, but not by hand or with an axe. This adds only the plain stair, not mossy stairs or walls. The block uses the source-declared half-height collision boxes; the separate Bedrock stair-collision script, Silk Touch and explosion drop parity, and in-game rendering were not verified.

Profane Leaves and Scary Profane Leaves persist when placed by a player and drop their matching block when cut with shears. Already activated natural leaves can decay if they lack support within three face steps. Breaking logs does not yet activate leaves. Sapling drops, ambience, shade effects, and natural Black Roots generation are not part of this release.

Profane Dirt and Profane Dirt with Bones drop themselves in survival and are mineable with shovels. Use a main-hand shovel on **plain Profane Dirt** to make a 15/16-block-high Vampire Path; the bones variant does not convert. With block drops enabled, breaking the path in survival drops one Profane Dirt without Silk Touch; Java drops nothing with Silk Touch, and the Bedrock fallback is unverified. The fly particle above the bones variant, per-player fog, custom-grass cover, and natural generation remain pending.

Dead Hanging Moss hangs beneath supported blocks, including Profane Leaves. Extending a strand changes its former tip to a middle segment. Plain shears collect it in survival; losing support or being displaced by water drops nothing. To inspect a Profane Ruin in a dry test world, use `/place template bg_vampirebiome:profane/ruins/1/1 ~ ~ ~`. The last number selects one of four distinct source files; the first is not a rotation of the other three.

## Build and install

Install JDK 25 and set `JAVA_HOME`. From the repository root run:

- Windows: `gradlew.bat --gradle-user-home .local/gradle build`
- Linux/macOS: `sh gradlew --gradle-user-home .local/gradle build`

Install the JAR from `build/libs/` with Fabric Loader **0.20.1** or newer and Fabric API **0.167.0+26.3** (or a newer release compatible with Minecraft 26.3). Neither original Bedrock file is needed to build or run the mod. The release JAR does not include the test mod or its fixtures.

## Verify

`build` runs the headless Fabric GameTests. To run them independently, replace `build` with `runGameTest` in the command above. Server state stays in `.local/gametest/`; the XML report is at `build/test-results/gameTest/results.xml`. The suite checks content registration, consumption of Garlic, Plasmatic Beef and Plasma Drops, the Beef crafting recipe and its unlocks, slab names, both Profane Leaves and both Profane Dirt variants, Dead Hanging Moss placement and drops, and manual placement of a Dead bone, Black Roots, Profane Rocks, and all four Profane Ruins.

The [Vampire Path GameTests](tests/gameplay/README.md#vampire-path) check block and item registration, four packaged locale labels, hitboxes, shovel use through the server player controller, and survival mining by hand and by shovel. They verify that explosions drop nothing when block drops are disabled, but do not sample the random drop chance when block drops are enabled. The suite does not check client rendering, save/reload, or natural acquisition.

Run the content resource tests with `python -B -m unittest discover -s tests/content -v`. They check the Vampire Path model references and source sprite hashes, not how the path looks in-game. The archive reproduction check is skipped if the local original add-on archive is absent.
