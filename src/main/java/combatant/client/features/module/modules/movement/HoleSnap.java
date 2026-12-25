/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;
import combatant.client.config.SettingId;
import java.util.List;
import combatant.client.config.values.BooleanGroupValue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import combatant.client.automation.AutomationRuntime;
import combatant.client.automation.AutomationTask;
import combatant.client.automation.ActionPriority;
import combatant.client.automation.ActionResource;
import combatant.client.automation.ActionResult;
import combatant.client.automation.FailureReason;
import combatant.client.automation.actions.MoveAction;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.features.module.modules.movement.holesnap.HoleLocator;
import combatant.client.features.module.modules.movement.holesnap.HoleLocator.Cell;
import combatant.client.features.module.modules.movement.holesnap.HoleLocator.Hole;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Walks you to the nearest safe hole (bedrock or blast-proof floor and walls, three blocks of
 * headroom) and switches itself off once you stand in it. It submits a movement task that presses the
 * same keys you would, picked from your current facing, so there is no velocity change and no view
 * rotation; pressing a movement key yourself hands control back and stops it. If no hole is in range
 * it tells you and stops. The hole shape matches what HoleESP draws.
 */
@ModuleInfo(
        id = "holesnap",
        displayName = "HoleSnap",
        aliases = {"HoleWalk", "GoToHole"},
        category = ModuleCategory.MOVEMENT,
        subcategory = ModuleSubcategory.RAGE,
        description = "module.holesnap.description")
public final class HoleSnap extends Module {

    private static final BooleanGroupValue.Member TYPE_BEDROCK = BooleanGroupValue.Member.of("bedrock", true);
    private static final BooleanGroupValue.Member TYPE_BLAST_PROOF = BooleanGroupValue.Member.of("blast_proof", true);
    private static final int RESCAN_TICKS = 4;
    private static final double ARRIVE_RADIUS = 0.12;
    private static final double SPRINT_DISTANCE = 2.5;
    private static final int STALL_TICKS = 30;

    private final Minecraft mc = Minecraft.getInstance();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final HoleLocator.World world = this::cellAt;

    @SettingId("range") private final NumberValue<Integer> range = new NumberValue<Integer>("holeSnapRange", 6, 1, 12);
    @SettingId("max_drop") private final NumberValue<Integer> maxDrop = new NumberValue<Integer>("holeSnapMaxDrop", 3, 0, 8);
    @SettingId("max_rise") private final NumberValue<Integer> maxRise = new NumberValue<Integer>("holeSnapMaxRise", 1, 0, 2);
    @SettingId("types") private final BooleanGroupValue types = new BooleanGroupValue("holeSnapTypes", defaultTypes());
    @SettingId("sprint") private final BooleanValue sprint = new BooleanValue("holeSnapSprint", true);
    @SettingId("jump_obstacles") private final BooleanValue jumpObstacles = new BooleanValue("holeSnapJumpObstacles", true);
    @SettingId("timeout_ticks") private final NumberValue<Integer> timeoutTicks = new NumberValue<Integer>("holeSnapTimeoutTicks", 120, 20, 400);

    private Hole target;
    private Vec3 targetPoint;
    private AutomationTask task;
    private int ticks;
    private int rescanIn;

    @Override
    public void onEnable() {
        target = null;
        targetPoint = null;
        task = null;
        ticks = 0;
        rescanIn = 0;
    }

    @Override
    public void onDisable() {
        target = null;
        targetPoint = null;
        task = null;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        if (++ticks > timeoutTicks.get()) {
            finish("notification.holesnap.timeout", true);
            return;
        }

        if (target == null || --rescanIn <= 0) {
            target = HoleLocator.nearest(world, player.getX(), player.getY(), player.getZ(),
                    range.get(), maxDrop.get(), maxRise.get(),
                    types.get(TYPE_BEDROCK), types.get(TYPE_BLAST_PROOF));
            rescanIn = RESCAN_TICKS;
            targetPoint = target == null ? null : new Vec3(target.centerX(), player.getY(), target.centerZ());
        }
        if (target == null) {
            finish("notification.holesnap.no_hole", true);
            return;
        }
        if (task == null) startTask();

        BlockPos feet = player.blockPosition();
        if (feet.getX() == target.x() && feet.getY() == target.y() && feet.getZ() == target.z()) {
            finish("notification.holesnap.arrived", false);
        }
    }

    private void startTask() {
        MoveAction.Settings settings = new MoveAction.Settings(ARRIVE_RADIUS, sprint.get(), SPRINT_DISTANCE,
                jumpObstacles.get(), STALL_TICKS, 0.02);
        task = AutomationRuntime.INSTANCE.submit(AutomationTask
                .builder(this, "HoleSnap", new MoveAction(() -> targetPoint, settings))
                .priority(ActionPriority.UTILITY)
                .yieldToManualInput(EnumSet.of(ActionResource.MOVEMENT, ActionResource.JUMP))
                .onFinish(this::onTaskFinished)
                .build());
    }

    private void onTaskFinished(AutomationTask finished) {
        if (finished != task) return;
        task = null;
        if (!isEnabled()) return;

        ActionResult result = finished.result();
        if (result.isSuccess()) {
            finish("notification.holesnap.arrived", false);
        } else if (result.reason() == FailureReason.UNREACHABLE || result.reason() == FailureReason.TIMEOUT) {
            finish("notification.holesnap.timeout", true);
        } else {
            // The player took the keys back, or something more important claimed them: stop quietly.
            setEnabled(false);
        }
    }

    private Cell cellAt(int x, int y, int z) {
        ClientLevel level = mc.level;
        if (level == null || y < level.getMinY() || y >= level.getMaxY()) return Cell.OTHER;

        BlockState state = level.getBlockState(cursor.set(x, y, z));
        if (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty()) return Cell.AIR;

        Block block = state.getBlock();
        if (block == Blocks.BEDROCK) return Cell.BEDROCK;
        if (block == Blocks.OBSIDIAN || block == Blocks.NETHERITE_BLOCK
                || block == Blocks.CRYING_OBSIDIAN || block == Blocks.RESPAWN_ANCHOR) {
            return Cell.BLAST_PROOF;
        }
        return Cell.OTHER;
    }

    private void finish(String messageKey, boolean warn) {
        String message = I18n.get(messageKey);
        if (warn) NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(HoleSnap.class, NotificationMessage.Severity.WARNING, message));
        else NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(HoleSnap.class, NotificationMessage.Severity.INFO, message));
        setEnabled(false);
    }

    private static List<BooleanGroupValue.Member> defaultTypes() {
        return List.of(TYPE_BEDROCK, TYPE_BLAST_PROOF);
    }
}
