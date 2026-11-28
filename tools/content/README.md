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
