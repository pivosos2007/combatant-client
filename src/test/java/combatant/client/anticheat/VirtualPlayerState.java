/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Mutable virtual player and target world state tracked by a {@link HeadlessSession}.
 */
public final class VirtualPlayerState {
    public static final double STANDING_EYE_HEIGHT = 1.62;
    public static final double SNEAKING_EYE_HEIGHT = 1.27;
    public static final int DEFAULT_ENTITY_ID = 1;
    public static final int DEFAULT_TARGET_ID = 2;

    private int entityId = DEFAULT_ENTITY_ID;
    private Vec3 position = new Vec3(0.0, 64.0, 0.0);
    private Vec3 prevPosition = new Vec3(0.0, 64.0, 0.0);
    private Vec3 velocity = Vec3.ZERO;
    private float yaw;
    private float pitch;
    private float prevYaw;
    private float prevPitch;
    private boolean onGround = true;
    private boolean sprinting;
    private boolean sneaking;
    private boolean usingItem;
    private boolean inventoryOpen;
    private int selectedSlot;
    private double mouseSensitivity = 0.5;
    private int airTicks;
    private Vec3 pendingKnockback;
    private int pendingKnockbackTicks;
    private boolean pendingTeleport;
    private final Map<Integer, AABB> targets = new LinkedHashMap<>();

    public VirtualPlayerState() {
        // Default target directly in front (+Z) at ~2.2 blocks eye distance.
        targets.put(DEFAULT_TARGET_ID, new AABB(-0.3, 64.0, 2.2, 0.3, 65.8, 2.8));
    }

    public double gcdStep() {
        double f = mouseSensitivity * 0.6 + 0.2;
        return f * f * f * 8.0 * 0.15;
    }

    public Vec3 eyePosition() {
        return new Vec3(position.x, position.y + (sneaking ? SNEAKING_EYE_HEIGHT : STANDING_EYE_HEIGHT), position.z);
    }

    public int entityId() {
        return entityId;
    }

    public void setEntityId(int entityId) {
        this.entityId = entityId;
    }

    public Vec3 position() {
        return position;
    }

    public void setPosition(Vec3 position) {
        this.prevPosition = this.position;
        this.position = position;
    }

    public Vec3 prevPosition() {
        return prevPosition;
    }

    public Vec3 velocity() {
        return velocity;
    }

    public void setVelocity(Vec3 velocity) {
        this.velocity = velocity;
    }

    public float yaw() {
        return yaw;
    }

    public void setYaw(float yaw) {
        this.prevYaw = this.yaw;
        this.yaw = yaw;
    }

    public float pitch() {
        return pitch;
    }

    public void setPitch(float pitch) {
        this.prevPitch = this.pitch;
        this.pitch = pitch;
    }

    public float prevYaw() {
        return prevYaw;
    }

    public float prevPitch() {
        return prevPitch;
    }

    public boolean onGround() {
        return onGround;
    }

    public void setOnGround(boolean onGround) {
        this.onGround = onGround;
    }

    public boolean sprinting() {
        return sprinting;
    }

    public void setSprinting(boolean sprinting) {
        this.sprinting = sprinting;
    }

    public boolean sneaking() {
        return sneaking;
    }

    public void setSneaking(boolean sneaking) {
        this.sneaking = sneaking;
    }

    public boolean usingItem() {
        return usingItem;
    }

    public void setUsingItem(boolean usingItem) {
        this.usingItem = usingItem;
    }

    public boolean inventoryOpen() {
        return inventoryOpen;
    }

    public void setInventoryOpen(boolean inventoryOpen) {
        this.inventoryOpen = inventoryOpen;
    }

    public int selectedSlot() {
        return selectedSlot;
    }

    public void setSelectedSlot(int selectedSlot) {
        this.selectedSlot = selectedSlot;
    }

    public double mouseSensitivity() {
        return mouseSensitivity;
    }

    public void setMouseSensitivity(double mouseSensitivity) {
        this.mouseSensitivity = mouseSensitivity;
    }

    public int airTicks() {
        return airTicks;
    }

    public void setAirTicks(int airTicks) {
        this.airTicks = airTicks;
    }

    public Vec3 pendingKnockback() {
        return pendingKnockback;
    }

    public int pendingKnockbackTicks() {
        return pendingKnockbackTicks;
    }

    public void setPendingKnockback(Vec3 knockback, int ticks) {
        this.pendingKnockback = knockback;
        this.pendingKnockbackTicks = ticks;
    }

    public void decrementKnockbackTicks() {
        if (pendingKnockbackTicks > 0) {
            pendingKnockbackTicks--;
            if (pendingKnockbackTicks == 0) {
                pendingKnockback = null;
            }
        }
    }

    public boolean pendingTeleport() {
        return pendingTeleport;
    }

    public void setPendingTeleport(boolean pendingTeleport) {
        this.pendingTeleport = pendingTeleport;
    }

    public Map<Integer, AABB> targets() {
        return targets;
    }

    public void putTarget(int id, AABB box) {
        targets.put(id, box);
    }

    public AABB targetBox(int id) {
        return targets.get(id);
    }
}
