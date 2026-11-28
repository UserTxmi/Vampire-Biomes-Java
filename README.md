# Vampire Biomes Java

A partial native Fabric port of Vampire Biomes for **Minecraft Java Edition 26.3**. The current slice includes five material items, three blocks with matching items, recipes and loot, and two foods. Garlic applies Poison I for 15 seconds to an eater tagged `isVampire`; the tag is not a vampire transformation. Plasmatic Beef applies Hunger I for 30 seconds to any eater. It also restores up to eight plasma to players marked as vampires in their player data; the `isVampire` entity tag alone does not qualify. The mod also includes [48 manually placeable bone and rock templates](tools/world/README.md). Natural world generation, mobs, vampire progression, and survival acquisition for Garlic and Plasmatic Beef are not ported. See [gameplay checks](tests/gameplay/README.md) for commands to try both foods in a fresh world.

## Build and install

Install JDK 25 and set `JAVA_HOME`. From the repository root run:

- Windows: `gradlew.bat --gradle-user-home .local/gradle build`
- Linux/macOS: `sh gradlew --gradle-user-home .local/gradle build`

Install the JAR from `build/libs/` with Fabric Loader **0.20.1** or newer and Fabric API **0.167.0+26.3** (or a newer release compatible with Minecraft 26.3). Neither original Bedrock file is needed to build or run the mod. The release JAR does not include the test mod or its fixtures.

## Verify

`build` runs the headless Fabric GameTests. To run them independently, replace `build` with `runGameTest` in the command above. Server state stays in `.local/gametest/`; the XML report is at `build/test-results/gameTest/results.xml`. The suite checks content registration and consumption of both foods, not client rendering or full Bedrock parity.

Run the content resource tests with `python -B -m unittest discover -s tests/content -v`. The archive reproduction check is skipped if the local original add-on archive is absent.
