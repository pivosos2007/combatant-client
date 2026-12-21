/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.config.SettingId;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.automation.ActionPriority;
import combatant.client.automation.AutomationRuntime;
import combatant.client.automation.AutomationTask;
import combatant.client.automation.actions.JumpAction;
import combatant.client.automation.placement.PlacementConstraints;
import combatant.client.automation.placement.PlacementRotationMode;
import combatant.client.automation.placement.PlacementSlot;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.features.module.modules.combat.surround.BlockPriority;
import combatant.client.features.module.modules.combat.surround.ShellBlocks;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.helpers.PlacementPreviewRenderer;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.block.placer.BlockPlacer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Puts a blast-resistant block into the cell the player stands in: jump, and the moment the hitbox has cleared the
 * cell, place the block there through the shared {@link BlockPlacer}. The player then lands on top of it, so
 * crystals can no longer be set off at the feet. Nothing is spoofed; the jump is the vanilla one, so the server
 * sees a legal jump and a legal placement.
 */
@ModuleInfo(
        id = "burrow",
        displayName = "Burrow",
        aliases = {"SelfFill", "FeetBlock"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.PROTECT,
        description = "module.burrow.description")
public final class Burrow extends Module implements WorldRenderContributions.Contributor {

    /** Ticks the whole jump-and-place may take before it is given up. */
    private static final int TIMEOUT_TICKS = 40;
    private static final int JUMP_TIMEOUT_TICKS = 20;

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("block_priority") private final EnumValue<BlockPriority> blockPriority = new EnumValue<>("burrowBlockPriority", BlockPriority.ANY, BlockPriority.values());
    @SettingId("rotation") private final EnumValue<PlacementRotationMode> rotation = new EnumValue<>("burrowRotation", PlacementRotationMode.NORMAL, PlacementRotationMode.values());
    @SettingId("movement_correction") private final EnumValue<MovementCorrection> movementCorrection = new EnumValue<>("burrowMovementCorrection", MovementCorrection.SILENT, MovementCorrection.values());
    @SettingId("range") private final NumberValue<Double> range = new NumberValue<Double>("burrowRange", 4.5D, 1.0D, 6.0D);
    @SettingId("swap_back_delay") private final NumberValue<Integer> swapBackDelay = new NumberValue<Integer>("burrowSwapBackDelay", 0, 0, 10);
    @SettingId("auto_disable") private final BooleanValue autoDisable = new BooleanValue("burrowAutoDisable", true);
    @SettingId("render") private final BooleanValue render = new BooleanValue("burrowRender", true);
    @SettingId("fill_color") private final RGBAColorValue fillColor = new RGBAColorValue("burrowFillColor", "#285A9C44");
    @SettingId("line_color") private final RGBAColorValue lineColor = new RGBAColorValue("burrowLineColor", "#55AAFFFF");
    @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("burrowLineWidth", 2.0F, 1.0F, 6.0F);

    private final BlockPlacer blockPlacer = new BlockPlacer(
            this, 10,
            this::findPlacementSlot,
            this::placementConstraints,
            () -> 0,
            () -> 0,
            () -> 1,
            () -> true,
            () -> true
    );
    private final PlacementPreviewRenderer placementPreview = new PlacementPreviewRenderer();
    private final ArrayList<BlockPos> cells = new ArrayList<>(1);

    private BlockPos feet;
    private int ticks;

    @Override
    public void onEnable() {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            setEnabled(false);
            return;
        }
        String problem = problem(player, level);
        if (problem != null) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(Burrow.class, NotificationMessage.Severity.WARNING, I18n.get(problem)));
            setEnabled(false);
            return;
        }

        feet = BlockPos.containing(player.getX(), player.getY(), player.getZ());
        ticks = 0;
        cells.clear();
        cells.add(feet);
        placementPreview.reset();
        blockPlacer.enable();
        AutomationRuntime.INSTANCE.submit(AutomationTask
                .builder(this, "BurrowJump", new JumpAction(JUMP_TIMEOUT_TICKS))
                .priority(ActionPriority.COMBAT)
                .build());
    }

    @Override
    public void onDisable() {
        AutomationRuntime.INSTANCE.cancelOwner(this, "burrow disabled");
        blockPlacer.disable();
        placementPreview.reset();
        cells.clear();
        feet = null;
    }

    @Override
    public void onTick() {
        if (!isEnabled() || feet == null) return;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            setEnabled(false);
            return;
        }

        if (!level.getBlockState(feet).canBeReplaced()) {
            if (autoDisable.get()) setEnabled(false);
            return;
        }
        if (++ticks > TIMEOUT_TICKS) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(Burrow.class, NotificationMessage.Severity.WARNING, I18n.get("notification.burrow.failed")));
            setEnabled(false);
            return;
        }

        // The hitbox only leaves the cell once its bottom is at the next block level.
        if (player.getBoundingBox().minY >= feet.getY() + 1.0D) {
            blockPlacer.update(cells);
        }
        blockPlacer.tick();
        if (render.get()) placementPreview.tick(level, cells, previewBlockState(), lineColor.getArgb());
    }

    /** A key into the language files when the burrow cannot start, null when it can. */
    private String problem(LocalPlayer player, ClientLevel level) {
        if (ShellBlocks.find(player, blockPriority.get()) == null) return "notification.burrow.no_blocks";
        if (!player.onGround()) return "notification.burrow.not_grounded";
        BlockPos at = BlockPos.containing(player.getX(), player.getY(), player.getZ());
        if (!level.getBlockState(at).canBeReplaced()) return "notification.burrow.already_burrowed";
        // Rising past the cell needs the cell two above the feet open as well.
        if (!level.getBlockState(at.above(2)).getCollisionShape(level, at.above(2)).isEmpty()) {
            return "notification.burrow.no_headroom";
        }
        return null;
    }

    private PlacementSlot findPlacementSlot(BlockPos ignored) {
        LocalPlayer player = mc.player;
        return player == null ? null : ShellBlocks.find(player, blockPriority.get());
    }

    private PlacementConstraints placementConstraints() {
        return new PlacementConstraints(
                range.get(), range.get(), rotation.get(), movementCorrection.get(),
                false, 1, swapBackDelay.get(), swapBackDelay.get(), true, 0);
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || !render.get() || mc.level == null || cells.isEmpty()) return;
        placementPreview.render(renderer, mc.level, List.copyOf(cells), previewBlockState(),
                fillColor.getArgb(), lineColor.getArgb(), lineWidth.get());
    }

    private BlockState previewBlockState() {
        LocalPlayer player = mc.player;
        PlacementSlot slot = player == null ? null : ShellBlocks.find(player, blockPriority.get());
        return slot != null && slot.stack().getItem() instanceof BlockItem item
                ? item.getBlock().defaultBlockState() : null;
    }
}
