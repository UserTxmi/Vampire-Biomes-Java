package com.vampirebiomes.client;

import com.vampirebiomes.content.entity.VampireHunter;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

final class VampireHunterRenderer extends MobRenderer<VampireHunter, VampireHunterRenderer.State, VampireHunterModel> {
    private static final Identifier[] SKINS = {
            skin("vampire_hunter"), skin("vampire_hunter_green"), skin("vampire_hunter_brown")
    };

    private final Map<VampireHunter, JumpClock> jumpClocks = new WeakHashMap<>();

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
        state.jumpTicks = Float.NaN;
        state.landingTicks = Float.NaN;
        if (state.variant != 1) {
            jumpClocks.computeIfAbsent(hunter, ignored -> new JumpClock()).sample(state);
        } else {
            jumpClocks.remove(hunter);
        }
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
        float jumpTicks;
        float landingTicks;
    }

    private static final class JumpClock {
        private boolean grounded;
        private float takeoff = Float.NaN;
        private float landing = Float.NaN;

        private void sample(State state) {
            if (state.grounded && !grounded && !Float.isNaN(takeoff)) {
                landing = state.ageInTicks;
            } else if (!state.grounded && grounded) {
                takeoff = state.ageInTicks;
                landing = Float.NaN;
            }
            grounded = state.grounded;
            state.jumpTicks = (Float.isNaN(landing) ? state.ageInTicks : landing) - takeoff;
            state.landingTicks = state.ageInTicks - landing;
        }
    }
}
