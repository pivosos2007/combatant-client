/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.config.SettingId;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.BlockPlacementInputEvent;
import combatant.client.events.impl.CrosshairTargetUpdateEvent;
import combatant.client.events.impl.BlockOutlineShapeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.helpers.TickDelta;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.LiquidPlacementRaycast;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;

@ModuleInfo(
        id = "liquidinteract",
        displayName = "LiquidInteract",
        aliases = {"LiquidPlace", "WaterInteract"},
        category = ModuleCategory.PLAYER,
        subcategory = ModuleSubcategory.EXPLOIT,
        description = "module.liquidinteract.description")
public final class LiquidInteract extends Module {
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("distance") private final NumberValue<Double> distance = new NumberValue<Double>("liquidinteract_distance", 4.5, 0.5, 6.0);

    @EventHandler
    private void onBlockOutlineShape(BlockOutlineShapeEvent event) {
        if (!isEnabled() || mc.player == null || !hasBlockInHand(mc.player)
                || !event.getShape().isEmpty()
                || event.getState().getFluidState().isEmpty()) return;
        event.setShape(event.getState().getFluidState().getShape(event.getWorld(), event.getPos()));
    }

    @EventHandler(priority = -1000)
    private void onCrosshairTargetUpdate(CrosshairTargetUpdateEvent event) {
        if (!isEnabled() || mc.level == null || mc.player == null
                || !hasBlockInHand(mc.player) || mc.options.keyAttack.isDown()) return;

        HitResult current = event.getHitResult();
        if (current instanceof EntityHitResult || event.getTargetedEntity() != null) return;

        BlockHitResult target = trace(event.getTickDelta());
        if (current instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
                && !isLiquidTarget(block)) {
            double currentDistance = block.getLocation().distanceToSqr(mc.player.getEyePosition(event.getTickDelta()));
            double range = range();
            if (currentDistance <= range * range && (!isLiquidTarget(target)
                    || currentDistance <= target.getLocation().distanceToSqr(
                            mc.player.getEyePosition(event.getTickDelta())) + 1.0e-7)) return;
        }
        event.setHitResult(target);
        event.setTargetedEntity(null);
    }

    @EventHandler(priority = -500)
    private void onPlacementInput(BlockPlacementInputEvent event) {
        if (!isEnabled() || event.isCancelled() || event.getReplayOwner() != null
                || mc.level == null || mc.player == null || !hasBlockInHand(mc.player)
                || !(event.getTarget() instanceof BlockHitResult hit) || !isLiquidTarget(hit)) return;

        InteractionHand hand = isBlockItem(mc.player.getMainHandItem())
                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        event.claim(hand);
        BlockHitResult target = trace(TickDelta.tickProgress(false));
        if (target.getType() == HitResult.Type.BLOCK) {
            BlockInteractionPipeline.INSTANCE.useBlockInput(this, target);
        }
    }

    private BlockHitResult trace(float tickDelta) {
        LocalPlayer player = mc.player;
        return LiquidPlacementRaycast.trace(mc.level, player.getEyePosition(tickDelta),
                player.getViewVector(tickDelta), range(),
                CollisionContext.of(player), player.getBoundingBox());
    }

    private double range() {
        return Math.min(distance.get(), mc.player.blockInteractionRange());
    }

    private boolean isLiquidTarget(BlockHitResult hit) {
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        BlockState state = mc.level.getBlockState(hit.getBlockPos());
        return !state.getFluidState().isEmpty() && state.getShape(mc.level, hit.getBlockPos()).isEmpty();
    }

    /**
     * An attack can be processed before the next crosshair update (e.g. immediately after
     * switching items or pressing attack). Do not let a placement-only fluid hit become a
     * START_DIGGING packet for water or lava. Preserve real block targets, including kelp.
     */
    public void restoreVanillaAttackTarget() {
        if (!isEnabled() || mc.level == null || mc.player == null
                || !(mc.hitResult instanceof BlockHitResult target)
                || target.getType() != HitResult.Type.BLOCK) return;

        BlockState state = mc.level.getBlockState(target.getBlockPos());
        if (state.getFluidState().isEmpty()
                || !state.getShape(mc.level, target.getBlockPos()).isEmpty()) return;

        mc.hitResult = mc.player.pick(mc.player.blockInteractionRange(), TickDelta.tickProgress(false), false);
        mc.crosshairPickEntity = null;
    }

    private static boolean hasBlockInHand(LocalPlayer player) {
        return isBlockItem(player.getMainHandItem()) || isBlockItem(player.getOffhandItem());
    }

    private static boolean isBlockItem(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem;
    }
}
