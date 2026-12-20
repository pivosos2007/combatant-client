/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.values.TargetFilterValue;
import combatant.client.config.values.TargetFilterFlag;
import combatant.client.config.CommonSetting;

import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.helpers.PlacementPreviewRenderer;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.automation.ActionPriority;
import combatant.client.automation.placement.PlacementConstraints;
import combatant.client.automation.placement.PlacementRotationMode;
import combatant.client.automation.placement.PlacementSlot;
import combatant.client.util.block.placer.BlockPlacer;
import combatant.client.features.module.modules.combat.surround.BlockPriority;
import combatant.client.features.module.modules.combat.surround.ShellBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Map;

@ModuleInfo(
        id = "autotrap",
        displayName = "AutoTrap",
        aliases = {"Trap", "BoxEnemy"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.ATTACK,
        description = "module.autotrap.description")
public final class AutoTrap extends Module implements WorldRenderContributions.Contributor {

    private final Minecraft mc = Minecraft.getInstance();
    @CommonSetting({"combat.range", "target_range", "range"}) private final NumberValue<Double> range = num("autoTrapRange", "range", 4.5D, 1.0D, 6.0D);
    @CommonSetting("combat.wall_range") private final NumberValue<Double> wallRange = num("autoTrapWallRange", "wall_range", 3.0D, 0.0D, 6.0D);
    private final NumberValue<Double> enemyRange = num("autoTrapEnemyRange", "enemy_range", 5.0D, 2.0D, 10.0D);
    private final TargetFilterValue targetFilters =
            targetFilters("autoTrapTargets", "targets", targetDefaults(), true);
    private final EnumValue<TrapMode> mode = enumSetting("autoTrapMode", "mode", TrapMode.FULL, TrapMode.values());
    private final NumberValue<Double> predictTicks = num("autoTrapPredictTicks", "predict_ticks", 0.5D, 0.0D, 3.0D);
    private final BooleanValue autoDisable = bool("autoTrapAutoDisable", "auto_disable", false);
    private final EnumValue<PlacementRotationMode> rotation = enumSetting(
            "autoTrapRotation", "rotation", PlacementRotationMode.NORMAL, PlacementRotationMode.values());

    private final EnumValue<MovementCorrection> movementCorrection = enumSetting(
            "autoTrapMovementCorrection", "movement_correction", MovementCorrection.SILENT, MovementCorrection.values());
    @CommonSetting("strict_interactions") private final BooleanValue strictInteractions = bool("autoTrapStrictInteractions", "strict_interactions", true);
    private final NumberValue<Integer> delay = num("autoTrapDelay", "delay", 0, 0, 10);
    private final BooleanValue render = bool("autoTrapRender", "render", true);
    private final RGBAColorValue fillColor = color("autoTrapFillColor", "fill_color", "#285A9C44");
    private final RGBAColorValue lineColor = color("autoTrapLineColor", "line_color", "#55AAFFFF");
    @CommonSetting("line_width") private final NumberValue<Float> lineWidth = num("autoTrapLineWidth", "line_width", 2.0F, 1.0F, 6.0F);

    private final BlockPlacer blockPlacer = new BlockPlacer(
            this, ActionPriority.COMBAT + 1,
            this::findPlacementSlot,
            this::placementConstraints,
            delay::get,
            delay::get,
            () -> 1,
            () -> false,
            () -> false
    );
    private List<BlockPos> currentTargets = List.of();
    private Player currentTarget;
    private BlockPos plannedFeet;
    private final PlacementPreviewRenderer placementPreview = new PlacementPreviewRenderer();

    @Override
    public void onEnable() {
        if (mc.player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        placementPreview.reset();
        blockPlacer.enable(this::stillWanted);
        updateTargets();
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());
    }

    @Override
    public void onDisable() {
        blockPlacer.disable();
        placementPreview.reset();
        currentTargets = List.of();
        currentTarget = null;
        plannedFeet = null;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        if (mc.player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        updateTargets();
        blockPlacer.tick();
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());
        if (autoDisable.get() && currentTarget != null && blockPlacer.isDone()) setEnabled(false);
    }

    private void updateTargets() {
        Player previousTarget = currentTarget;
        currentTarget = CombatPlacement.target(mc, enemyRange.get(), targetFilters);
        if (currentTarget == null || mc.level == null) {
            currentTargets = List.of();
            plannedFeet = null;
            blockPlacer.clear();
            return;
        }
        if (currentTarget != previousTarget) {
            blockPlacer.clear();
            plannedFeet = null;
        }
        BlockPos liveFeet = CombatPlacement.predictedFeet(currentTarget, predictTicks.get());
        if (plannedFeet == null
                || blockPlacer.isDone()
                || !CombatPlacement.isWithinTrapFootprint(currentTarget, plannedFeet, predictTicks.get())) {
            plannedFeet = liveFeet;
        }
        currentTargets = CombatPlacement.trap(plannedFeet, mode.get(), ShellBlocks.replaceable(mc.level));
        blockPlacer.update(currentTargets);
    }

    private boolean stillWanted(BlockPos pos) {
        return pos != null
                && plannedFeet != null
                && currentTargets.contains(pos)
                && CombatPlacement.stillEligible(mc, currentTarget, enemyRange.get(), targetFilters)
                && CombatPlacement.isWithinTrapFootprint(currentTarget, plannedFeet, predictTicks.get());
    }

    private PlacementSlot findPlacementSlot(BlockPos ignored) {
        return mc.player == null ? null : ShellBlocks.find(mc.player, BlockPriority.ANY);
    }

    private PlacementConstraints placementConstraints() {
        return new PlacementConstraints(
                range.get(), wallRange.get(), rotation.get(), movementCorrection.get(),
                false, 1, 0, 0, true, 0, strictInteractions.get());
    }

    private static Map<TargetFilterFlag, Boolean> targetDefaults() {
        return Map.ofEntries(Map.entry(TargetFilterFlag.IGNORE_FRIENDS, true), Map.entry(TargetFilterFlag.IGNORE_STAFF, true), Map.entry(TargetFilterFlag.IGNORE_ENEMIES, false), Map.entry(TargetFilterFlag.IGNORE_NAKED, false), Map.entry(TargetFilterFlag.IGNORE_MARKED, true), Map.entry(TargetFilterFlag.VISIBLE_ONLY, false));
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || !render.get() || mc.level == null) return;
        placementPreview.render(renderer, mc.level, currentTargets, previewBlockState(),
                fillColor.getArgb(), lineColor.getArgb(), lineWidth.get());
    }

    private BlockState previewBlockState() {
        PlacementSlot slot = findPlacementSlot(null);
        return slot != null && slot.stack().getItem() instanceof BlockItem item
                ? item.getBlock().defaultBlockState() : null;
    }


    public enum TrapMode {
        FULL,
        TOP,
        SIDES
    }
}
