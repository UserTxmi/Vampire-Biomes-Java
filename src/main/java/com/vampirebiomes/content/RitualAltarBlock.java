package com.vampirebiomes.content;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

final class RitualAltarBlock extends Block {
    private static final EnumProperty<Scroll> SCROLL_USED = EnumProperty.create("scroll_used", Scroll.class);
    private static final BooleanProperty ACCEPTS_OFFERS = BooleanProperty.create("accepts_offers");

    RitualAltarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SCROLL_USED, Scroll.NONE).setValue(ACCEPTS_OFFERS, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SCROLL_USED, ACCEPTS_OFFERS);
    }

    // The source scroll IDs all use bg_vampirebiome. Serialize their exact paths without the namespace.
    private enum Scroll implements StringRepresentable {
        NONE("none"),
        BAT_TROOP("ritual_scroll_bat_troop"),
        FLYING_BAT("ritual_scroll_flying_bat"),
        HUNTER_METAMORPHOSIS("ritual_scroll_hunter_metamorphosis"),
        PARALISIS("ritual_scroll_paralisis"),
        SPEED_AND_STRENGTH("ritual_scroll_speed_and_strength"),
        SUN_RESISTANCE("ritual_scroll_sun_resistance"),
        VAMPIRE_TROOP("ritual_scroll_vampire_troop");

        private final String serializedName;

        Scroll(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }
}
