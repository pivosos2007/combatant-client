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
import combatant.client.util.target.TargetManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

@ModuleInfo(
        id = "autoweb",
        displayName = "AutoWeb",
        aliases = {"FastWeb", "WebEnemy"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.ATTACK,
        description = "module.autoweb.description")
public final class AutoWeb extends Module implements WorldRenderContributions.Contributor {

    private final Minecraft mc = Minecraft.getInstance();
    @CommonSetting({"combat.range", "target_range", "range"}) @SettingId("range") private final NumberValue<Double> range = new NumberValue<Double>("autoWebRange", 4.5D, 1.0D, 6.0D);
    @CommonSetting("combat.wall_range") @SettingId("wall_range") private final NumberValue<Double> wallRange = new NumberValue<Double>("autoWebWallRange", 3.0D, 0.0D, 6.0D);
    @SettingId("enemy_range") private final NumberValue<Double> enemyRange = new NumberValue<Double>("autoWebEnemyRange", 5.0D, 2.0D, 10.0D);
    @CommonSetting("target") @SettingId("targets") private final TargetFilterValue targetFilters =
            targetDefaults().build("autoWebTargets");
    @SettingId("predict_ticks") private final NumberValue<Double> predictTicks = new NumberValue<Double>("autoWebPredictTicks", 1.0D, 0.0D, 5.0D);
    @SettingId("place_at_head") private final BooleanValue placeAtHead = new BooleanValue("autoWebPlaceAtHead", true);
    @SettingId("auto_disable") private final BooleanValue autoDisable = new BooleanValue("autoWebAutoDisable", false);
    @SettingId("rotation") private final EnumValue<PlacementRotationMode> rotation = new EnumValue<>("autoWebRotation", PlacementRotationMode.NORMAL, PlacementRotationMode.values());
    @CommonSetting("strict_interactions") @SettingId("strict_interactions") private final BooleanValue strictInteractions = new BooleanValue("autoWebStrictInteractions", true);
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<Integer>("autoWebDelay", 0, 0, 10);
    @SettingId("render") private final BooleanValue render = new BooleanValue("autoWebRender", true);
    @SettingId("fill_color") private final RGBAColorValue fillColor = new RGBAColorValue("autoWebFillColor", "#FFFFFF44");
    @SettingId("line_color") private final RGBAColorValue lineColor = new RGBAColorValue("autoWebLineColor", "#CCCCCCFF");
    @CommonSetting("line_width") @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("autoWebLineWidth", 2.0F, 1.0F, 6.0F);

    private final BlockPlacer blockPlacer = new BlockPlacer(
            this, ActionPriority.COMBAT + 2,
            this::findPlacementSlot,
            this::placementConstraints,
            delay::get,
            delay::get,
            () -> 1,
            () -> false,
            () -> false
    );
    public enum State { IDLE, NO_WEBS, SEEKING, PLANNING, PLACING, CONFIRMING, COMPLETE }
    private State state = State.IDLE;
    private Player currentTarget;
    private final List<BlockPos> currentTargets = new ArrayList<>();
    private final PlacementPreviewRenderer placementPreview = new PlacementPreviewRenderer();

    @Override
    public void onEnable() {
        if (mc.player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        placementPreview.reset();
        state = State.IDLE;
        blockPlacer.enable(this::stillWanted);
        updateTargets();
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());
    }

    @Override
    public void onDisable() {
        blockPlacer.disable();
        placementPreview.reset();
        currentTargets.clear();
        currentTarget = null;
        state = State.IDLE;
        TargetManager.clear(this);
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
        if (autoDisable.get() && state == State.COMPLETE) setEnabled(false);
    }

    private void updateTargets() {
        if (mc.level == null || mc.player == null) {
            if (currentTarget != null || !currentTargets.isEmpty() || state != State.IDLE) {
                suspend(State.IDLE);
            }
            return;
        }
        Player target = CombatPlacement.target(mc, enemyRange.get(), targetFilters);
        if (target == null) {
            if (currentTarget != null || !currentTargets.isEmpty() || state != State.SEEKING) {
                suspend(State.SEEKING);
            }
            return;
        }
        if (target != currentTarget) blockPlacer.clear();
        currentTarget = target;
        BlockPos feet = CombatPlacement.predictedFeet(target, predictTicks.get());
        BlockPos activePos = blockPlacer.getCurrentPlacementPos();
        currentTargets.clear();
        if (mc.level.getBlockState(feet).canBeReplaced()) currentTargets.add(feet);
        if (placeAtHead.get() && mc.level.getBlockState(feet.above()).canBeReplaced()) currentTargets.add(feet.above());
        if (activePos != null && !currentTargets.contains(activePos)
                && mc.level.getBlockState(activePos).canBeReplaced()
                && stillWanted(activePos)) {
            currentTargets.add(0, activePos);
        }

        boolean hasWebs = findPlacementSlot(null) != null;
        blockPlacer.update(hasWebs ? currentTargets : List.of());
        BlockPos confirmed = blockPlacer.getLastConfirmedPos();
        if (currentTargets.isEmpty() || !hasWebs) {
            if (!blockPlacer.isDone()) state = State.CONFIRMING;
            else if ((confirmed != null && (confirmed.equals(feet) || confirmed.equals(feet.above()))
                    && mc.level.getBlockState(confirmed).is(Blocks.COBWEB))
                    || mc.level.getBlockState(feet).is(Blocks.COBWEB)) state = State.COMPLETE;
            else state = hasWebs ? State.SEEKING : State.NO_WEBS;
        } else {
            state = blockPlacer.getCurrentPlacementPos() == null ? State.PLANNING : State.PLACING;
        }
        TargetManager.publish(this, target, TargetManager.Source.MODULE, 150,
                state.name().toLowerCase(java.util.Locale.ROOT),
                state == State.PLACING, currentTargets.size());
    }

    private void suspend(State next) {
        state = next;
        currentTarget = null;
        currentTargets.clear();
        blockPlacer.clear();
        TargetManager.clear(this);
    }

    public State currentState() { return state; }

    private boolean stillWanted(BlockPos pos) {
        if (pos == null || !CombatPlacement.stillEligible(mc, currentTarget, enemyRange.get(), targetFilters)) return false;
        BlockPos activePos = blockPlacer.getCurrentPlacementPos();
        boolean validCell;
        if (pos.equals(activePos)) {
            validCell = CombatPlacement.isWebCellActiveForTarget(
                    pos, currentTarget, predictTicks.get(), placeAtHead.get(), mc.player.getBoundingBox());
        } else {
            BlockPos feet = CombatPlacement.predictedFeet(currentTarget, predictTicks.get());
            validCell = CombatPlacement.webCell(pos, feet, placeAtHead.get(), mc.player.getBoundingBox());
        }
        if (!validCell) return false;
        // Cobwebs have no solid collision shape. Only the intended target may occupy the cell.
        return mc.level.getEntities(currentTarget, new AABB(pos),
                entity -> !entity.isRemoved() && !entity.isSpectator() && entity.isPickable()).isEmpty();
    }

    private PlacementSlot findPlacementSlot(BlockPos ignored) {
        return mc.player == null ? null : PlacementSlot.find(mc.player, AutoWeb::isWeb);
    }

    private PlacementConstraints placementConstraints() {
        return new PlacementConstraints(
                range.get(), wallRange.get(), rotation.get(), MovementCorrection.SILENT,
                true, 1, 0, 0, true, 0, strictInteractions.get());
    }

    private static boolean isWeb(ItemStack stack) {
        return !stack.isEmpty()
                && stack.getItem() instanceof BlockItem blockItem
                && blockItem.getBlock() == Blocks.COBWEB;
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

    private net.minecraft.world.level.block.state.BlockState previewBlockState() {
        return Blocks.COBWEB.defaultBlockState();
    }

}
