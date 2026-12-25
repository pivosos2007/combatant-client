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
import combatant.client.automation.placement.PlacementConstraints;
import combatant.client.automation.placement.PlacementRotationMode;
import combatant.client.automation.placement.PlacementSlot;
import combatant.client.util.block.placer.BlockPlacer;
import combatant.client.util.target.TargetingUtil;
import combatant.client.util.target.TargetManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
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
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<Integer>("autoWebDelay", 0, 0, 10);
    @SettingId("render") private final BooleanValue render = new BooleanValue("autoWebRender", true);
    @SettingId("fill_color") private final RGBAColorValue fillColor = new RGBAColorValue("autoWebFillColor", "#FFFFFF44");
    @SettingId("line_color") private final RGBAColorValue lineColor = new RGBAColorValue("autoWebLineColor", "#CCCCCCFF");
    @CommonSetting("line_width") @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("autoWebLineWidth", 2.0F, 1.0F, 6.0F);

    private final BlockPlacer blockPlacer = new BlockPlacer(
            this, 10,
            this::findPlacementSlot,
            this::placementConstraints,
            delay::get,
            delay::get,
            () -> 1,
            () -> true,
            () -> false
    );
    public enum State { IDLE, NO_WEBS, SEEKING, PLANNING, PLACING, CONFIRMING, COMPLETE }
    private State state = State.IDLE;
    private Player currentTarget;
    private boolean attemptedPlacement;
    private boolean placementConfirmed;
    private final List<BlockPos> requestedPositions = new ArrayList<>();
    private final List<BlockPos> currentTargets = new ArrayList<>();
    private final PlacementPreviewRenderer placementPreview = new PlacementPreviewRenderer();

    @Override
    public void onEnable() {
        placementPreview.reset();
        state = State.IDLE;
        attemptedPlacement = false;
        placementConfirmed = false;
        requestedPositions.clear();
        blockPlacer.enable();
        updateTargets();
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());
    }

    @Override
    public void onDisable() {
        blockPlacer.disable();
        placementPreview.reset();
        currentTargets.clear();
        requestedPositions.clear();
        placementConfirmed = false;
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
        if (state == State.PLANNING || state == State.PLACING || state == State.CONFIRMING) {
            blockPlacer.tick();
        }
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());
        if (autoDisable.get() && attemptedPlacement && state == State.COMPLETE) setEnabled(false);
    }

    private void updateTargets() {
        if (mc.level == null || mc.player == null) {
            suspend(State.IDLE);
            return;
        }
        if (findPlacementSlot(BlockPos.ZERO) == null) {
            suspend(State.NO_WEBS);
            return;
        }
        Player target = findTarget();
        if (target == null) {
            suspend(State.SEEKING);
            return;
        }
        if (target != currentTarget) {
            attemptedPlacement = false;
            placementConfirmed = false;
            requestedPositions.clear();
        }
        if (attemptedPlacement && !placementConfirmed) {
            placementConfirmed = requestedPositions.stream()
                    .anyMatch(pos -> mc.level.getBlockState(pos).is(Blocks.COBWEB));
        }
        currentTarget = target;
        Vec3 velocity = target.getDeltaMovement();
        double ticks = predictTicks.get();
        BlockPos feet = BlockPos.containing(
                target.getX() + velocity.x * ticks,
                target.getY() + velocity.y * ticks,
                target.getZ() + velocity.z * ticks);
        List<BlockPos> needed = new ArrayList<>(2);
        if (mc.level.getBlockState(feet).canBeReplaced() && !mc.level.getBlockState(feet).is(Blocks.COBWEB)) {
            needed.add(feet);
        }
        BlockPos head = feet.above();
        if (placeAtHead.get() && mc.level.getBlockState(head).canBeReplaced()
                && !mc.level.getBlockState(head).is(Blocks.COBWEB)) {
            needed.add(head);
        }
        currentTargets.clear();
        currentTargets.addAll(needed);
        if (needed.isEmpty()) {
            blockPlacer.clear();
            state = placementConfirmed ? State.COMPLETE : State.SEEKING;
        } else {
            boolean reachable = needed.stream().anyMatch(pos ->
                    mc.player.position().distanceToSqr(Vec3.atCenterOf(pos)) <= range.get() * range.get());
            if (!reachable) {
                blockPlacer.clear();
                state = State.PLANNING;
            } else {
                blockPlacer.update(needed);
                attemptedPlacement = true;
                requestedPositions.clear();
                requestedPositions.addAll(needed);
                state = State.PLACING;
            }
        }
        TargetManager.publish(this, target, TargetManager.Source.MODULE, 150,
                state.name().toLowerCase(java.util.Locale.ROOT),
                state == State.PLACING, currentTargets.size());
    }

    private void suspend(State next) {
        state = next;
        currentTarget = null;
        attemptedPlacement = false;
        placementConfirmed = false;
        requestedPositions.clear();
        currentTargets.clear();
        blockPlacer.clear();
        TargetManager.clear(this);
    }

    public State currentState() { return state; }

    private Player findTarget() {
        TargetingUtil.TargetingSettings settings = new TargetingUtil.TargetingSettings(
                enemyRange.get(), 180.0F, targetFilters, TargetingUtil.TargetPriority.DISTANCE);
        List<LivingEntity> eligible = TargetingUtil.findTargets(mc, settings);
        LivingEntity shared = TargetManager.getTarget(false);
        if (shared instanceof Player player && eligible.contains(player)) return player;
        return eligible.isEmpty() ? null : eligible.get(0) instanceof Player player ? player : null;
    }

    private PlacementSlot findPlacementSlot(BlockPos ignored) {
        return PlacementSlot.find(mc.player, AutoWeb::isWeb);
    }

    private PlacementConstraints placementConstraints() {
        return new PlacementConstraints(
                range.get(), wallRange.get(), rotation.get(), MovementCorrection.SILENT,
                true, 1, 0, 0, true, 0);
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
