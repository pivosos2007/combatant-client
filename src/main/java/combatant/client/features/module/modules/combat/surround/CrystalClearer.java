/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.surround;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.List;
import combatant.client.features.module.modules.combat.autocrystal.AutoCrystalInteractionUtil;
import combatant.client.util.aiming.RestrictedSingleUseAction;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.data.RotationWithVector;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.aiming.raytrace.RotationRaytrace;
import combatant.client.util.block.interaction.FaceVisibility;
import combatant.client.util.combat.AttackUtil;
import combatant.client.util.combat.CombatBlockUseUtil;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.PacketWindow;

/** Breaks end crystals that sit where a wall block has to go. */
public final class CrystalClearer {

    private static final int ROTATION_PRIORITY = 35;

    private int cooldown;

    public void reset() {
        cooldown = 0;
        RotationManager.INSTANCE.clear(this);
    }

    /**
     * Aims at the nearest crystal inside the cells that is within reach and attacks it once the aim is set, then waits
     * {@code delayTicks} before the next hit. Only attack on a clear line to a crystal in the shell.
     */
    public void clear(Minecraft mc, LocalPlayer player, Collection<BlockPos> cells, double range, int delayTicks) {
        if (mc.level == null || mc.gameMode == null || cells.isEmpty()) return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (player.isUsingItem()) return;

        double reach = Math.min(range, player.entityInteractionRange());
        if (!(reach > 0)) return;
        double reachSq = reach * reach;
        Vec3 eyes = FaceVisibility.serverEyePosition(player);
        EndCrystal nearest = null;
        double nearestSq = Double.MAX_VALUE;
        for (BlockPos cell : cells) {
            for (EndCrystal crystal : mc.level.getEntitiesOfClass(EndCrystal.class, new AABB(cell), EndCrystal::isAlive)) {
                double distSq = AutoCrystalInteractionUtil.distanceSqToBox(eyes, crystal.getBoundingBox());
                if (distSq <= reachSq && distSq < nearestSq) {
                    nearest = crystal;
                    nearestSq = distSq;
                }
            }
        }
        if (nearest == null) return;

        EndCrystal crystal = nearest;
        RotationWithVector aim = RotationRaytrace.raytraceBox(eyes, crystal.getBoundingBox().deflate(AutoCrystalInteractionUtil.AIM_INSET),
                reach + AutoCrystalInteractionUtil.AIM_INSET, 0);
        if (aim == null) return;

        RotationManager.INSTANCE.setRotationTarget(new RotationTarget(
                aim.rotation().normalize(),
                crystal,
                List.of(),
                1,
                2.0f,
                true,
                MovementCorrection.SILENT,
                new RestrictedSingleUseAction(() -> attack(mc, player, crystal, cells, reach, delayTicks))
        ), ROTATION_PRIORITY, this);
    }

    private void attack(Minecraft mc, LocalPlayer player, EndCrystal crystal, Collection<BlockPos> cells,
                        double reach, int delayTicks) {
        if (mc.gameMode == null || mc.player != player || !player.isAlive() || player.isSpectator()
                || player.isUsingItem() || !crystal.isAlive() || crystal.isRemoved() || crystal.level() != mc.level) return;
        if (CombatBlockUseUtil.containerBusy(mc)
                || PacketWindow.INSTANCE.isPostMovement()
                || !PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.ATTACK_ENTITY)) return;
        if (cells.stream().noneMatch(pos -> crystal.getBoundingBox().intersects(new AABB(pos)))) return;
        if (!InventorySwap.INSTANCE.attackSlotReady()) return;
        Rotation rotation = RotationManager.INSTANCE.getServerRotation();
        if (rotation == null || rotation == Rotation.ZERO) return;
        Vec3 eyes = FaceVisibility.serverEyePosition(player);
        Vec3 direction = rotation.directionVector();
        if (AutoCrystalInteractionUtil.attackHit(player, crystal, eyes, direction, reach) == null
                || AutoCrystalInteractionUtil.attackHit(player, crystal, player.getEyePosition(), direction, reach) == null) return;

        mc.gameMode.attack(player, crystal);
        AttackUtil.swingMainHand(player);
        cooldown = delayTicks;
    }
}
