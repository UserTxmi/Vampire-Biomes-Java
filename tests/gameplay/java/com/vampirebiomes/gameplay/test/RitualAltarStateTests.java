package com.vampirebiomes.gameplay.test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;

public final class RitualAltarStateTests implements ModInitializer {
    private static final Identifier ALTAR = Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual_altar");
    // Keep the complete source path as the Java property token. Only the fixed namespace is omitted.
    private static final Map<String, String> SCROLL_IDS = Map.of(
            "ritual_scroll_bat_troop", "bg_vampirebiome:ritual_scroll_bat_troop",
            "ritual_scroll_flying_bat", "bg_vampirebiome:ritual_scroll_flying_bat",
            "ritual_scroll_hunter_metamorphosis", "bg_vampirebiome:ritual_scroll_hunter_metamorphosis",
            "ritual_scroll_paralisis", "bg_vampirebiome:ritual_scroll_paralisis",
            "ritual_scroll_speed_and_strength", "bg_vampirebiome:ritual_scroll_speed_and_strength",
            "ritual_scroll_sun_resistance", "bg_vampirebiome:ritual_scroll_sun_resistance",
            "ritual_scroll_vampire_troop", "bg_vampirebiome:ritual_scroll_vampire_troop");

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_ritual_altar_state"),
                RitualAltarStateTests::stateSerialization);
    }

    private static void stateSerialization(GameTestHelper test) {
        var altar = BuiltInRegistries.BLOCK.getOptional(ALTAR)
                .orElseThrow(() -> test.assertionException(ALTAR + " block not registered"));
        var blocks = test.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK);
        var defaultState = altar.defaultBlockState();
        test.assertValueEqual(NbtUtils.writeBlockState(defaultState), serialized("none", false), "altar default state");

        var states = altar.getStateDefinition().getPossibleStates();
        test.assertValueEqual(states.size(), 16, "altar state count");
        var expected = new HashSet<CompoundTag>();
        var scrolls = new HashSet<>(SCROLL_IDS.keySet());
        scrolls.add("none");
        for (var scroll : scrolls) {
            for (boolean offers : new boolean[]{false, true}) {
                expected.add(serialized(scroll, offers));
            }
        }
        var observed = new HashSet<CompoundTag>();
        for (var state : states) {
            var data = NbtUtils.writeBlockState(state);
            test.assertTrue(expected.contains(data), "unexpected serialized altar state " + data);
            test.assertTrue(observed.add(data), "duplicate serialized altar state " + data);
            test.assertValueEqual(NbtUtils.readBlockState(blocks, data), state, "altar state NBT round trip");
            String token = data.getCompoundOrEmpty("properties").getStringOr("scroll_used", "");
            if (!token.equals("none")) {
                test.assertValueEqual(ALTAR.getNamespace() + ":" + token, SCROLL_IDS.get(token), "source scroll ID");
            }
        }
        test.assertValueEqual(Set.copyOf(observed), Set.copyOf(expected), "all scroll and offer combinations serialize");
        test.succeed();
    }

    private static CompoundTag serialized(String scroll, boolean offers) {
        var properties = new CompoundTag();
        properties.putString("scroll_used", scroll);
        properties.putString("accepts_offers", Boolean.toString(offers));
        var state = new CompoundTag();
        state.putString("id", ALTAR.toString());
        state.put("properties", properties);
        return state;
    }
}
