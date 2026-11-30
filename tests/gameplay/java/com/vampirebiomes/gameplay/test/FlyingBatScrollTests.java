package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public final class FlyingBatScrollTests implements ModInitializer {
    private static final Identifier SCROLL = Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual_scroll_flying_bat");

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_flying_bat_scroll_registration"),
                FlyingBatScrollTests::registration);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_flying_bat_scroll_tooltip"),
                FlyingBatScrollTests::tooltip);
    }

    private static void registration(GameTestHelper test) {
        // BP/items/bg/scrolls/flying_bat.json declares this exact identifier and max_stack_size: 1.
        var item = BuiltInRegistries.ITEM.getOptional(SCROLL)
                .orElseThrow(() -> test.assertionException(SCROLL + " item not registered"));
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(item), SCROLL, "Flying Bat scroll registry ID");
        test.assertValueEqual(new ItemStack(item).getMaxStackSize(), 1, "Flying Bat scroll stack limit");
        test.succeed();
    }

    private static void tooltip(GameTestHelper test) {
        var item = BuiltInRegistries.ITEM.getOptional(SCROLL)
                .orElseThrow(() -> test.assertionException(SCROLL + " item not registered"));
        var lines = item.getDefaultInstance().getTooltipLines(Item.TooltipContext.EMPTY, null, TooltipFlag.NORMAL);
        // BP/items/bg/scrolls/flying_bat.json references two separate translations. The
        // description's source §7 is a visual style, not a gameplay level requirement here.
        test.assertValueEqual(lines.size(), 2, "Flying Bat scroll tooltip must have exactly a name and a description");
        requireOnlyTranslation(test, lines.getFirst(), "item.bg_vampirebiome.ritual_scroll_flying_bat");
        var descriptionStyle = requireOnlyTranslation(test, lines.get(1), "bg_vampirebiome.flying_bat.desc");
        test.assertValueEqual(descriptionStyle.getColor(), TextColor.fromLegacyFormat(ChatFormatting.GRAY),
                "Flying Bat scroll description color");
        test.assertFalse(descriptionStyle.isItalic(), "Flying Bat scroll description must not be italic");
        test.succeed();
    }

    private static Style requireOnlyTranslation(GameTestHelper test, Component line, String key) {
        var runs = new ArrayList<Style>();
        checkRuns(test, line, Style.EMPTY, key, runs);
        test.assertValueEqual(runs.size(), 1, "tooltip line must contain exactly one translation for " + key);
        return runs.getFirst();
    }

    private static void checkRuns(GameTestHelper test, Component component, Style parent, String key, List<Style> runs) {
        // Vanilla wraps the hover name in an empty component styled by item rarity. Merge
        // styles as Component.visit does, but retain translation keys instead of resolving them.
        var effective = component.getStyle().applyTo(parent);
        if (component.getContents() instanceof TranslatableContents translated) {
            test.assertTrue(translated.getKey().equals(key) && translated.getArgs().length == 0
                            && translated.getFallback() == null,
                    "unexpected tooltip translation for " + key + ": " + translated);
            runs.add(effective);
        } else {
            test.assertTrue(component.getContents() instanceof PlainTextContents plain && plain.text().isEmpty(),
                    "unexpected tooltip payload for " + key + ": " + component.getContents());
        }
        for (var sibling : component.getSiblings()) checkRuns(test, sibling, effective, key, runs);
    }
}
