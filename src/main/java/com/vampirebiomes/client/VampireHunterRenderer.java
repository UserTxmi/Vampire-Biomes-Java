package com.vampirebiomes.client;

import com.vampirebiomes.content.entity.VampireHunter;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

final class VampireHunterRenderer extends MobRenderer<VampireHunter, VampireHunterRenderer.State, VampireHunterModel> {
    private static final Identifier[] SKINS = {
            skin("vampire_hunter"), skin("vampire_hunter_green"), skin("vampire_hunter_brown")
    };

    VampireHunterRenderer(EntityRendererProvider.Context context) {
        super(context, new VampireHunterModel(context.getResourceManager()), 0.3F);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(VampireHunter hunter, State state, float partialTick) {
        super.extractRenderState(hunter, state, partialTick);
        state.variant = hunter.getVariant();
        state.grounded = hunter.onGround();
        state.attacking = hunter.isSwinging();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return SKINS[state.variant];
    }

    private static Identifier skin(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", "textures/entity/" + name + ".png");
    }

    static final class State extends LivingEntityRenderState {
        int variant;
        boolean grounded;
        boolean attacking;
    }
}
