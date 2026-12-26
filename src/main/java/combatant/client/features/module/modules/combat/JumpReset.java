/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.combat;

import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Presses the real jump key for one tick when the player has just been hit, so the knockback is taken in the air
 * and the vertical momentum is not wasted.
 */
@ModuleInfo(
        id = "jumpreset",
        displayName = "JumpReset",
        aliases = {"JumpOnHit", "KBJump"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.LEGIT,
        description = "module.jumpreset.description")
public final class JumpReset extends Module {

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("trigger") private final EnumValue<Trigger> trigger = new EnumValue<>("jumpResetTrigger", Trigger.HURT_TIME, Trigger.values());
    @SettingId("chance") private final NumberValue<Integer> chance = new NumberValue<Integer>("jumpResetChance", 100, 0, 100);
    @SettingId("min_hurt_time") private final NumberValue<Integer> minHurtTime = new NumberValue<Integer>("jumpResetMinHurtTime", 6, 1, 10).visibleWhen(() -> trigger.get() == Trigger.HURT_TIME);
    @SettingId("max_hurt_time") private final NumberValue<Integer> maxHurtTime = new NumberValue<Integer>("jumpResetMaxHurtTime", 10, 1, 10).visibleWhen(() -> trigger.get() == Trigger.HURT_TIME);
    @SettingId("cooldown") private final NumberValue<Integer> cooldown = new NumberValue<Integer>("jumpResetCooldown", 10, 0, 40);
    @SettingId("only_when_sprinting") private final BooleanValue onlyWhenSprinting = new BooleanValue("jumpResetOnlyWhenSprinting", false);
    @SettingId("require_forward") private final BooleanValue requireForward = new BooleanValue("jumpResetRequireForward", false);

    private volatile boolean pendingJump;
    private volatile boolean packetHit;
    private boolean handledThisHurt;
    private int lastJumpTick = -1000000;

    @Override
    public void onDisable() {
        pendingJump = false;
        packetHit = false;
        handledThisHurt = false;
        lastJumpTick = -1000000;
    }

    /** Netty thread: only records that an upward knockback packet arrived; the checks run on the client thread. */
    @EventHandler(priority = 100)
    private void onPacket(PacketEvent.Receive event) {
        if (!isEnabled() || trigger.get() != Trigger.PACKET) return;
        LocalPlayer player = mc.player;
        if (player == null) return;
        if (!(event.getPacket() instanceof ClientboundSetEntityMotionPacket packet)) return;
        if (packet.id() != player.getId() || packet.movement().y <= 0.0) return;
        packetHit = true;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        LocalPlayer player = mc.player;
        if (player == null) {
            pendingJump = false;
            packetHit = false;
            return;
        }
        if (player.hurtTime <= 0) {
            handledThisHurt = false;
            return;
        }
        if (trigger.get() != Trigger.HURT_TIME || handledThisHurt) return;

        int min = Math.min(minHurtTime.get(), maxHurtTime.get());
        int max = Math.max(minHurtTime.get(), maxHurtTime.get());
        if (player.hurtTime < min || player.hurtTime > max) return;
        if (!player.onGround()) return;
        handledThisHurt = true;
        if (canJump(player) && roll()) {
            pendingJump = true;
        }
    }

    /**
     * Runs in the first player tick after the knockback packet was applied, so the PACKET trigger still jumps on the
     * tick the knockback lands rather than a tick later through {@link #onTick}.
     */
    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        LocalPlayer player = mc.player;
        if (packetHit) {
            packetHit = false;
            if (isEnabled() && player != null && trigger.get() == Trigger.PACKET && canJump(player) && roll()) {
                pendingJump = true;
            }
        }
        if (!pendingJump) return;
        pendingJump = false;
        if (!isEnabled() || player == null || !player.onGround()) return;
        event.setJump(true);
        lastJumpTick = player.tickCount;
    }

    private boolean canJump(LocalPlayer player) {
        if (!player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable()
                || player.isPassenger() || player.isSleeping()) {
            return false;
        }
        if (player.tickCount - lastJumpTick < cooldown.get()) return false;
        if (onlyWhenSprinting.get() && !player.isSprinting()) return false;
        return !requireForward.get() || mc.options.keyUp.isDown();
    }

    private boolean roll() {
        int value = chance.get();
        return value >= 100 || ThreadLocalRandom.current().nextInt(100) < value;
    }

    public enum Trigger {
        HURT_TIME, PACKET
    }
}
