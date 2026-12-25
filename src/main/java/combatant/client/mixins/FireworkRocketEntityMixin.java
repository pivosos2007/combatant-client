/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import combatant.client.events.Events;
import combatant.client.mixininterface.IAttachedFireworkRocket;
import combatant.client.events.impl.FireworkEvent;
import combatant.client.util.aiming.RotationManager;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.combat.ElytraTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.player.ElytraFlightPhysics;

@Mixin(FireworkRocketEntity.class)
public abstract class FireworkRocketEntityMixin implements IAttachedFireworkRocket {

    @Shadow
    @Nullable
    private LivingEntity attachedToEntity;

    @Override
    public boolean combatant$isAttachedTo(LivingEntity entity) {
        return attachedToEntity == entity;
    }

    @Unique
    private static Rotation resolveMoveRotation(LocalPlayer player) {
        ElytraTarget target = Modules.get(ElytraTarget.class);
        if (target != null && target.isManagingFireworks()) {
            Rotation steering = target.getFireworkSteeringRotation();
            if (steering != null) return steering;
            // Never fall back to the camera for a rocket owned by ElytraTarget.
            return RotationManager.INSTANCE.getServerRotation();
        }
        return RotationManager.INSTANCE.getMovementRotation();
    }

    /*
     * Minecraft 26.4.1 applies the attached-rocket update with addDeltaMovement,
     * so the hook must replace the resulting velocity rather than a getDeltaMovement
     * argument: vanilla would otherwise add the boost delta to the unmodified velocity.
     */
    @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;addDeltaMovement(DDD)V"
            )
    )
    private void combatant$fireworkBoost(LivingEntity instance, double x, double y, double z, Operation<Void> original) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || attachedToEntity != mc.player) {
            original.call(instance, x, y, z);
            return;
        }

        Vec3 velocity = instance.getDeltaMovement();
        if (Events.BUS.hasListeners(FireworkEvent.class)) {
            FireworkEvent event = new FireworkEvent(velocity);
            Events.BUS.post(event);
            velocity = event.getVector();
        }
        Rotation steering = resolveMoveRotation(mc.player);
        instance.setDeltaMovement(ElytraFlightPhysics.rocket(velocity, steering));
    }
}
