# Food consumption (Minecraft Java 26.3)

`PortGameplay.initialize()` registers `bg_vampirebiome:garlic`. Include `src/gameplay/resources` in the main mod resources. The item uses its original icon and English display name.

Bedrock `scripts/vb/index.js` imports `onConsume.js`, whose `bg_vampirebiome:garlic_effect` component is attached to `items/bg/garlic.json`. Java's `Item.finishUsingItem` is the corresponding completion hook. It delegates to vanilla eating for the food point and stack decrement, then checks the server-side entity tag `isVampire`. Only a tagged eater gets Poison I for 300 ticks (15 seconds). The item is not always edible, takes 40 ticks to eat, stacks to 64, and uses a 0.5 movement multiplier while eating.

The only item using `bg_vampirebiome:plasmatic_beef_effect` in the archive is `bg_vampirebiome:plasmatic_beef`. On completed use it restores four food points (4.8 saturation in Java) and applies Hunger I for 600 ticks (30 seconds) regardless of the eater's tag. Like Garlic, it cannot be eaten with a full food bar, takes 40 ticks to eat, stacks to 64, and uses a 0.5 movement multiplier. The icon and English, Spanish (Spain and Mexico), and Brazilian Portuguese names come from the archive.

This ports the two `onConsume.js` effects, not vampire progression, the separate `plasma_food` component, the garlic crop or trades, or the garlic launcher. The Bedrock Plasmatic Beef recipe needs eight Plasma Drops and one Rotten Flesh; the Java port does not include Plasma Drops, this recipe, or other survival acquisition for the two foods. Use `/give` and `/tag` in a cheats-enabled world. The tag is a test/control surface, not a transformation.

## GameTest

Run the Gradle wrapper's `runGameTest` task from the project root (see the [root README](../../README.md)). Loom loads `tests/gameplay` as a separate server-only test mod in `.local/gametest`; none of its classes or fixtures ship in the release JAR.

- `vampirebiomes:garlic_consumption` uses the public item-use and completion hooks to check interrupted and rejected use, item and food counts, and the exact Poison amplifier and duration.
- `vampirebiomes:plasmatic_beef_consumption` checks rejected, interrupted, and completed use through the public item hooks for both untagged and tagged eaters, including the 40-tick use duration and exact Hunger amplifier and duration.
- `vampirebiomes:content_registration` checks the material entries, block state IDs, block-to-item mappings, and loaded mining tool tags.

## Client smoke check

1. In a fresh cheats-enabled world with the mod, run `/gamemode survival`, `/difficulty normal`, and `/give @s bg_vampirebiome:garlic 3`. Check that the stack is named **Garlic** and renders with the garlic icon.
2. With a full food bar, try eating the garlic. It should not start eating, use an item, or apply Poison. If the food bar is already low, try this in a fresh world first.
3. Lower your food bar by sprinting and jumping. Run `/tag @s remove isVampire` if needed, then start and release use before two seconds. The stack and food bar should be unchanged and no Poison should appear.
4. Hold use to completion. The stack should decrease by one, the food bar should gain half a shank, and no Poison should appear.
5. Run `/tag @s add isVampire` and eat another garlic while hungry. The same nutrition and stack change should occur, and Poison I should appear for 15 seconds. Remove the tag with `/tag @s remove isVampire` when finished.
6. Run `/give @s bg_vampirebiome:plasmatic_beef 2`. Check the **Plasmatic Beef** name and icon, then eat one while hungry. The stack should decrease by one, the food bar should gain two shanks (up to full), and Hunger I should appear for 30 seconds. Repeat with `isVampire` to check it makes no difference.
