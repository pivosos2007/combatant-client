/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.SettingId;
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
    @SettingId("mode") private final EnumValue<Mode> mode = new EnumValue<>("selfTrapMode", Mode.HEAD, Mode.values());
    @CommonSetting("shell.block_priority") @SettingId("block_priority") private final EnumValue<BlockPriority> blockPriority = new EnumValue<>("selfTrapBlockPriority", BlockPriority.ANY, BlockPriority.values());
    @CommonSetting("shell.blocks_per_tick") // Rotating places one cell per tick (one rotation per movement packet); only rotation-free placing batches.
    @SettingId("blocks_per_tick") private final NumberValue<Integer> blocksPerTick = new NumberValue<Integer>("selfTrapBlocksPerTick", 4, 1, 8).visibleWhen(() -> this.rotation.get() == PlacementRotationMode.NO_ROTATION);
    @CommonSetting("shell.dynamic_hitbox") @SettingId("dynamic_hitbox") private final BooleanValue dynamicHitbox = new BooleanValue("selfTrapDynamicHitbox", true);
    @CommonSetting("shell.support") @SettingId("support") private final BooleanValue support = new BooleanValue("selfTrapSupport", true);
    @CommonSetting("shell.attack_crystals") @SettingId("attack_crystals") private final BooleanValue attackCrystals = new BooleanValue("selfTrapAttackCrystals", true);
    @CommonSetting("shell.crystal_delay") @SettingId("crystal_delay") private final NumberValue<Integer> crystalDelay = new NumberValue<Integer>("selfTrapCrystalDelay", 0, 0, 10).visibleWhen(attackCrystals::get);
    @CommonSetting("shell.place_while_using") @SettingId("place_while_using") private final BooleanValue placeWhileUsing = new BooleanValue("selfTrapPlaceWhileUsing", false);
    @CommonSetting("shell.swap_back_delay") @SettingId("swap_back_delay") private final NumberValue<Integer> swapBackDelay = new NumberValue<Integer>("selfTrapSwapBackDelay", 0, 0, 10);
    @SettingId("disable_on_jump") private final BooleanValue disableOnJump = new BooleanValue("selfTrapDisableOnJump", true);
    @CommonSetting("shell.disable_in_air") @SettingId("disable_in_air") private final BooleanValue disableInAir = new BooleanValue("selfTrapDisableInAir", false);
    @SettingId("auto_disable") private final BooleanValue autoDisable = new BooleanValue("selfTrapAutoDisable", false);
    @CommonSetting("shell.warn_no_blocks") @SettingId("warn_no_blocks") private final BooleanValue warnNoBlocks = new BooleanValue("selfTrapWarnNoBlocks", true);
    @SettingId("rotation") private final EnumValue<PlacementRotationMode> rotation = new EnumValue<>("selfTrapRotation", PlacementRotationMode.NORMAL, PlacementRotationMode.values());
    @SettingId("movement_correction") private final EnumValue<MovementCorrection> movementCorrection = new EnumValue<>("selfTrapMovementCorrection", MovementCorrection.SILENT, MovementCorrection.values());
    @CommonSetting({"combat.range", "target_range", "range"}) @SettingId("range") private final NumberValue<Double> range = new NumberValue<Double>("selfTrapRange", 4.5D, 1.0D, 6.0D);
    @CommonSetting("combat.wall_range") @SettingId("wall_range") private final NumberValue<Double> wallRange = new NumberValue<Double>("selfTrapWallRange", 3.0D, 0.0D, 6.0D);
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<Integer>("selfTrapDelay", 0, 0, 10);
    @SettingId("render") private final BooleanValue render = new BooleanValue("selfTrapRender", true);
    @SettingId("fill_color") private final RGBAColorValue fillColor = new RGBAColorValue("selfTrapFillColor", "#285A9C44");
    @SettingId("line_color") private final RGBAColorValue lineColor = new RGBAColorValue("selfTrapLineColor", "#55AAFFFF");
    @CommonSetting("line_width") @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("selfTrapLineWidth", 2.0F, 1.0F, 6.0F);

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
