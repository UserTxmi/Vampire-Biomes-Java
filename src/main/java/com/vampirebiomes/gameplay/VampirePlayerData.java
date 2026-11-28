package com.vampirebiomes.gameplay;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;

/** Server-side counterparts of the Bedrock VampirePlayer properties, not entity tags. */
public final class VampirePlayerData {
    public static final AttachmentType<Boolean> IS_VAMPIRE = persistent("is_vampire", Codec.BOOL);
    public static final AttachmentType<Integer> LEVEL = persistent("vampire_level", Codec.INT);
    public static final AttachmentType<Double> PLASMA = persistent("plasma", Codec.DOUBLE);

    private VampirePlayerData() {
    }

    static void initialize() {
        // Register the types during mod initialization, before any player is loaded.
    }

    private static <T> AttachmentType<T> persistent(String name, Codec<T> codec) {
        return AttachmentRegistry.create(Identifier.fromNamespaceAndPath("vampirebiomes", name),
                builder -> builder.persistent(codec).copyOnDeath());
    }
}
