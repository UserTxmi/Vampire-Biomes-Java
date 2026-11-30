package com.vampirebiomes.content;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

final class RitualAltarBlock extends Block {
    private static final EnumProperty<Scroll> SCROLL_USED = EnumProperty.create("scroll_used", Scroll.class);
    private static final BooleanProperty ACCEPTS_OFFERS = BooleanProperty.create("accepts_offers");
    private static final Identifier CLOTH = Identifier.fromNamespaceAndPath("bg_vampirebiome", "runic_block_cloth");
    private static final Direction[] OFFER_DIRECTIONS = {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH};

    RitualAltarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SCROLL_USED, Scroll.NONE).setValue(ACCEPTS_OFFERS, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SCROLL_USED, ACCEPTS_OFFERS);
    }

    static boolean hasScroll(BlockState state) {
        return state.getBlock() instanceof RitualAltarBlock && state.getValue(SCROLL_USED) != Scroll.NONE;
    }

    static void enableOffers(ServerLevel level, BlockPos pos, BlockState state, Player player) {
        if (state.getValue(ACCEPTS_OFFERS)) return;
        var cloth = BuiltInRegistries.BLOCK.getOptional(CLOTH).orElseThrow();
        var definition = cloth.getStateDefinition();
        var offers = (BooleanProperty) definition.getProperty("accepts_offers");
        var protection = (BooleanProperty) definition.getProperty("undestroyable");
        var index = (IntegerProperty) definition.getProperty("item_index");
        var offeringRune = cloth.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP)
                .setValue(offers, true).setValue(protection, true);
        if (!level.setBlockAndUpdate(pos, state.setValue(ACCEPTS_OFFERS, true))) return;
        // The source rotates (2, -1, 0) through successive positive quarter turns.
        for (int i = 0; i < OFFER_DIRECTIONS.length; i++) {
            level.setBlockAndUpdate(pos.below().relative(OFFER_DIRECTIONS[i], 2), offeringRune.setValue(index, i));
        }
        player.sendSystemMessage(Component.literal("[Ritual] The altar hungers... Offer the required items to complete the ritual. (2/2)")
                .withStyle(ChatFormatting.DARK_PURPLE));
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
