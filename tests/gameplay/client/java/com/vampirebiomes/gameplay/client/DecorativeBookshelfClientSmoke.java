package com.vampirebiomes.gameplay.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

final class DecorativeBookshelfClientSmoke {
    private DecorativeBookshelfClientSmoke() {
    }

    static void openWorld(Minecraft client) {
        // Item defaults are bound by the integrated registry load, not by the title-screen model bake.
        var settings = new LevelSettings("Bookshelf render smoke", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true,
                WorldDataConfiguration.DEFAULT);
        client.createWorldOpenFlows().createFreshLevel("bookshelf-smoke-" + System.nanoTime(), settings,
                new WorldOptions(73L, false, false), WorldPresets::createNormalWorldDimensions, new TitleScreen());
    }

    static void check(Minecraft client) {
        // Bedrock blocks.json and terrain_texture.json: two distinct sides and shared Dead Planks caps.
        var aged = RunicBlocksClientSmoke.checkSprite(client, "aged_bookshelf",
                "e121ee0210fb359debaafd5776047eb16e76d3832acc9ca74a1cb0f1915eeab5");
        var old = RunicBlocksClientSmoke.checkSprite(client, "old_bookshelf",
                "5bd0a7d6797250986134480d1802f5ae0e1f774bd3d322cc005b06f128855e2e");
        var caps = RunicBlocksClientSmoke.checkSprite(client, "dead_planks",
                "ec5ed477859f16ff241fe9d9e6f5a04f647b6f4dcc8179d168028f8232c5a2c7");
        var locale = client.getLanguageManager().getSelected();
        var names = switch (locale) {
            case "es_es", "es_mx" -> List.of("Estantería envejecida", "estantería vieja");
            case "pt_br" -> List.of("Estante Envelhecida", "Estante Antiga");
            default -> List.of("Aged Bookshelf", "Old Bookshelf"); // English fallback for untranslated locales.
        };
        checkShelf(client, "aged_bookshelf", aged, old, caps, names.get(0));
        checkShelf(client, "old_bookshelf", old, aged, caps, names.get(1));
        System.out.println("Decorative bookshelves client smoke PASS: 12 block faces, 12 GUI item faces, "
                + "swapped-side controls rejected, source sprites and localized names (" + locale + ")");
    }

    private static void checkShelf(Minecraft client, String name, Identifier side, Identifier otherSide,
                                   Identifier caps, String localizedName) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> new AssertionError("Missing decorative bookshelf " + id));
        var blockQuads = RunicBlocksClientSmoke.bakedQuads(client, block.defaultBlockState());
        checkFaces(blockQuads, side, otherSide, caps, id + " block");

        var stack = new ItemStack(block);
        var itemState = new ItemStackRenderState();
        client.getItemModelResolver().updateForTopItem(itemState, stack, ItemDisplayContext.GUI, client.level, null, 0);
        require(!itemState.isEmpty(), id + ": empty GUI item render state");
        var itemQuads = new ArrayList<BakedQuad>();
        itemState.submit(new PoseStack(), new SubmitNodeStorage() {
            @Override
            public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline,
                                   int[] tints, ItemQuads quads, ItemStackRenderState.FoilType foil) {
                itemQuads.addAll(quads.all());
            }
        }, 0, 0, 0);
        checkFaces(itemQuads, side, otherSide, caps, id + " GUI item");

        var key = "block.bg_vampirebiome." + name;
        var blockName = block.getName();
        var itemName = stack.getItemName();
        require(blockName.getContents() instanceof TranslatableContents b && key.equals(b.getKey()),
                id + ": wrong block translation key");
        require(itemName.getContents() instanceof TranslatableContents i && key.equals(i.getKey()),
                id + ": wrong item translation key");
        require(Language.getInstance().has(key) && localizedName.equals(blockName.getString())
                        && localizedName.equals(itemName.getString()), id + ": expected active label " + localizedName
                        + ", got block=" + blockName.getString() + ", item=" + itemName.getString());
    }

    private static void checkFaces(List<BakedQuad> quads, Identifier side, Identifier otherSide,
                                   Identifier caps, String label) {
        require(quads.size() == 6, label + ": expected six baked faces, got " + quads.size());
        var seen = EnumSet.noneOf(Direction.class);
        int swappedMatches = 0;
        for (var quad : quads) {
            var face = quad.direction();
            require(seen.add(face), label + ": duplicate face " + face);
            var actual = quad.materialInfo().sprite().contents().name();
            boolean cap = face.getAxis() == Direction.Axis.Y;
            var expected = cap ? caps : side;
            require(expected.equals(actual), label + " " + face + ": expected sprite " + expected + ", got " + actual);
            if ((cap ? caps : otherSide).equals(actual)) swappedMatches++;
        }
        require(swappedMatches == 2, label + ": swapped sides must match only the two shared caps");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
