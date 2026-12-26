/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import combatant.client.events.impl.MovementInputEvent;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/** One local jump edge at a time, even when several flight modules request it. */
public final class ElytraRecastUtil {
    public static final ElytraRecastUtil INSTANCE = new ElytraRecastUtil();

    private final Minecraft client = Minecraft.getInstance();
    private Object owner;
    private LocalPlayer pilot;
    private ClientLevel pilotLevel;
    private JumpSequence sequence;
    private boolean requireJumpHeld;
    private boolean allowAscending;

    private ElytraRecastUtil() {
    }

    public static boolean isElytraUsable(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(Items.ELYTRA) && stack.has(DataComponents.GLIDER)
                && (!stack.isDamageableItem() || stack.getMaxDamage() - stack.getDamageValue() > 1);
    }

    public void request(Object requester, LocalPlayer player, Mode mode,
                        boolean requireJumpHeld, boolean autoWalk, int delayTicks) {
        request(requester, player, mode, requireJumpHeld, autoWalk, delayTicks, false);
    }

    public void request(Object requester, LocalPlayer player, Mode mode,
                        boolean requireJumpHeld, boolean autoWalk, int delayTicks, boolean allowAscending) {
        if (requester == null) return;
        discardStaleSession();
        if (owner != null) {
            if (owner != requester) return;
            tick(requester, player);
            if (owner != null) return;
        }
        if (!canAttempt(player, requireJumpHeld, allowAscending)) return;
        this.requireJumpHeld = requireJumpHeld;
        this.allowAscending = allowAscending;
        pilot = player;
        pilotLevel = client.level;
        owner = requester;
        sequence = new JumpSequence(mode, player.input.keyPresses.jump(), autoWalk, delayTicks);
    }

    public void tick(Object requester, LocalPlayer player) {
        discardStaleSession();
        if (!isActive(requester)) return;
        if (pilot != player || sequence.finished(player.tickCount)
                || !canAttempt(player, requireJumpHeld, allowAscending)) {
            reset(requester);
        }
    }

    public boolean handleMovementInput(Object requester, MovementInputEvent event) {
        if (!isActive(requester) || event == null) return false;
        tick(requester, client.player);
        return isActive(requester) && sequence.apply(event, pilot.tickCount);
    }

    public boolean isActive(Object requester) {
        return owner != null && owner == requester;
    }

    public boolean isOwnedByOther(Object requester) {
        discardStaleSession();
        return owner != null && owner != requester;
    }

    private void discardStaleSession() {
        if (owner != null && !sameSession(pilot, pilotLevel, client.player, client.level)) reset(owner);
    }

    static boolean sameSession(Object pilot, Object pilotLevel, Object player, Object level) {
        return pilot != null && pilotLevel != null && pilot == player && pilotLevel == level;
    }

    public void reset(Object requester) {
        if (!isActive(requester)) return;
        owner = null;
        pilot = null;
        pilotLevel = null;
        sequence = null;
        allowAscending = false;
    }

    private boolean canAttempt(LocalPlayer player, boolean requireJumpHeld, boolean allowAscending) {
        if (client == null || player == null || client.player != player || client.level == null
                || client.level != player.level() || client.getConnection() == null || client.options == null
                || player.input == null || player.input.keyPresses == null
                || client.getCameraEntity() != player || ClientScreen.current(client) != null
                || requireJumpHeld && !client.options.keyJump.isDown()) return false;
        double verticalVelocity = player.getDeltaMovement().y;
        if (!player.isAlive() || player.isRemoved() || player.isSpectator() || player.isSleeping()
                || player.isFallFlying() || player.onGround() || !Double.isFinite(verticalVelocity)
                || (!allowAscending && !isDescending(verticalVelocity))
                || !allowsFlightAbilities(player.getAbilities()) || player.isPassenger()
                || player.onClimbable() || player.isAutoSpinAttack() || player.isInWater() || player.isInLava()
                || player.hasEffect(MobEffects.LEVITATION)
                || !isElytraUsable(player.getItemBySlot(EquipmentSlot.CHEST))) return false;

        // Local pose bounds are centered at the origin; test the actual glide space, not jump headroom.
        AABB glidingBox = player.getLocalBoundsForPose(Pose.FALL_FLYING)
                .move(player.position()).deflate(1.0E-7);
        return player.level().noCollision(player, glidingBox);
    }

    static boolean isDescending(double velocityY) {
        return Double.isFinite(velocityY) && velocityY < 0.0;
    }

    static boolean allowsFlightAbilities(net.minecraft.world.entity.player.Abilities abilities) {
        return abilities != null && !abilities.flying;
    }

    public enum Mode {
        NORMAL, GRIM;

        public static Mode from(String value) {
            return "grim".equalsIgnoreCase(value) ? GRIM : NORMAL;
        }
    }

    public static final class JumpSequence {
        private final boolean autoWalk;
        private final int cooldownTicks;
        private int releaseTicks;
        private int lastReleaseTick = -1;
        private int pressTick = -1;

        public JumpSequence(Mode mode, boolean previousJump, boolean autoWalk, int delayTicks) {
            this.autoWalk = autoWalk;
            cooldownTicks = mode == Mode.GRIM ? 3 : 5;
            releaseTicks = Math.max(delayTicks, mode == Mode.GRIM || previousJump ? 1 : 0);
        }

        public boolean apply(MovementInputEvent event, int tick) {
            if (event == null || tick < 0) return false;
            // Repeated polls in the press tick must see the same input.
            if (pressTick >= 0 && tick != pressTick) return false;
            if (autoWalk && !event.isBackward()) event.setForward(true);
            if (releaseTicks > 0 || lastReleaseTick == tick) {
                event.setJump(false);
                if (lastReleaseTick != tick) releaseTicks--;
                lastReleaseTick = tick;
            } else {
                event.setJump(true);
                pressTick = tick;
            }
            return true;
        }

        public boolean finished(int tick) {
            return pressTick >= 0 && tick - pressTick >= cooldownTicks;
        }
    }
}
