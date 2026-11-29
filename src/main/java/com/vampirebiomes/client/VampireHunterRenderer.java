package com.vampirebiomes.client;

import com.vampirebiomes.content.entity.VampireHunter;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class VampireHunterRenderer extends MobRenderer<VampireHunter, VampireHunterRenderer.State, VampireHunterModel> {
    private static final Identifier[] SKINS = {
            skin("vampire_hunter"), skin("vampire_hunter_green"), skin("vampire_hunter_brown")
    };

    private static final Map<VampireHunter, ShotEntry> SHOTS = new WeakHashMap<>();

    private final Map<VampireHunter, JumpClock> jumpClocks = new WeakHashMap<>();
    private final Map<VampireHunter, MeleeClock> meleeClocks = new WeakHashMap<>();
    private final Map<VampireHunter, ReloadEntry> reloadEntries = new WeakHashMap<>();

    VampireHunterRenderer(EntityRendererProvider.Context context) {
        super(context, new VampireHunterModel(context.getResourceManager()), 0.3F);
    }

    static void onArrowTracked(Entity entity) {
        if (!(entity instanceof Projectile arrow) || arrow.getType() != EntityTypes.ARROW
                || !(arrow.getOwner() instanceof VampireHunter hunter) || hunter.getVariant() == 1) return;
        // Vanilla arrows spawn at the shooter's eyes, offset down by 0.1. Reject arrows already downrange
        // or at rest when a client starts tracking them; the spawn packet does not carry their server age.
        if (arrow.getDeltaMovement().lengthSqr() == 0
                || arrow.distanceToSqr(hunter.getX(), hunter.getEyeY() - 0.1, hunter.getZ()) > 0.25) return;
        var previous = SHOTS.get(hunter);
        // A re-tracked arrow retains its server entity ID; multishot arrows delivered together share a clock.
        if (previous != null && arrow.getId() <= previous.arrowId()) return;
        SHOTS.put(hunter, new ShotEntry(arrow.getId(), hunter.tickCount, !hunter.onGround()));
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
        state.meleeTicks = Float.NaN;
        state.meleeRecoveryTicks = Float.NaN;
        state.walkAfterMelee = false;
        state.meleeFromWalk = false;
        state.reloadTicks = Float.NaN;
        state.reloadFromJump = false;
        state.shootingTicks = Float.NaN;
        state.shootingFromJump = false;
        if (state.variant != 1) {
            jumpClocks.computeIfAbsent(hunter, ignored -> new JumpClock()).sample(state);
            meleeClocks.remove(hunter);
            var shot = SHOTS.get(hunter);
            if (shot != null) {
                state.shootingTicks = state.ageInTicks - shot.tick();
                state.shootingFromJump = shot.fromJump();
                var reload = reloadEntries.get(hunter);
                if (reload != null && reload.ageInTicks() <= shot.tick()) reloadEntries.remove(hunter);
            }
            if (isChargedCrossbow(hunter.getMainHandItem()) || isChargedCrossbow(hunter.getOffhandItem())) {
                reloadEntries.computeIfAbsent(hunter, ignored -> new ReloadEntry(state.ageInTicks, !state.grounded));
            } else if (!hunter.isUsingItem()) {
                // The source leaves reload only when neither charged nor using an item.
                reloadEntries.remove(hunter);
            }
            var reload = reloadEntries.get(hunter);
            if (reload != null) {
                state.reloadTicks = state.ageInTicks - reload.ageInTicks();
                state.reloadFromJump = reload.fromJump();
            }
        } else {
            jumpClocks.remove(hunter);
            reloadEntries.remove(hunter);
            if (state.attacking || meleeClocks.containsKey(hunter)) {
                meleeClocks.computeIfAbsent(hunter, ignored -> new MeleeClock())
                        .sample(state, hunter.getCurrentSwing());
            }
        }
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return SKINS[state.variant];
    }

    private static boolean isChargedCrossbow(ItemStack stack) {
        return stack.is(Items.CROSSBOW) && CrossbowItem.isCharged(stack);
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
        float meleeTicks;
        float meleeRecoveryTicks;
        boolean walkAfterMelee;
        boolean meleeFromWalk;
        float reloadTicks = Float.NaN;
        boolean reloadFromJump;
        float shootingTicks = Float.NaN;
        boolean shootingFromJump;
    }

    private record ShotEntry(int arrowId, int tick, boolean fromJump) {}

    private record ReloadEntry(float ageInTicks, boolean fromJump) {}

    private static final class MeleeClock {
        private LivingEntity.SwingDescription current;
        private float entered = Float.NaN;
        private float exited = Float.NaN;
        private boolean walkAfterMelee;
        private boolean fromWalk;

        private void sample(State state, LivingEntity.SwingDescription swing) {
            if (state.attacking) {
                // A new native swing can replace the old one before an idle frame is rendered.
                if (swing != current || Float.isNaN(entered) || !Float.isNaN(exited)) {
                    entered = state.ageInTicks;
                    exited = Float.NaN;
                    fromWalk = (state.grounded || walkAfterMelee) && state.walkAnimationSpeed >= 0.05F;
                    walkAfterMelee = false;
                }
            } else if (!Float.isNaN(entered) && Float.isNaN(exited)) {
                exited = state.ageInTicks;
                walkAfterMelee = state.walkAnimationSpeed >= 0.05F;
            }
            if (state.walkAnimationSpeed < 0.05F) walkAfterMelee = false;
            current = swing;
            state.meleeTicks = (Float.isNaN(exited) ? state.ageInTicks : exited) - entered;
            state.meleeRecoveryTicks = state.ageInTicks - exited;
            state.walkAfterMelee = walkAfterMelee;
            state.meleeFromWalk = fromWalk;
        }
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
