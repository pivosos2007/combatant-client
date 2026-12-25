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
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;

@ModuleInfo(
        id = "autotrap",
        displayName = "AutoTrap",
        aliases = {"Trap", "BoxEnemy"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.ATTACK,
        description = "module.autotrap.description")
public final class AutoTrap extends Module implements WorldRenderContributions.Contributor {

    private static final Set<Block> BLOCKS = Set.of(
            Blocks.OBSIDIAN,
            Blocks.CRYING_OBSIDIAN,
            Blocks.RESPAWN_ANCHOR,
            Blocks.NETHERITE_BLOCK,
            Blocks.ENDER_CHEST,
            Blocks.ANVIL,
            Blocks.CHIPPED_ANVIL,
            Blocks.DAMAGED_ANVIL
    );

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
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<Integer>("autoTrapDelay", 0, 0, 10);
    @SettingId("render") private final BooleanValue render = new BooleanValue("autoTrapRender", true);
    @SettingId("fill_color") private final RGBAColorValue fillColor = new RGBAColorValue("autoTrapFillColor", "#285A9C44");
    @SettingId("line_color") private final RGBAColorValue lineColor = new RGBAColorValue("autoTrapLineColor", "#55AAFFFF");
    @CommonSetting("line_width") @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("autoTrapLineWidth", 2.0F, 1.0F, 6.0F);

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
    private final List<BlockPos> currentTargets = new ArrayList<>();
    private final PlacementPreviewRenderer placementPreview = new PlacementPreviewRenderer();

    @Override
    public void onEnable() {
        placementPreview.reset();
        blockPlacer.enable();
        updateTargets();
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());
    }

    @Override
    public void onDisable() {
        blockPlacer.disable();
        placementPreview.reset();
        currentTargets.clear();
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        if (mc.player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        blockPlacer.tick();
        updateTargets();
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());
        if (autoDisable.get() && currentTargets.isEmpty()) setEnabled(false);
    }

    private void updateTargets() {
        Player target = findTarget();
        if (target == null || mc.level == null) {
            currentTargets.clear();
            blockPlacer.clear();
            return;
        }

        Vec3 velocity = target.getDeltaMovement();
        double ticks = predictTicks.get();
        BlockPos feet = BlockPos.containing(
                target.getX() + velocity.x * ticks,
                target.getY() + velocity.y * ticks,
                target.getZ() + velocity.z * ticks);

        List<BlockPos> candidates = new ArrayList<>();
        if (mode.get() == TrapMode.FULL) {
            for (Direction direction : Direction.Plane.HORIZONTAL) candidates.add(feet.relative(direction));
        }
        if (mode.get() != TrapMode.TOP) {
            for (Direction direction : Direction.Plane.HORIZONTAL) candidates.add(feet.above().relative(direction));
        }
        if (mode.get() != TrapMode.SIDES) candidates.add(feet.above(2));

        List<BlockPos> needed = new ArrayList<>();
        for (BlockPos pos : candidates) {
            if (mc.level.getBlockState(pos).canBeReplaced()) needed.add(pos);
        }
        currentTargets.clear();
        currentTargets.addAll(needed);
        blockPlacer.update(needed);
    }

    private Player findTarget() {
        LivingEntity target = TargetingUtil.findBestTarget(mc, new TargetingUtil.TargetingSettings(
                enemyRange.get(),
                180.0F,
                targetFilters,
                TargetingUtil.TargetPriority.DISTANCE));
        return target instanceof Player player ? player : null;
    }

    private PlacementSlot findPlacementSlot(BlockPos ignored) {
        return PlacementSlot.find(mc.player, AutoTrap::isTargetBlock);
    }

    private PlacementConstraints placementConstraints() {
        return new PlacementConstraints(
                range.get(), wallRange.get(), rotation.get(), movementCorrection.get(),
                false, 1, 0, 0, true, 0);
    }

    private static boolean isTargetBlock(ItemStack stack) {
        return !stack.isEmpty()
                && stack.getItem() instanceof BlockItem blockItem
                && BLOCKS.contains(blockItem.getBlock());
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
