package com.vampirebiomes.client;

import com.vampirebiomes.content.entity.VampireHunter;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;

public final class VampireBiomesClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter");
        @SuppressWarnings("unchecked") // This ID is registered with VampireHunter's constructor in common initialization.
        var hunter = (EntityType<VampireHunter>) BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElseThrow();
        EntityRendererRegistry.register(hunter, VampireHunterRenderer::new);
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> VampireHunterRenderer.onArrowTracked(entity));
    }
}
