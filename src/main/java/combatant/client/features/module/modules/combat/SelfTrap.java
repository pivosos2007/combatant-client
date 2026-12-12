/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;


import combatant.client.config.CommonSetting;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.features.module.modules.combat.surround.BlockPriority;
import combatant.client.features.module.modules.combat.surround.CrystalClearer;
import combatant.client.features.module.modules.combat.surround.ShellBlocks;
import combatant.client.features.module.modules.combat.surround.SurroundPlanner;
import combatant.client.features.module.modules.combat.surround.SurroundPlanner.Pos;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.helpers.PlacementPreviewRenderer;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.automation.placement.PlacementConstraints;
import combatant.client.automation.placement.PlacementRotationMode;
import combatant.client.automation.placement.PlacementSlot;
import combatant.client.util.block.placer.BlockPlacer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@ModuleInfo(
        id = "selftrap",
        displayName = "SelfTrap",
        aliases = {"HeadTrap", "TopTrap"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.PROTECT,
        description = "module.selftrap.description")
public final class SelfTrap extends Module implements WorldRenderContributions.Contributor {

    /** Gap between two "out of blocks" warnings, so a fight does not flood the HUD. */
    private static final long NO_BLOCKS_WARN_INTERVAL_MS = 3000L;

    private final Minecraft mc = Minecraft.getInstance();
    private final EnumValue<Mode> mode = enumSetting("selfTrapMode", "mode", Mode.HEAD, Mode.values());
    @CommonSetting("shell.block_priority")
    private final EnumValue<BlockPriority> blockPriority = enumSetting("selfTrapBlockPriority", "block_priority", BlockPriority.ANY, BlockPriority.values());
    // Rotating places one cell per tick (one rotation per movement packet); only rotation-free placing batches.
    @CommonSetting("shell.blocks_per_tick")
    private final NumberValue<Integer> blocksPerTick = visibleWhen(num("selfTrapBlocksPerTick", "blocks_per_tick", 4, 1, 8),
            () -> this.rotation.get() == PlacementRotationMode.NO_ROTATION);
    @CommonSetting("shell.dynamic_hitbox")
    private final BooleanValue dynamicHitbox = bool("selfTrapDynamicHitbox", "dynamic_hitbox", true);
    @CommonSetting("shell.support")
    private final BooleanValue support = bool("selfTrapSupport", "support", true);
    @CommonSetting("shell.attack_crystals")
    private final BooleanValue attackCrystals = bool("selfTrapAttackCrystals", "attack_crystals", true);
    @CommonSetting("shell.crystal_delay")
    private final NumberValue<Integer> crystalDelay = visibleWhen(
            num("selfTrapCrystalDelay", "crystal_delay", 0, 0, 10),
            attackCrystals::get);
    @CommonSetting("shell.place_while_using")
    private final BooleanValue placeWhileUsing = bool("selfTrapPlaceWhileUsing", "place_while_using", false);
    @CommonSetting("shell.swap_back_delay")
    private final NumberValue<Integer> swapBackDelay = num("selfTrapSwapBackDelay", "swap_back_delay", 0, 0, 10);
    private final BooleanValue disableOnJump = bool("selfTrapDisableOnJump", "disable_on_jump", true);
    @CommonSetting("shell.disable_in_air")
    private final BooleanValue disableInAir = bool("selfTrapDisableInAir", "disable_in_air", false);
    private final BooleanValue autoDisable = bool("selfTrapAutoDisable", "auto_disable", false);
    @CommonSetting("shell.warn_no_blocks")
    private final BooleanValue warnNoBlocks = bool("selfTrapWarnNoBlocks", "warn_no_blocks", true);
    private final EnumValue<PlacementRotationMode> rotation = enumSetting(
            "selfTrapRotation", "rotation", PlacementRotationMode.NORMAL, PlacementRotationMode.values());
    private final EnumValue<MovementCorrection> movementCorrection = enumSetting(
            "selfTrapMovementCorrection", "movement_correction", MovementCorrection.SILENT, MovementCorrection.values());
    @CommonSetting({"combat.range", "target_range", "range"})
    private final NumberValue<Double> range = num("selfTrapRange", "range", 4.5D, 1.0D, 6.0D);
    @CommonSetting("combat.wall_range")
    private final NumberValue<Double> wallRange = num("selfTrapWallRange", "wall_range", 3.0D, 0.0D, 6.0D);
    private final NumberValue<Integer> delay = num("selfTrapDelay", "delay", 0, 0, 10);
    private final BooleanValue render = bool("selfTrapRender", "render", true);
    private final RGBAColorValue fillColor = color("selfTrapFillColor", "fill_color", "#285A9C44");
    private final RGBAColorValue lineColor = color("selfTrapLineColor", "line_color", "#55AAFFFF");
    @CommonSetting("line_width")
    private final NumberValue<Float> lineWidth = num("selfTrapLineWidth", "line_width", 2.0F, 1.0F, 6.0F);

    private final BlockPlacer blockPlacer = new BlockPlacer(
            this, 10,
            this::findPlacementSlot,
            this::placementConstraints,
            delay::get,
            delay::get,
            blocksPerTick::get,
            () -> true,
            placeWhileUsing::get
    );
    private final CrystalClearer crystalClearer = new CrystalClearer();
    private final List<BlockPos> currentTargets = new ArrayList<>();
    private final PlacementPreviewRenderer placementPreview = new PlacementPreviewRenderer();
    private long lastNoBlocksWarningMs;

    @Override
    public void onEnable() {
        if (mc.player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        crystalClearer.reset();
        lastNoBlocksWarningMs = 0L;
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
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        if (disableOnJump.get() && (mc.options.keyJump.isDown() || player.getDeltaMovement().y > 0.15D)) {
            setEnabled(false);
            return;
        }
        if (disableInAir.get() && !player.onGround()) {
            setEnabled(false);
            return;
        }

        updateTargets();


        warnIfOutOfBlocks(player);
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());
        blockPlacer.tick();
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());

        if (autoDisable.get() && currentTargets.isEmpty()) setEnabled(false);
    }

    /**
     * Breaks crystals standing in a wall cell from the start-of-tick hook. {@code onTick} runs after the movement
     * packet, so the attack went out behind that tick's flying packet and Grim's Post check flagged it.
     */
    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled() || !attackCrystals.get()) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        crystalClearer.clear(mc, player, currentTargets, range.get(), crystalDelay.get());
    }

    private void warnIfOutOfBlocks(LocalPlayer player) {
        if (!warnNoBlocks.get() || currentTargets.isEmpty()) return;
        if (ShellBlocks.find(player, blockPriority.get()) != null) return;
        long now = Util.getMillis();
        if (now - lastNoBlocksWarningMs < NO_BLOCKS_WARN_INTERVAL_MS) return;
        lastNoBlocksWarningMs = now;
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(SelfTrap.class, NotificationMessage.Severity.WARNING, I18n.get("notification.selftrap.no_blocks")));
    }

    private void updateTargets() {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            currentTargets.clear();
            blockPlacer.clear();
            return;
        }

        Mode currentMode = mode.get();
        Set<Pos> footprint = ShellBlocks.footprint(player, dynamicHitbox.get());
        List<BlockPos> needed = ShellBlocks.toBlockPos(SurroundPlanner.order(
                SurroundPlanner.trap(footprint, currentMode != Mode.HEAD, currentMode == Mode.FULL),
                ShellBlocks.replaceable(mc.level),
                SurroundPlanner.bodyCells(footprint),
                support.get()));

        currentTargets.clear();
        currentTargets.addAll(needed);
        blockPlacer.update(needed);
    }

    private PlacementSlot findPlacementSlot(BlockPos ignored) {
        LocalPlayer player = mc.player;
        return player == null ? null : ShellBlocks.find(player, blockPriority.get());
    }

    private PlacementConstraints placementConstraints() {
        return new PlacementConstraints(
                range.get(), wallRange.get(), rotation.get(), movementCorrection.get(),
                false, 1, swapBackDelay.get(), swapBackDelay.get(), true, 0);
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || !render.get() || mc.level == null) return;
        placementPreview.render(renderer, mc.level, currentTargets, previewBlockState(),
                fillColor.getArgb(), lineColor.getArgb(), lineWidth.get());
    }

    private BlockState previewBlockState() {
        PlacementSlot slot = mc.player == null ? null : ShellBlocks.find(mc.player, blockPriority.get());
        return slot != null && slot.stack().getItem() instanceof BlockItem item
                ? item.getBlock().defaultBlockState() : null;
    }


    public enum Mode {
        /** Just the roof over your head. */
        HEAD,
        /** Roof plus the head-level cells beside you, which stops crystals going off at face height. */
        FACE,
        /** Face, plus the roof-level cells beside the roof. */
        FULL
    }
}
