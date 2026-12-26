/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.SettingId;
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

@ModuleInfo(
        id = "autotrap",
        displayName = "AutoTrap",
        aliases = {"Trap", "BoxEnemy"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.ATTACK,
        description = "module.autotrap.description")
public final class AutoTrap extends Module implements WorldRenderContributions.Contributor {

    private final Minecraft mc = Minecraft.getInstance();
    @CommonSetting({"combat.range", "target_range", "range"}) @SettingId("range") private final NumberValue<Double> range = new NumberValue<Double>("autoTrapRange", 4.5D, 1.0D, 6.0D);
    @CommonSetting("combat.wall_range") @SettingId("wall_range") private final NumberValue<Double> wallRange = new NumberValue<Double>("autoTrapWallRange", 3.0D, 0.0D, 6.0D);
    @SettingId("enemy_range") private final NumberValue<Double> enemyRange = new NumberValue<Double>("autoTrapEnemyRange", 5.0D, 2.0D, 10.0D);
    @CommonSetting("target") @SettingId("targets") private final TargetFilterValue targetFilters =
            targetDefaults().build("autoTrapTargets");
    @SettingId("mode") private final EnumValue<TrapMode> mode = new EnumValue<>("autoTrapMode", TrapMode.FULL, TrapMode.values());
    @SettingId("predict_ticks") private final NumberValue<Double> predictTicks = new NumberValue<Double>("autoTrapPredictTicks", 0.5D, 0.0D, 3.0D);
    @SettingId("auto_disable") private final BooleanValue autoDisable = new BooleanValue("autoTrapAutoDisable", false);
    @SettingId("rotation") private final EnumValue<PlacementRotationMode> rotation = new EnumValue<>("autoTrapRotation", PlacementRotationMode.NORMAL, PlacementRotationMode.values());

    @SettingId("movement_correction") private final EnumValue<MovementCorrection> movementCorrection = new EnumValue<>("autoTrapMovementCorrection", MovementCorrection.SILENT, MovementCorrection.values());
    @CommonSetting("strict_interactions") @SettingId("strict_interactions") private final BooleanValue strictInteractions = new BooleanValue("autoTrapStrictInteractions", true);
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<Integer>("autoTrapDelay", 0, 0, 10);
    @SettingId("render") private final BooleanValue render = new BooleanValue("autoTrapRender", true);
    @SettingId("fill_color") private final RGBAColorValue fillColor = new RGBAColorValue("autoTrapFillColor", "#285A9C44");
    @SettingId("line_color") private final RGBAColorValue lineColor = new RGBAColorValue("autoTrapLineColor", "#55AAFFFF");
    @CommonSetting("line_width") @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("autoTrapLineWidth", 2.0F, 1.0F, 6.0F);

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
            if (previousTarget != null || plannedFeet != null || !currentTargets.isEmpty()) {
                currentTargets = List.of();
                plannedFeet = null;
                blockPlacer.clear();
            }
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

    private static TargetFilterValue.Builder targetDefaults() {
        return TargetFilterValue.builder(true)
                .defaultTo(TargetFilterFlag.IGNORE_FRIENDS, true)
                .defaultTo(TargetFilterFlag.IGNORE_STAFF, true)
                .defaultTo(TargetFilterFlag.IGNORE_ENEMIES, false)
                .defaultTo(TargetFilterFlag.IGNORE_NAKED, false)
                .defaultTo(TargetFilterFlag.IGNORE_MARKED, true)
                .defaultTo(TargetFilterFlag.VISIBLE_ONLY, false);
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
