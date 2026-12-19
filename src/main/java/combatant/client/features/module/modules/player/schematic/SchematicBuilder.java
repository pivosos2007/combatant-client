/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player.schematic;

import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.aiming.features.processors.anglesmooth.impl.LinearAngleSmooth;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.schematic.RedstoneRules;
import combatant.client.util.schematic.Schematic;
import combatant.client.util.schematic.SchematicAttention;
import combatant.client.util.schematic.SchematicDiff;
import combatant.client.util.schematic.SchematicMaterials;
import combatant.client.util.schematic.SchematicPlacement;
import combatant.client.util.schematic.SchematicState;
import combatant.client.util.schematic.StateAdjustments;
import combatant.client.util.schematic.StateComparison;
import combatant.client.util.schematic.walk.WalkTerrain;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Places missing schematic blocks in layer order. Facing-sensitive placements are checked against both
 * the previously submitted and upcoming movement rotations.
 */
@ModuleInfo(
        id = "schematicbuilder",
        displayName = "SchematicBuilder",
        aliases = {"Printer", "LitematicaPrinter", "AutoBuild"},
        category = ModuleCategory.PLAYER, subcategory = ModuleSubcategory.AUTOMATION,
        description = "module.schematicbuilder.description", listed = false,
        requiredMods = {"litematica"})
public final class SchematicBuilder extends Module {

    private static final int ROTATION_PRIORITY = 10;
    private static final int PLAN_TIMEOUT_TICKS = 20;
    private static final int RETRY_AFTER_TICKS = 40;
    private static final int TERRAFORM_TIMEOUT_TICKS = 400;
    private static final int RECENT_PLACE_TICKS = 10;
    /** Maximum ticks to wait for precise alignment of stairs and slabs. */
    private static final int EXACT_WAIT_TICKS = 4;
    private static final int MAX_PLAN_ATTEMPTS = 12;
    private static final int MAX_SCAFFOLD_CHAIN = 6;
    private static final int RESTOCK_CLICK_WAIT_TICKS = 6;
    /** Maximum ticks the climb gate can delay a layer while movement is idle. */
    private static final int CLIMB_GATE_TICKS = 40;
    private static final int MAX_CANDIDATES = 96;
    private static final int SHORTFALL_INTERVAL = 20;
    private static final int MISSING_NOTIFY_INTERVAL = 200;
    /** Maximum ticks to seek an exact facing for orientation-sensitive blocks. */
    private static final int APPROXIMATE_PATIENCE_TICKS = 400;
    /** Maximum placement deferrals for blocks that would activate a circuit. */
    private static final int HAZARD_DEFER_LIMIT = 3;
    /** Idle ticks before advancing the working layer when no path remains. */
    private static final int GATE_STALL_TICKS = 300;
    /** Idle ticks before clearing obstructing temporary blocks. */
    private static final int HELPER_STALL_TICKS = 400;
    private static final int GATE_CHECK_INTERVAL = 20;
    /** Minimum client ticks between consecutive block interactions. */
    private static final int ADJUST_CLICK_DELAY = 2;
    private static final int ADJUST_SLACK_CLICKS = 4;
    private static final int ATTENTION_PRUNE_INTERVAL = 20;
    private static final double CAUTIOUS_RANGE = 4.0;
    private static final int CAUTIOUS_MIN_DELAY = 3;
    private static final int CAUTIOUS_MAX_JITTER = 2;
    private static final float CAUTIOUS_MAX_ROTATION_SPEED = 45.0f;

    public enum ApproximateMode {
        PLACE,
        SKIP
    }

    public enum Status {
        IDLE,
        NO_SCHEMATIC,
        WORKING,
        PAUSED,
        MISSING_MATERIALS,
        OUT_OF_REACH,
        WALKING,
        PILLARING,
        CLEARING,
        TERRAFORMING,
        RESTOCKING,
        DONE
    }

    private static final Set<String> DEFAULT_HELPER_BLOCKS =
            new LinkedHashSet<>(List.of("minecraft:cobblestone", "minecraft:dirt"));

    @SettingId private final NumberValue<Float> range = new NumberValue<Float>("range", 4.0f, 2.0f, 4.5f);
    @SettingId private final NumberValue<Integer> delay = new NumberValue<Integer>("delay", 1, 0, 20);
    @SettingId private final NumberValue<Integer> blocksPerTick = new NumberValue<Integer>("blocks_per_tick", 1, 1, 4);
    @SettingId private final BooleanValue rotate = new BooleanValue("rotate", true);
    @SettingId private final NumberValue<Float> rotationSpeedMin =
            new NumberValue<Float>("rotation_speed_min", 60.0f, 5.0f, 180.0f).visibleWhen(rotate::get);
    @SettingId private final NumberValue<Float> rotationSpeedMax =
            new NumberValue<Float>("rotation_speed_max", 120.0f, 5.0f, 180.0f).visibleWhen(rotate::get);
    @SettingId private final BooleanValue silentSwap = new BooleanValue("silent_swap", true);
    @SettingId private final BooleanValue restock = new BooleanValue("restock", true);
    @SettingId private final NumberValue<Integer> restockSlot = new NumberValue<Integer>("restock_slot", 9, 1, 9).visibleWhen(restock::get);
    @SettingId private final BooleanValue pauseWhenMissing = new BooleanValue("pause_when_missing", true);
    @SettingId private final BooleanValue indexNearbyChests = new BooleanValue("index_nearby_chests", true).visibleWhen(restock::get);
    @SettingId private final NumberValue<Integer> chestScanRange = new NumberValue<Integer>("chest_scan_range", 16, 4, 32).visibleWhen(() -> restock.get() && indexNearbyChests.get());
    @SettingId private final BooleanValue autoAdvanceLayer = new BooleanValue("auto_advance_layer", true);
    @SettingId private final BooleanValue strictLayers = new BooleanValue("strict_layers", true);
    @SettingId private final EnumValue<ApproximateMode> approximate = new EnumValue<>("approximate_states", ApproximateMode.PLACE, ApproximateMode.values());
    @SettingId private final BooleanValue stopOnDamage = new BooleanValue("stop_on_damage", false);
    @SettingId private final NumberValue<Float> pauseHealth = new NumberValue<Float>("pause_health", 6.0f, 0.0f, 20.0f);
    @SettingId private final BooleanValue autoWalk = new BooleanValue("auto_walk", true);
    @SettingId private final BooleanValue terraform = new BooleanValue("terraform", true);
    @SettingId private final BooleanValue terraformAir = new BooleanValue("terraform_air", false).visibleWhen(terraform::get);
    @SettingId private final NumberValue<Integer> stuckTimeout = new NumberValue<Integer>("stuck_timeout", 100, 40, 400).visibleWhen(autoWalk::get);
    @SettingId private final BooleanValue autoJumpPillar = new BooleanValue("auto_jump_pillar", true).visibleWhen(autoWalk::get);
    @SettingId private final BooleanValue scaffold = new BooleanValue("scaffold", true).visibleWhen(autoWalk::get);
    @SettingId private final ItemIdSetValue helperBlocks = new ItemIdSetValue("helper_blocks", DEFAULT_HELPER_BLOCKS).visibleWhen(() -> autoWalk.get() && (autoJumpPillar.get() || scaffold.get()));
    @SettingId private final BooleanValue removeHelpers = new BooleanValue("remove_helpers", true).visibleWhen(() -> autoWalk.get() && (autoJumpPillar.get() || scaffold.get()));
    @SettingId private final BooleanValue cautiousMode = new BooleanValue("cautious_mode", false);

    private final Minecraft mc = Minecraft.getInstance();
    private final SchematicState state = SchematicState.INSTANCE;
    private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
    private final NumberValue<Float> effectiveSpeedMin = new NumberValue<>("effective_speed_min", 30.0f, 1.0f, 180.0f);
    private final NumberValue<Float> effectiveSpeedMax = new NumberValue<>("effective_speed_max", 60.0f, 1.0f, 180.0f);
    private final LinearAngleSmooth smoothing =
            new LinearAngleSmooth(effectiveSpeedMin, effectiveSpeedMax, effectiveSpeedMin, effectiveSpeedMax);
    private final Map<Long, Integer> retryAfter = new HashMap<>();
    private BlockPos terraformTarget;
    private int terraformTicks;
    private final int[] candidateCells = new int[MAX_CANDIDATES];
    private final double[] candidateDistance = new double[MAX_CANDIDATES];
    private final BuildMover mover = new BuildMover(mc, new MoverHost());
    private final BuildSafety safety = new BuildSafety();
    private final ChestIndex chestIndex = new ChestIndex();

    /** The builder's container index, read by the in-world supply highlight. */
    public ChestIndex chestIndex() {
        return chestIndex;
    }

    /** First tick when the placement of an orientation-sensitive block became approximate. */
    private final Map<Long, Integer> approximateSince = new HashMap<>();
    /** Requested facing for an orientation-sensitive placement. */
    private final Map<Long, Direction> lookWanted = new HashMap<>();
    /** Positions that require matching yaw but not pitch. */
    private final Set<Long> yawOnly = new HashSet<>();
    private final Map<Long, Integer> hazardDefers = new HashMap<>();
    private final Map<Long, Integer> adjustClicks = new HashMap<>();
    private final long[] gateScratch = new long[1];
    private int lastPlaceTick;
    private boolean midBuildClear;
    /**
     * The most recent placed-block count at temporary-block cleanup; avoids repeated cleanup without
     * progress.
     */
    private int clearedAtPlaced = -1;
    private int adjusted;
    private int[] footprint;
    private boolean aimedThisTick;
    private int rotationWaitTicks;
    private int exactWaitTicks;
    private BlockPos restockChest;
    private int restockChestTicks;
    private boolean openChestPending;
    private BuildPlanner.Plan restockPlan;
    private int containerOpenTicks;
    private int containerClickCooldown;
    private final SneakPacing sneakPacing = new SneakPacing();


    private Pending pending;
    private int pendingAge;
    private int cooldown;
    private int restockClickUntil;
    private int climbGateTicks;
    private int ticks;
    private int placed;
    private int approximatePlaced;
    private float lastHealth = -1.0f;
    private ClientLevel lastLevel;
    private Status status = Status.IDLE;
    /** A sentinel far enough from current ticks for interval subtraction without overflow. */
    private static final int NEVER = Integer.MIN_VALUE / 2;
    private int lastShortfallTick = NEVER;
    private int lastMissingNotifyTick = NEVER;
    private int completedLayerNotified = -1;
    private boolean missingThisTick;

    @Override
    public void onEnable() {
        reset();
        // Configuration can enable this module without an active world; defer the warning until a player exists.
        if (mc.player != null && !state.isPlaced()) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(SchematicBuilder.class, NotificationMessage.Severity.WARNING, I18n.get("module.schematicbuilder.notify.no_placement")));
        }
    }

    @Override
    public void onDisable() {
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
        reset();
        state.setMissingMaterials(List.of());
        status = Status.IDLE;
    }

    private void reset() {
        RotationManager.INSTANCE.release(this);
        InventorySwap.INSTANCE.releaseHotbar(this);
        pending = null;
        pendingAge = 0;
        cooldown = 0;
        retryAfter.clear();
        terraformTarget = null;
        lastHealth = -1.0f;
        lastLevel = mc.level;
        completedLayerNotified = -1;
        lastShortfallTick = NEVER;
        mover.clearAll();
        footprint = null;
        rotationWaitTicks = 0;
        exactWaitTicks = 0;
        safety.reset();
        approximateSince.clear();
        lookWanted.clear();
        yawOnly.clear();
        hazardDefers.clear();
        adjustClicks.clear();
        lastPlaceTick = ticks;
        midBuildClear = false;
        clearedAtPlaced = -1;
        restockChest = null;
        restockChestTicks = 0;
        openChestPending = false;
        restockPlan = null;
        containerOpenTicks = 0;
        containerClickCooldown = 0;
        sneakPacing.reset();
    }

    public Status status() {
        return status;
    }

    public int placedCount() {
        return placed;
    }

    public int approximateCount() {
        return approximatePlaced;
    }

    public int adjustedCount() {
        return adjusted;
    }

    /** Aggregated movement and build statistics used for diagnostics. */
    public String moverSummary() {
        return String.format(java.util.Locale.ROOT,
                "routes=%d routeCells=%d walked=%.1f pillar=%d pillarJumps=%d helpersRemoved=%d aborts=%d rotWait=%d exactWait=%d "
                        + "adjusted=%d forcedBand=%d %s",
                mover.routes(), mover.routeCells(), mover.walked(), mover.pillarBlocks(), mover.pillarJumps(),
                mover.helpersRemoved(), mover.aborts(), rotationWaitTicks, exactWaitTicks, adjusted,
                safety.forcedBand(), mover);
    }

    private boolean cautiousPacing() {
        return cautiousMode.get();
    }

    private double effectiveRange() {
        double value = range.get();
        return cautiousPacing() ? Math.min(value, CAUTIOUS_RANGE) : value;
    }

    private int nextDelay() {
        int value = delay.get();
        if (!cautiousPacing()) return value;
        return Math.max(value, CAUTIOUS_MIN_DELAY) + ThreadLocalRandom.current().nextInt(CAUTIOUS_MAX_JITTER + 1);
    }

    private int effectiveBlocksPerTick() {
        return cautiousPacing() ? 1 : blocksPerTick.get();
    }

    private boolean effectiveRotate() {
        return rotate.get() || cautiousPacing();
    }

    @Override
    public void onTick() {
        LocalPlayer player = mc.player;
        if (!isEnabled() || player == null || mc.level == null) return;
        ticks++;
        if (mc.level != lastLevel) {
            reset();
            lastLevel = mc.level;
        }
        if (stopOnDamage.get() && lastHealth >= 0.0f && player.getHealth() < lastHealth - 0.01f) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(SchematicBuilder.class, NotificationMessage.Severity.WARNING, I18n.get("module.schematicbuilder.notify.damaged")));
            setEnabled(false);
            return;
        }
        lastHealth = player.getHealth();
        mover.trackDistance(player);
        state.tickDiff(mc, 256, 256);
        retryAfter.values().removeIf(until -> until <= ticks);
        if (ticks - lastShortfallTick >= SHORTFALL_INTERVAL) {
            lastShortfallTick = ticks;
            updateShortfall(player);
        }
        if (ticks % GATE_CHECK_INTERVAL == 0) checkGateStall(player);
        if (ticks % ATTENTION_PRUNE_INTERVAL == 0) pruneAttention();
        if (player.containerMenu != player.inventoryMenu && mc.hitResult instanceof BlockHitResult bhr
                && SupplyPoint.isContainer(mc.level, bhr.getBlockPos())) {
            chestIndex.recordOpenContainer(mc.level, player, bhr.getBlockPos());
        }
    }

    /** Advance a blocked layer after prolonged inactivity when its remaining cells cannot be reached. */
    private void checkGateStall(LocalPlayer player) {
        SchematicDiff diff = state.currentDiff();
        if (diff == null || !safety.gated(diff) || ticks - lastPlaceTick < GATE_STALL_TICKS) return;
        // Movement toward pending cells extends the inactivity threshold for advancing the layer.
        if (pending != null || autoWalk.get() && mover.mode() != BuildMover.Mode.IDLE) return;
        if (ticks - lastPlaceTick < GATE_STALL_TICKS * 4 && walkTargets(player, gateScratch) > 0) return;
        int band = safety.openBand(diff);
        flagOpenCells(diff, band);
        safety.force(band + 1);
        lastPlaceTick = ticks;
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(SchematicBuilder.class, NotificationMessage.Severity.WARNING, I18n.get("module.schematicbuilder.notify.power_early")));
    }

    private void flagOpenCells(SchematicDiff diff, int band) {
        int flagged = 0;
        for (int cell = 0, count = diff.cellCount(); cell < count && flagged < 32; cell++) {
            if (!BuildSafety.open(diff.status(cell)) || diff.order().cellBand(cell) != band) continue;
            state.flag(diff.worldPos(cell, scratch), diff.expectedState(cell), SchematicAttention.Reason.BEFORE_POWER);
            flagged++;
        }
    }

    private void pruneAttention() {
        if (state.attentionCount() == 0 || mc.level == null) return;
        for (SchematicAttention.Entry entry : state.attention()) {
            if (entry.pos() == null || !mc.level.hasChunkAt(entry.pos())) continue;
            if (StateComparison.matches(mc.level.getBlockState(entry.pos()), entry.state())) state.unflag(entry.pos());
        }
    }

    @EventHandler(priority = -15)
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (!isEnabled()) return;
        if (event.getType() == RotationUpdateEvent.Type.PRE) {
            pre();
        } else if (event.getType() == RotationUpdateEvent.Type.POST) {
            post();
        }
    }

    private boolean canWork(LocalPlayer player) {
        if (player == null || mc.level == null || mc.gameMode == null) return false;
        if (!state.isPlaced()) {
            status = Status.NO_SCHEMATIC;
            return false;
        }
        if (ClientScreen.current() != null || player.isUsingItem() || player.containerMenu != player.inventoryMenu
                || pauseHealth.get() > 0.0f && player.getHealth() <= pauseHealth.get()) {
            status = Status.PAUSED;
            return false;
        }
        return true;
    }

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        LocalPlayer player = mc.player;
        if (!isEnabled() || player == null) return;
        if (autoWalk.get()) mover.applyInput(event, player);
        // Suppress sprint while opening or using a container.
        if (player.containerMenu != player.inventoryMenu || openChestPending || restockChest != null) {
            event.setSprint(false);
            if (player.isSprinting()) player.setSprinting(false);
        }
        Pending work = pending;
        if (openChestPending || restockChest != null) {
            event.setSneak(sneakPacing.apply(false, ticks));
            return;
        }
        // Sneak when placing against interactive supports; release sneak before state-changing clicks.
        if (work != null && work.kind == Kind.PLACE && work.plan.sneak()) {
            event.setSneak(sneakPacing.apply(true, ticks));
        } else if (work != null && work.kind == Kind.ADJUST || sneakPacing.holding()) {
            event.setSneak(sneakPacing.apply(false, ticks));
        }
    }

    private void pre() {
        LocalPlayer player = mc.player;
        aimedThisTick = false;
        openChestPending = false;
        if (player.containerMenu == player.inventoryMenu) {
            containerOpenTicks = 0;
            containerClickCooldown = 0;
        }
        if (restockChest != null && player.containerMenu != player.inventoryMenu) {
            tickOpenRestockChest(player);
            return;
        }
        if (!canWork(player)) {
            pending = null;
            mover.pause();
            RotationManager.INSTANCE.release(this);
            return;
        }
        if (cooldown > 0) cooldown--;
        if (pending != null && (++pendingAge > PLAN_TIMEOUT_TICKS || !stillValid(player, pending))) {
            if (pendingAge > PLAN_TIMEOUT_TICKS && pending.kind != Kind.HELPER && pending.kind != Kind.SCAFFOLD) {
                retryAfter.put(pending.plan.target().asLong(), ticks + RETRY_AFTER_TICKS);
            }
            pending = null;
        }
        // A pillar support placement retains rotation ownership during the jump.
        if (pending == null && !(autoWalk.get() && mover.midPillarJump())) {
            pending = chooseAdjustment(player);
            if (pending == null && terraform.get() && terraform(player)) {
                status = Status.TERRAFORMING;
                return;
            }
            if (pending == null) {
                mover.stopMiningCell();
                terraformTarget = null;
                pending = choose(player);
                if (pending == null && status == Status.DONE && terraform.get() && terraformRemaining()) {
                    status = Status.OUT_OF_REACH;
                }
            }
            pendingAge = 0;
        }
        if (pending == null && autoWalk.get() && mover.midPillarJump()) status = Status.OUT_OF_REACH;
        // Treat missing inventory stock as a restock condition when there are no reachable candidates.
        if (pending == null && status == Status.OUT_OF_REACH && restock.get() && !state.missingMaterials().isEmpty()
                && walkTargets(player, gateScratch) == 0) {
            status = Status.MISSING_MATERIALS;
        }
        if (pending == null && status == Status.MISSING_MATERIALS && restock.get()
                && (indexNearbyChests.get() || SupplyPoint.INSTANCE.pos() != null)) {
            if (planChestRestock(player)) return;
        } else {
            restockChest = null;
            restockChestTicks = 0;
        }
        if (pending == null && autoWalk.get()) {
            pending = move(player);
            pendingAge = 0;
        } else if (pending != null && autoWalk.get()) {
            mover.holdForClick();
        }
        if (pending == null) {
            if (!aimedThisTick) RotationManager.INSTANCE.release(this);
            return;
        }
        status = pending.kind == Kind.HELPER ? Status.PILLARING : Status.WORKING;
        if (effectiveRotate() || pending.kind == Kind.HELPER || pending.kind == Kind.SCAFFOLD) {
            requestRotation(pending.plan.rotation());
        }
    }

    private Pending move(LocalPlayer player) {
        if (status == Status.DONE) {
            if (removeHelpers.get() && mover.hasHelpers() && mover.tickClear(player, effectiveRange())) {
                status = Status.CLEARING;
            } else {
                mover.pause();
            }
            return null;
        }
        if (status == Status.RESTOCKING && restockChest != null) {
            BuildMover.HelperClick click = mover.tickBuild(player);
            if (click == null) return null;
            ItemStack stack = player.getInventory().getItem(click.hotbarSlot());
            return new Pending(click.plan(), click.expected(), stack.getItem(), click.hotbarSlot(), Kind.HELPER);
        }
        if (status != Status.OUT_OF_REACH) {
            mover.pause();
            return null;
        }
        if (midBuildClear || helperStall()) {
            // Clear temporary blocks when they obstruct all remaining placement faces.
            midBuildClear = true;
            if (mover.tickClear(player, effectiveRange())) {
                status = Status.CLEARING;
                return null;
            }
            midBuildClear = false;
            clearedAtPlaced = placed;
            lastPlaceTick = ticks;
        }
        BuildMover.HelperClick click = mover.tickBuild(player);
        status = switch (mover.mode()) {
            case WALKING -> Status.WALKING;
            case PILLARING -> Status.PILLARING;
            default -> Status.OUT_OF_REACH;
        };
        if (click == null) return null;
        ItemStack stack = player.getInventory().getItem(click.hotbarSlot());
        return new Pending(click.plan(), click.expected(), stack.getItem(), click.hotbarSlot(), Kind.HELPER);
    }

    private boolean helperStall() {
        return removeHelpers.get() && mover.hasHelpers() && !mover.midPillarJump()
                && ticks - lastPlaceTick >= HELPER_STALL_TICKS && placed != clearedAtPlaced;
    }

    private void requestRotation(Rotation rotation) {
        float min = rotationSpeedMin.get();
        float max = Math.max(min, rotationSpeedMax.get());
        if (cautiousPacing()) {
            min = Math.min(min, CAUTIOUS_MAX_ROTATION_SPEED);
            max = Math.min(max, CAUTIOUS_MAX_ROTATION_SPEED);
        }
        effectiveSpeedMin.set(min);
        effectiveSpeedMax.set(max);
        RotationTarget target = new RotationTarget(rotation, null, List.of(smoothing), 2, 1.0f, true,
                MovementCorrection.SILENT, null);
        RotationManager.INSTANCE.setRotationTarget(target, ROTATION_PRIORITY, this);
    }

    private void post() {
        LocalPlayer player = mc.player;
        if (openChestPending && restockChest != null && restockPlan != null && canWork(player)) {
            openChestPending = false;
            BuildPlanner.Plan click = restockPlan;
            if (!player.isShiftKeyDown() && click.target().equals(restockChest)) {
                Rotation current = effectiveRotate() ? RotationManager.INSTANCE.getCurrentRotation() : null;
                BlockHitResult hit = effectiveRotate()
                        ? BuildPlanner.trace(player, current, player.blockInteractionRange() + 0.5)
                        : new BlockHitResult(click.hit(), click.face(), click.support(), false);
                if (BuildPlanner.matches(hit, click)
                        && BuildPlanner.legalClick(player, current, click.support(), click.face(), hit.getLocation())) {
                    InteractionResult res = useWithRotation(player, new BlockHitResult(hit.getLocation(), click.face(),
                            click.support(), false), RotationManager.INSTANCE.getServerRotation());
                    if (res != null && res.consumesAction()) {
                        player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getInteractAnimation(), false);
                    }
                }
            }
            cooldown = Math.max(cooldown, 4);
            return;
        }
        if (pending == null || cooldown > 0 || !canWork(player)) return;
        int budget = effectiveRotate() ? 1 : effectiveBlocksPerTick();
        for (int i = 0; i < budget && pending != null && cooldown <= 0; i++) {
            if (pending.kind == Kind.ADJUST) {
                tryAdjust(player, pending);
                return;
            }
            if (!tryPlace(player, pending)) return;
            pending = effectiveRotate() || i + 1 >= budget ? null : choose(player);
        }
    }

    private boolean tryPlace(LocalPlayer player, Pending work) {
        BuildPlanner.Plan plan = work.plan;
        // Placement prediction uses crouched eye height when sneak is sent with movement input.
        if (player.isUsingItem() || player.containerMenu != player.inventoryMenu) return false;
        if (plan.sneak() && !(player.isShiftKeyDown() && player.isCrouching())) {
            rotationWaitTicks++;
            return false;
        }
        BlockHitResult hit;
        Rotation facingRotation;
        if (effectiveRotate()) {
            Rotation current = RotationManager.INSTANCE.getCurrentRotation();
            Rotation server = RotationManager.INSTANCE.getServerRotation();
            double reach = effectiveRange() + 0.5;
            hit = BuildPlanner.trace(player, current, reach);
            if (!BuildPlanner.matches(hit, plan)) {
                rotationWaitTicks++;
                return false;
            }
            facingRotation = server;
            // Check the previously submitted rotation for blocks whose placement state depends on facing.
            if (!BuildPlanner.matches(BuildPlanner.trace(player, server, reach), plan)
                    && !facingIndependent(player, work, plan, hit, server, current)) {
                rotationWaitTicks++;
                return false;
            }
        } else {
            hit = new BlockHitResult(plan.hit(), plan.face(), plan.support(), false);
            facingRotation = null;
        }
        if (!BuildPlanner.legalClick(player, effectiveRotate() ? RotationManager.INSTANCE.getCurrentRotation() : null,
                plan.support(), plan.face(), hit.getLocation())) {
            rotationWaitTicks++;
            return false;
        }

        ItemStack stack = player.getInventory().getItem(work.hotbarSlot);
        if (stack.isEmpty() || stack.getItem() != work.item) {
            pending = null;
            return false;
        }
        BlockState predicted = BuildPlanner.simulate(player, mc.level, stack, plan.target(), plan.support(),
                plan.face(), hit.getLocation(), facingRotation);
        if (predicted == null || predicted.getBlock() != work.expected.getBlock()) return false;
        if (work.kind == Kind.HELPER || work.kind == Kind.SCAFFOLD) return placeHelper(player, work, hit);
        boolean exact = BuildPlanner.exact(predicted, work.expected);
        // Facing-sensitive blocks wait longer for rotation alignment than stairs and slabs.
        boolean lookSensitive = RedstoneRules.lookDecides(work.expected);
        if (exact && lookSensitive && facingRotation != null) {
            exact = robustFacing(player, stack, plan, hit, facingRotation, work.expected);
        }
        if (!exact && plan.exact() && (pendingAge < EXACT_WAIT_TICKS || lookSensitive)) {
            exactWaitTicks++;
            return false;
        }
        if (!exact && approximate.get() == ApproximateMode.SKIP) {
            retryAfter.put(plan.target().asLong(), ticks + RETRY_AFTER_TICKS);
            pending = null;
            return false;
        }

        if (!selectSlot(work.hotbarSlot)) return false;
        InteractionResult result = useWithRotation(player, new BlockHitResult(hit.getLocation(), plan.face(),
                plan.support(), false), facingRotation);
        if (result != null && result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getInteractAnimation(), false);
            placed++;
            lastPlaceTick = ticks;
            midBuildClear = false;
            if (!exact) {
                approximatePlaced++;
                state.flag(plan.target(), work.expected, SchematicAttention.Reason.APPROXIMATE);
            }
            approximateSince.remove(plan.target().asLong());
            lookWanted.remove(plan.target().asLong());
            yawOnly.remove(plan.target().asLong());
            mover.onPlaced();
        }
        retryAfter.put(plan.target().asLong(), ticks + RECENT_PLACE_TICKS);
        cooldown = nextDelay();
        return true;
    }

    /** Predict the placed state using the rotation selected for the outgoing movement packet. */
    private InteractionResult useWithRotation(LocalPlayer player, BlockHitResult hit, Rotation rotation) {
        if (rotation == null) return mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        try {
            player.setYRot(rotation.yaw());
            player.setXRot(rotation.pitch());
            return mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        } finally {
            player.setYRot(yaw);
            player.setXRot(pitch);
        }
    }

    /**
     * For orientation-sensitive blocks, compare both server-known and outgoing rotations near axis
     * boundaries.
     */
    private boolean robustFacing(LocalPlayer player, ItemStack stack, BuildPlanner.Plan plan, BlockHitResult hit,
                                 Rotation server, BlockState expected) {
        Rotation current = RotationManager.INSTANCE.getCurrentRotation();
        Rotation[] checks = {
                current,
                new Rotation(server.yaw() + BuildPlanner.LOOK_MARGIN, server.pitch()),
                new Rotation(server.yaw() - BuildPlanner.LOOK_MARGIN, server.pitch()),
                new Rotation(server.yaw(), Math.min(90.0f, server.pitch() + BuildPlanner.LOOK_MARGIN)),
                new Rotation(server.yaw(), Math.max(-90.0f, server.pitch() - BuildPlanner.LOOK_MARGIN))
        };
        for (Rotation rotation : checks) {
            if (rotation == null) return false;
            BlockState result = BuildPlanner.simulate(player, mc.level, stack, plan.target(), plan.support(),
                    plan.face(), hit.getLocation(), rotation);
            if (result == null || !BuildPlanner.exact(result, expected)) return false;
        }
        return true;
    }

    private boolean facingIndependent(LocalPlayer player, Pending work, BuildPlanner.Plan plan, BlockHitResult hit,
                                      Rotation server, Rotation current) {
        ItemStack stack = player.getInventory().getItem(work.hotbarSlot);
        BlockState withServer = BuildPlanner.simulate(player, mc.level, stack, plan.target(), plan.support(),
                plan.face(), hit.getLocation(), server);
        BlockState withCurrent = BuildPlanner.simulate(player, mc.level, stack, plan.target(), plan.support(),
                plan.face(), hit.getLocation(), current);
        return withServer != null && withServer == withCurrent;
    }

    /** A mid-jump support block is tracked for cleanup without the normal facing constraints. */
    private boolean placeHelper(LocalPlayer player, Pending work, BlockHitResult hit) {
        BuildPlanner.Plan plan = work.plan;
        if (!selectSlot(work.hotbarSlot)) return false;
        InteractionResult result = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(hit.getLocation(), plan.face(), plan.support(), false));
        if (result != null && result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getInteractAnimation(), false);
            mover.onHelperPlaced(plan.target(), work.expected.getBlock());
        }
        cooldown = nextDelay();
        return true;
    }

    /** Returns {@code false} while inventory slot changes are blocked by the movement gate. */
    private boolean selectSlot(int hotbarSlot) {
        if (silentSwap.get()) {
            return InventorySwap.INSTANCE.leaseHotbar(this, hotbarSlot, 2);
        }
        return InventorySwap.INSTANCE.selectHotbar(hotbarSlot);
    }

    private boolean stillValid(LocalPlayer player, Pending work) {
        if (work.kind == Kind.ADJUST) {
            BlockState current = mc.level.getBlockState(work.plan.target());
            double reach = effectiveRange();
            return StateAdjustments.clicksNeeded(current, work.expected) > 0
                    && player.getEyePosition().distanceToSqr(work.plan.hit()) <= reach * reach;
        }
        if (work.kind == Kind.HELPER && player.getY() < work.plan.target().getY() + 1.0) return false;
        BlockState current = mc.level.getBlockState(work.plan.target());
        if (!current.canBeReplaced()) return false;
        if (mc.level.getBlockState(work.plan.support()).canBeReplaced()) return false;
        ItemStack stack = player.getInventory().getItem(work.hotbarSlot);
        if (stack.isEmpty() || stack.getItem() != work.item) return false;
        double reach = effectiveRange();
        return player.getEyePosition().distanceToSqr(work.plan.hit()) <= reach * reach;
    }

    private Pending choose(LocalPlayer player) {
        SchematicDiff diff = state.diff(mc.level);
        if (diff == null) {
            status = Status.IDLE;
            return null;
        }
        int openBand = safety.openBand(diff);
        int layer = workingLayer(diff, openBand);
        if (layer < 0) return null;
        int high = strictLayers.get() ? layer : Math.max(layer, state.visibleHigh());

        int count = collectCandidates(player, diff, layer, high, openBand);
        if (count == 0) {
            status = missingThisTick ? Status.MISSING_MATERIALS : Status.OUT_OF_REACH;
            return null;
        }
        if (missingThisTick && pauseWhenMissing.get()) {
            status = Status.MISSING_MATERIALS;
            notifyMissing();
            return null;
        }
        sortCandidates(count);
        double reach = effectiveRange();
        boolean aim = effectiveRotate();
        int attempts = 0;
        for (int i = 0; i < count && attempts < MAX_PLAN_ATTEMPTS; i++) {
            int cell = candidateCells[i];
            BlockState expected = diff.expectedState(cell);
            Item item = SchematicMaterials.itemFor(expected);
            int hotbar = hotbarSlotFor(player, item);
            BlockPos target = diff.worldPos(cell, scratch).immutable();
            // Exclude unsupported floating cells from the placement-attempt budget.
            if (!BuildPlanner.hasSupport(mc.level, target)) continue;
            attempts++;
            // Choose a reachable placement before changing inventory slots to prevent repeated restock swaps.
            ItemStack stack = hotbar >= 0 ? player.getInventory().getItem(hotbar) : new ItemStack(item);
            BuildPlanner.Plan plan = BuildPlanner.plan(player, mc.level, target, expected, stack, reach, aim);
            if (plan == null || !acceptPlan(diff, plan, expected)) continue;
            if (hotbar < 0) {
                if (restock.get() && restockFromInventory(player, item)) {
                    status = Status.WORKING;
                    return null;
                }
                continue;
            }
            return new Pending(plan, expected, item, hotbar, Kind.PLACE);
        }
        return scaffold(player, diff, count);
    }

    /**
     * When no floating cell has support, place a temporary support in schematic air and track it for
     * cleanup.
     */
    private Pending scaffold(LocalPlayer player, SchematicDiff diff, int count) {
        status = Status.OUT_OF_REACH;
        if (!scaffold.get() || !autoWalk.get() || missingThisTick || count == 0) return null;
        int slot = mover.helperSlot(player);
        if (slot < 0) return null;
        ItemStack stack = player.getInventory().getItem(slot);
        if (!(stack.getItem() instanceof BlockItem blockItem)) return null;
        BlockState helper = blockItem.getBlock().defaultBlockState();
        Vec3 eyes = player.getEyePosition();
        AABB body = player.getBoundingBox();
        List<BlockPos> floating = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            BlockPos target = diff.worldPos(candidateCells[i], scratch).immutable();
            if (!BuildPlanner.hasSupport(mc.level, target)) floating.add(target);
        }
        floating.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY)
                .thenComparingDouble(pos -> eyes.distanceToSqr(Vec3.atCenterOf(pos))));
        double reach = effectiveRange();
        boolean aim = effectiveRotate();
        int attempts = 0;
        for (BlockPos target : floating) {
            List<BlockPos> roots = BuildPlanner.scaffoldRoots(mc.level, target,
                    pos -> schematicAir(pos) && !body.intersects(new AABB(pos)), MAX_SCAFFOLD_CHAIN);
            for (BlockPos root : roots) {
                if (attempts++ >= MAX_PLAN_ATTEMPTS) return null;
                BuildPlanner.Plan plan = BuildPlanner.plan(player, mc.level, root, helper, stack, reach, aim);
                if (plan == null || plan.sneak()) continue;
                return new Pending(plan, helper, stack.getItem(), slot, Kind.SCAFFOLD);
            }
        }
        return null;
    }

    /** Treats positions outside the schematic footprint as empty, as well as explicit schematic air. */
    private boolean schematicAir(BlockPos pos) {
        Schematic schematic = state.schematic();
        SchematicPlacement placement = state.placement();
        if (schematic == null || placement == null) return true;
        int x = placement.localX(pos.getX(), pos.getZ());
        int y = placement.localY(pos.getY());
        int z = placement.localZ(pos.getX(), pos.getZ());
        return !schematic.contains(x, y, z) || schematic.paletteIndexAt(schematic.index(x, y, z)) == 0;
    }

    /**
     * Defers orientation-sensitive placements while a better facing is reachable and delays circuit
     * activation.
     */
    private boolean acceptPlan(SchematicDiff diff, BuildPlanner.Plan plan, BlockState expected) {
        BlockPos target = plan.target();
        long key = target.asLong();
        if (!plan.exact()) {
            Direction look = RedstoneRules.requiredLook(expected);
            Direction yaw = RedstoneRules.requiredYaw(expected);
            int since = approximateSince.computeIfAbsent(key, ignored -> ticks);
            if ((look != null || yaw != null) && autoWalk.get() && ticks - since < APPROXIMATE_PATIENCE_TICKS) {
                lookWanted.put(key, look != null ? look : yaw);
                if (look == null) yawOnly.add(key);
                return false;
            }
            lookWanted.remove(key);
            yawOnly.remove(key);
            if (approximate.get() == ApproximateMode.SKIP) {
                state.flag(target, expected, SchematicAttention.Reason.APPROXIMATE);
                retryAfter.put(key, ticks + RETRY_AFTER_TICKS);
                return false;
            }
        }
        BuildSafety.Hazard hazard = safety.hazard(mc.level, diff, target, expected);
        if (hazard == BuildSafety.Hazard.NONE) return true;
        int defers = hazardDefers.merge(key, 1, Integer::sum);
        if (hazard == BuildSafety.Hazard.NEVER || defers <= HAZARD_DEFER_LIMIT) {
            if (hazard == BuildSafety.Hazard.NEVER) state.flag(target, expected, SchematicAttention.Reason.TNT_POWERED);
            retryAfter.put(key, ticks + RETRY_AFTER_TICKS);
            return false;
        }
        state.flag(target, expected, SchematicAttention.Reason.WOULD_TRIGGER);
        return true;
    }

    /**
     * Apply pending state changes before placing new blocks; defer circuit activation until other cells
     * are complete.
     */
    private Pending chooseAdjustment(LocalPlayer player) {
        SchematicDiff diff = state.diff(mc.level);
        if (diff == null) return null;
        int high = strictLayers.get() ? state.layer() : Math.max(state.layer(), state.visibleHigh());
        double reach = effectiveRange();
        Vec3 eyes = player.getEyePosition();
        double prefilter = (reach + 0.87) * (reach + 0.87);
        boolean allPlaced = diff.openTotal() == 0 || ticks % GATE_CHECK_INTERVAL == 0 && nothingElseToPlace(diff);
        for (int y = 0; y <= high && y < state.layerCount(); y++) {
            if (diff.wrong(y) == 0) continue;
            for (int cell = diff.layerStart(y), end = diff.layerEnd(y); cell < end; cell++) {
                if (diff.status(cell) != SchematicDiff.WRONG) continue;
                diff.worldPos(cell, scratch);
                if (Vec3.atCenterOf(scratch).distanceToSqr(eyes) > prefilter || retryAfter.containsKey(scratch.asLong())) continue;
                Pending work = adjustment(player, diff, cell, allPlaced, reach);
                if (work != null) return work;
            }
        }
        return null;
    }

    private Pending adjustment(LocalPlayer player, SchematicDiff diff, int cell, boolean allPlaced, double reach) {
        BlockState expected = diff.expectedState(cell);
        if (StateAdjustments.clickedElsewhere(expected)) return null;
        BlockState actual = mc.level.getBlockState(scratch);
        int clicks = StateAdjustments.clicksNeeded(actual, expected);
        if (clicks == StateAdjustments.IMPOSSIBLE) {
            if (actual.getBlock() == expected.getBlock() && !state.flagged(scratch)) {
                state.flag(scratch, expected, SchematicAttention.Reason.WRONG_STATE);
            }
            return null;
        }
        if (clicks == 0 || StateAdjustments.activates(expected) && !allPlaced) return null;
        long key = scratch.asLong();
        int spent = adjustClicks.getOrDefault(key, 0);
        if (spent >= StateAdjustments.MAX_CLICKS + ADJUST_SLACK_CLICKS) {
            state.flag(scratch, expected, SchematicAttention.Reason.ADJUST_FAILED);
            retryAfter.put(key, ticks + RETRY_AFTER_TICKS * 10);
            return null;
        }
        BuildPlanner.Plan plan = BuildPlanner.planClick(player, mc.level, scratch.immutable(), reach);
        if (plan == null) return null;
        return new Pending(plan, expected, null, -1, Kind.ADJUST);
    }

    private void tryAdjust(LocalPlayer player, Pending work) {
        BuildPlanner.Plan plan = work.plan;
        if (player.isUsingItem() || player.containerMenu != player.inventoryMenu) return;
        if (player.isShiftKeyDown()) {
            rotationWaitTicks++;
            return;
        }
        BlockHitResult hit;
        if (effectiveRotate()) {
            hit = BuildPlanner.trace(player, RotationManager.INSTANCE.getCurrentRotation(), effectiveRange() + 0.5);
            if (hit == null || !hit.getBlockPos().equals(plan.target())) {
                rotationWaitTicks++;
                return;
            }
        } else {
            hit = new BlockHitResult(plan.hit(), plan.face(), plan.target(), false);
        }
        if (!BuildPlanner.legalClick(player, effectiveRotate() ? RotationManager.INSTANCE.getCurrentRotation() : null,
                plan.target(), hit.getDirection(), hit.getLocation())) {
            rotationWaitTicks++;
            return;
        }
        InteractionResult result = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        if (result != null && result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getInteractAnimation(), false);
            adjusted++;
            lastPlaceTick = ticks;
        }
        adjustClicks.merge(plan.target().asLong(), 1, Integer::sum);
        cooldown = Math.max(nextDelay(), ADJUST_CLICK_DELAY);
        pending = null;
    }

    /** Returns the current build layer, or {@code -1} after all layers are complete. */
    private int workingLayer(SchematicDiff diff, int openBand) {
        int layer = state.layer();
        int top = state.layerCount() - 1;
        // Do not advance past a layer whose incorrect blocks may still be removed by terraforming.
        while (safety.layerSettled(mc.level, diff, layer, openBand) && !(terraform.get() && terraformRemaining())) {
            if (layer >= top) {
                // Revisit deferred powered and suspended cells from earlier layers.
                if (BuildSafety.backlogOpen(diff, top + 1)) return top;
                status = Status.DONE;
                if (completedLayerNotified != Integer.MAX_VALUE) {
                    completedLayerNotified = Integer.MAX_VALUE;
                    NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(SchematicBuilder.class, NotificationMessage.Severity.SUCCESS, I18n.get("module.schematicbuilder.notify.done")));
                    flagUnadjusted(diff);
                }
                return -1;
            }
            if (!autoAdvanceLayer.get()) {
                status = Status.DONE;
                if (completedLayerNotified != layer) {
                    completedLayerNotified = layer;
                    NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(SchematicBuilder.class, NotificationMessage.Severity.INFO, I18n.get("module.schematicbuilder.notify.layer_done", layer + 1)));
                }
                return -1;
            }
            layer++;
            state.setLayer(layer);
        }
        return layer;
    }

    /** Climb before closing off movement with a new layer of solid blocks. */
    private static boolean hasOpenSupport(SchematicDiff diff, int y) {
        for (int cell = diff.layerStart(y), end = diff.layerEnd(y); cell < end; cell++) {
            if (BuildSafety.open(diff.status(cell)) && diff.order().order(cell) < RedstoneRules.ATTACHED) return true;
        }
        return false;
    }

    private boolean nothingElseToPlace(SchematicDiff diff) {
        if (diff.openTotal() == 0) return true;
        for (int cell = 0, count = diff.cellCount(); cell < count; cell++) {
            if (BuildSafety.open(diff.status(cell)) && !state.flagged(diff.worldPos(cell, scratch))) return false;
        }
        return true;
    }

    private void flagUnadjusted(SchematicDiff diff) {
        for (int cell = 0, count = diff.cellCount(); cell < count; cell++) {
            if (diff.status(cell) != SchematicDiff.WRONG) continue;
            BlockState expected = diff.expectedState(cell);
            if (StateAdjustments.clickedElsewhere(expected)) continue;
            diff.worldPos(cell, scratch);
            if (StateAdjustments.clicksNeeded(mc.level.getBlockState(scratch), expected) > 0) {
                state.flag(scratch, expected, SchematicAttention.Reason.ADJUST_FAILED);
            }
        }
    }

    private int collectCandidates(LocalPlayer player, SchematicDiff diff, int low, int high, int openBand) {
        missingThisTick = false;
        if (autoWalk.get() && player.onGround() && hasOpenSupport(diff, low)
                && mover.climbBeforePlacing(player, state.placement().worldY(low))) {
            if (mover.mode() == BuildMover.Mode.IDLE && !mover.planning()) {
                if (++climbGateTicks >= CLIMB_GATE_TICKS) {
                    mover.allowBuildFromBelow(state.placement().worldY(low));
                    climbGateTicks = 0;
                }
            } else {
                climbGateTicks = 0;
            }
            return 0;
        }
        climbGateTicks = 0;
        Vec3 eyes = player.getEyePosition();
        Rotation facing = RotationManager.INSTANCE.getCurrentRotation();
        if (facing == null) facing = new Rotation(player.getYRot(), player.getXRot());
        // A reachable face may lie within half a block diagonal beyond a cell centre.
        double reach = effectiveRange() + 0.87;
        double reachSq = reach * reach;
        int count = 0;
        // Lower layers retain deferred powered and suspended placements.
        for (int y = 0; y <= high; y++) {
            if (y < low && BuildSafety.openCount(diff, y) == 0) continue;
            for (int cell = diff.layerStart(y), end = diff.layerEnd(y); cell < end; cell++) {
                byte status = diff.status(cell);
                if (status == SchematicDiff.CORRECT || status == SchematicDiff.WRONG) continue;
                if (y < low && !BuildSafety.deferrable(diff, cell)) continue;
                diff.worldPos(cell, scratch);
                double dx = scratch.getX() + 0.5 - eyes.x, dy = scratch.getY() + 0.5 - eyes.y, dz = scratch.getZ() + 0.5 - eyes.z;
                double distSq = dx * dx + dy * dy + dz * dz;
                if (distSq > reachSq || retryAfter.containsKey(scratch.asLong())) continue;
                if (diff.refresh(mc.level, cell) != SchematicDiff.MISSING) continue;
                if (!safety.eligible(mc.level, diff, cell, openBand)) continue;
                diff.worldPos(cell, scratch);
                BlockState expected = diff.expectedState(cell);
                Item item = SchematicMaterials.itemFor(expected);
                if (item == Items.AIR || SchematicMaterials.itemsPerCell(expected) == 0) continue;
                if (SchematicMaterials.countInInventory(player, item) == 0) {
                    missingThisTick = true;
                    continue;
                }
                if (count < MAX_CANDIDATES) {
                    candidateCells[count] = cell;
                    double distance = Math.sqrt(distSq);
                    double turn = facing.angleTo(Rotation.lookingAt(Vec3.atCenterOf(scratch), eyes));
                    candidateDistance[count] = BuildSafety.major(diff.order().order(cell), y) * 1000.0
                            + Math.floor(reach - distance) * 10.0 + Math.min(turn, 180.0) / 18.01;
                    count++;
                }
            }
        }
        return count;
    }

    private void sortCandidates(int count) {
        for (int i = 1; i < count; i++) {
            int cell = candidateCells[i];
            double distance = candidateDistance[i];
            int j = i - 1;
            while (j >= 0 && candidateDistance[j] > distance) {
                candidateCells[j + 1] = candidateCells[j];
                candidateDistance[j + 1] = candidateDistance[j];
                j--;
            }
            candidateCells[j + 1] = cell;
            candidateDistance[j + 1] = distance;
        }
    }

    private static int hotbarSlotFor(LocalPlayer player, Item item) {
        Inventory inventory = player.getInventory();
        int selected = inventory.getSelectedSlot();
        if (inventory.getItem(selected).getItem() == item) return selected;
        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i).getItem() == item) return i;
        }
        return -1;
    }

    /** Restock by moving a stack from the main inventory; placement continues on a subsequent tick. */
    private boolean restockFromInventory(LocalPlayer player, Item item) {
        if (player.containerMenu != player.inventoryMenu) return false;
        // Wait for a previously requested movement lock before issuing the queued click.
        if (ticks < restockClickUntil) return true;
        Inventory inventory = player.getInventory();
        for (int i = 9; i < Inventory.INVENTORY_SIZE; i++) {
            if (inventory.getItem(i).getItem() != item) continue;
            int hotbar = restockSlot.get() - 1;
            int screenSlot = InventorySwap.mapInventoryToScreenSlot(i);
            // Container clicks require released movement input and sprint.
            boolean queued = InventorySwap.INSTANCE.command(this, InventoryActionKind.INVENTORY_CLICK,
                    () -> InventorySwap.INSTANCE.clickSwap(screenSlot, hotbar));
            if (!queued) return false;
            restockClickUntil = ticks + RESTOCK_CLICK_WAIT_TICKS;
            cooldown = Math.max(cooldown, 2);
            return true;
        }
        return false;
    }

    private void updateShortfall(LocalPlayer player) {
        SchematicDiff diff = state.currentDiff();
        Schematic schematic = state.schematic();
        if (diff == null || schematic == null) {
            state.setMissingMaterials(List.of());
            return;
        }
        int layer = state.layer();
        int high = strictLayers.get() ? layer : Math.max(layer, state.visibleHigh());
        Map<Item, int[]> needed = new IdentityHashMap<>();
        for (int y = layer; y <= high; y++) {
            for (int cell = diff.layerStart(y), end = diff.layerEnd(y); cell < end; cell++) {
                byte status = diff.status(cell);
                if (status == SchematicDiff.CORRECT || status == SchematicDiff.WRONG) continue;
                BlockState expected = diff.expectedState(cell);
                Item item = SchematicMaterials.itemFor(expected);
                int cost = SchematicMaterials.itemsPerCell(expected);
                if (item == Items.AIR || cost == 0) continue;
                needed.computeIfAbsent(item, ignored -> new int[1])[0] += cost;
            }
        }
        List<SchematicMaterials.Entry> shortfall = new ArrayList<>();
        for (Map.Entry<Item, int[]> entry : needed.entrySet()) {
            int missing = entry.getValue()[0] - SchematicMaterials.countInInventory(player, entry.getKey());
            if (missing > 0) shortfall.add(new SchematicMaterials.Entry(entry.getKey(), missing));
        }
        shortfall.sort((a, b) -> Integer.compare(b.count(), a.count()));
        state.setMissingMaterials(shortfall);
    }

    private void notifyMissing() {
        if (ticks - lastMissingNotifyTick < MISSING_NOTIFY_INTERVAL) return;
        lastMissingNotifyTick = ticks;
        List<SchematicMaterials.Entry> missing = state.missingMaterials();
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < Math.min(3, missing.size()); i++) {
            if (i > 0) list.append(", ");
            SchematicMaterials.Entry entry = missing.get(i);
            list.append(entry.count()).append("x ").append(new ItemStack(entry.item()).getHoverName().getString());
        }
        if (missing.size() > 3) list.append(", ...");
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(SchematicBuilder.class, NotificationMessage.Severity.WARNING, I18n.get("module.schematicbuilder.notify.missing", list.toString())));
    }

    /**
     * Identifies terraformable mismatches, excluding liquids, bedrock, and the block supporting the
     * player.
     */
    private boolean minable(BlockPos pos, BlockState expected) {
        if (mc.level == null || mc.player == null || !mc.level.hasChunkAt(pos)) return false;
        BlockState actual = mc.level.getBlockState(pos);
        if (actual.isAir() || actual.getBlock() instanceof LiquidBlock) return false;
        if (expected != null && actual.getBlock() == expected.getBlock()) return false;
        if (actual.getDestroySpeed(mc.level, pos) < 0.0f) return false;
        if (pos.equals(mc.player.blockPosition().below()) || mover.isHelper(pos)) return false;
        return true;
    }

    private boolean terraformRemaining() {
        SchematicDiff diff = state.currentDiff();
        if (diff == null || mc.level == null) return false;
        int high = strictLayers.get() ? state.layer() : Math.max(state.layer(), state.visibleHigh());
        for (int y = 0; y <= high && y < state.layerCount(); y++) {
            if (diff.wrong(y) == 0) continue;
            for (int cell = diff.layerStart(y), end = diff.layerEnd(y); cell < end; cell++) {
                if (diff.status(cell) != SchematicDiff.WRONG) continue;
                diff.worldPos(cell, scratch);
                if (!retryAfter.containsKey(scratch.asLong()) && minable(scratch, diff.expectedState(cell))) return true;
            }
        }
        return false;
    }

    /**
     * Mines reachable blocks that differ from the schematic, including air cells when terraforming air is
     * enabled.
     * @return whether a block is being mined on the current tick.
     */
    private boolean terraform(LocalPlayer player) {
        SchematicDiff diff = state.diff(mc.level);
        Schematic schematic = state.schematic();
        if (diff == null || schematic == null) return false;
        double reach = effectiveRange();
        if (terraformTarget != null) {
            if (++terraformTicks <= TERRAFORM_TIMEOUT_TICKS && stillTerraformable(diff, schematic, terraformTarget)
                    && mover.mineCell(player, terraformTarget, reach)) {
                return true;
            }
            if (terraformTicks > TERRAFORM_TIMEOUT_TICKS) {
                retryAfter.put(terraformTarget.asLong(), ticks + RETRY_AFTER_TICKS);
                mover.stopMiningCell();
            }
            terraformTarget = null;
        }
        Vec3 eyes = player.getEyePosition();
        double limit = (reach + 0.87) * (reach + 0.87);
        int high = strictLayers.get() ? state.layer() : Math.max(state.layer(), state.visibleHigh());
        List<BlockPos> found = new ArrayList<>();
        for (int y = 0; y <= high && y < state.layerCount(); y++) {
            if (diff.wrong(y) == 0) continue;
            for (int cell = diff.layerStart(y), end = diff.layerEnd(y); cell < end; cell++) {
                if (diff.status(cell) != SchematicDiff.WRONG) continue;
                diff.worldPos(cell, scratch);
                if (Vec3.atCenterOf(scratch).distanceToSqr(eyes) > limit || retryAfter.containsKey(scratch.asLong())) continue;
                if (minable(scratch, diff.expectedState(cell))) found.add(scratch.immutable());
            }
        }
        if (terraformAir.get()) {
            int r = (int) Math.ceil(reach + 0.87);
            int ex = Mth.floor(eyes.x), ey = Mth.floor(eyes.y), ez = Mth.floor(eyes.z);
            for (int x = ex - r; x <= ex + r; x++) {
                for (int z = ez - r; z <= ez + r; z++) {
                    int lx = state.placement().localX(x, z), lz = state.placement().localZ(x, z);
                    for (int y = ey - r; y <= ey + r; y++) {
                        int ly = state.placement().localY(y);
                        if (ly > high || !schematic.contains(lx, ly, lz) || schematic.paletteIndex(lx, ly, lz) != 0) continue;
                        scratch.set(x, y, z);
                        if (Vec3.atCenterOf(scratch).distanceToSqr(eyes) > limit || retryAfter.containsKey(scratch.asLong())) continue;
                        if (minable(scratch, null)) found.add(scratch.immutable());
                    }
                }
            }
        }
        // Mine upper blocks first to avoid disturbing supports and gravity-affected blocks.
        found.sort((a, b) -> a.getY() != b.getY() ? Integer.compare(b.getY(), a.getY())
                : Double.compare(Vec3.atCenterOf(a).distanceToSqr(eyes), Vec3.atCenterOf(b).distanceToSqr(eyes)));
        for (BlockPos pos : found) {
            if (mover.mineCell(player, pos, reach)) {
                terraformTarget = pos;
                terraformTicks = 0;
                return true;
            }
        }
        return false;
    }

    private boolean stillTerraformable(SchematicDiff diff, Schematic schematic, BlockPos pos) {
        SchematicPlacement placement = state.placement();
        int lx = placement.localX(pos.getX(), pos.getZ()), ly = placement.localY(pos.getY()), lz = placement.localZ(pos.getX(), pos.getZ());
        if (!schematic.contains(lx, ly, lz)) return false;
        int index = schematic.paletteIndex(lx, ly, lz);
        if (index == 0) return terraformAir.get() && minable(pos, null);
        int cell = diff.cellOf(schematic.index(lx, ly, lz));
        return cell >= 0 && minable(pos, diff.expectedState(cell));
    }

    /** Returns missing, stocked cells of active layers as packed world positions. */
    private int walkTargets(LocalPlayer player, long[] out) {
        if (status == Status.RESTOCKING && restockChest != null && out.length > 0) {
            out[0] = WalkTerrain.pack(restockChest.getX(), restockChest.getY(), restockChest.getZ());
            return 1;
        }
        SchematicDiff diff = state.currentDiff();
        Schematic schematic = state.schematic();
        if (diff == null || schematic == null || mc.level == null) return 0;
        footprint = state.placement().worldBounds(schematic.sizeX(), schematic.sizeY(), schematic.sizeZ());
        int layer = state.layer();
        int high = strictLayers.get() ? layer : Math.max(layer, state.visibleHigh());
        int openBand = safety.openBand(diff);
        int count = 0;
        for (int y = 0; y <= high && count < out.length; y++) {
            if (y < layer && BuildSafety.openCount(diff, y) == 0) continue;
            for (int cell = diff.layerStart(y), end = diff.layerEnd(y); cell < end && count < out.length; cell++) {
                byte status = diff.status(cell);
                if (status == SchematicDiff.CORRECT) continue;
                if (y < layer && !BuildSafety.deferrable(diff, cell) && status != SchematicDiff.WRONG) continue;
                if (status == SchematicDiff.WRONG || diff.refresh(mc.level, cell) == SchematicDiff.WRONG) {
                    if (!terraform.get() || retryAfter.containsKey(diff.worldPos(cell, scratch).asLong())) continue;
                    if (!minable(scratch, diff.expectedState(cell))) continue;
                    out[count++] = WalkTerrain.pack(scratch.getX(), scratch.getY(), scratch.getZ());
                    continue;
                }
                if (diff.refresh(mc.level, cell) != SchematicDiff.MISSING) continue;
                if (!safety.eligible(mc.level, diff, cell, openBand)) continue;
                BlockState expected = diff.expectedState(cell);
                Item item = SchematicMaterials.itemFor(expected);
                if (item == Items.AIR || SchematicMaterials.itemsPerCell(expected) == 0) continue;
                if (SchematicMaterials.countInInventory(player, item) == 0) continue;
                diff.worldPos(cell, scratch);
                if (retryAfter.containsKey(scratch.asLong())) continue;
                out[count++] = WalkTerrain.pack(scratch.getX(), scratch.getY(), scratch.getZ());
            }
        }
        return count;
    }

    private boolean chestRayOnFace(LocalPlayer player, BuildPlanner.Plan click) {
        Rotation current = RotationManager.INSTANCE.getCurrentRotation();
        BlockHitResult hit = BuildPlanner.trace(player, current, player.blockInteractionRange() + 0.5);
        return BuildPlanner.matches(hit, click)
                && BuildPlanner.legalClick(player, current, click.support(), click.face(), hit.getLocation());
    }

    private boolean planChestRestock(LocalPlayer player) {
        if (state.missingMaterials().isEmpty()) updateShortfall(player);
        Set<Item> needed = new HashSet<>();
        for (SchematicMaterials.Entry entry : state.missingMaterials()) {
            needed.add(entry.item());
        }
        if (needed.isEmpty()) return false;
        BlockPos target = chestIndex.findTarget(mc.level, player, needed, indexNearbyChests.get(),
                chestScanRange.get(), ticks);
        if (target == null) {
            restockChest = null;
            return false;
        }
        if (!target.equals(restockChest)) {
            restockChest = target;
            restockChestTicks = 0;
        }
        status = Status.RESTOCKING;
        // Aim at a chest face that the player-eye ray can reach.
        BuildPlanner.Plan click = BuildPlanner.planClick(player, mc.level, target,
                Math.min(effectiveRange(), player.blockInteractionRange()));
        restockPlan = click;
        if (click != null) {
            mover.holdForClick();
            if (effectiveRotate()) {
                aimedThisTick = true;
                requestRotation(click.rotation());
            }
            restockChestTicks++;
            if (!effectiveRotate() || chestRayOnFace(player, click)) openChestPending = true;
            if (restockChestTicks > 25) {
                chestIndex.markCooldown(mc.level, target, ticks + ChestIndex.retryCooldownTicks());
                restockChest = null;
                restockPlan = null;
                openChestPending = false;
            }
            return true;
        }
        if (!autoWalk.get()) return false;
        pending = move(player);
        pendingAge = 0;
        if (pending != null) {
            status = Status.PILLARING;
            requestRotation(pending.plan.rotation());
        } else if (!aimedThisTick) {
            RotationManager.INSTANCE.release(this);
        }
        return true;
    }

    private void tickOpenRestockChest(LocalPlayer player) {
        status = Status.RESTOCKING;
        mover.pause();
        RotationManager.INSTANCE.release(this);
        containerOpenTicks++;
        if (containerClickCooldown > 0) containerClickCooldown--;
        // Delay the first inventory click after opening; subsequent clicks use the configured interval.
        if (!ContainerPacing.ready(containerOpenTicks, containerClickCooldown)) return;
        AbstractContainerMenu menu = player.containerMenu;
        int containerSlots = menu.slots.size() - 36;
        if (containerSlots <= 0) {
            player.closeContainer();
            restockChest = null;
            return;
        }
        chestIndex.recordOpenContainer(mc.level, player, restockChest);
        updateShortfall(player);
        Set<Item> needed = new HashSet<>();
        for (SchematicMaterials.Entry entry : state.missingMaterials()) {
            needed.add(entry.item());
        }
        for (int i = 0; i < containerSlots; i++) {
            Slot slot = menu.slots.get(i);
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || !needed.contains(stack.getItem())) continue;
            if (!hasRoomFor(player.getInventory(), stack)) break;
            int expectedContainerId = menu.containerId;
            int slotId = i;
            InventorySwap.INSTANCE.command(this, combatant.client.util.player.inventory.InventoryActionKind.INVENTORY_CLICK, () -> {
                LocalPlayer current = mc.player;
                if (current == null || current.containerMenu == null
                        || current.containerMenu.containerId != expectedContainerId
                        || slotId < 0 || slotId >= current.containerMenu.slots.size()) return;
                ItemStack currentStack = current.containerMenu.slots.get(slotId).getItem();
                if (currentStack.isEmpty()) return;
                InventorySwap.INSTANCE.quickMove(slotId);
            });
            containerClickCooldown = ContainerPacing.spacing(delay.get(), cautiousPacing());
            return;
        }
        chestIndex.recordOpenContainer(mc.level, player, restockChest);
        chestIndex.markCooldown(mc.level, restockChest, ticks + ChestIndex.retryCooldownTicks());
        player.closeContainer();
        restockChest = null;
        restockChestTicks = 0;
        updateShortfall(player);
    }

    /**
     * Enforces minimum sneak hold and restart intervals of {@link #MIN_HOLD_TICKS} and {@link
     * #MIN_START_GAP_TICKS}.
     */
    static final class SneakPacing {
        static final int MIN_HOLD_TICKS = 2;
        static final int MIN_START_GAP_TICKS = 3;
        private int startTick = Integer.MIN_VALUE / 2;
        private boolean sneaking;

        boolean apply(boolean wants, int tick) {
            if (sneaking) {
                if (!wants && tick - startTick >= MIN_HOLD_TICKS) sneaking = false;
            } else if (wants && tick - startTick >= MIN_START_GAP_TICKS) {
                sneaking = true;
                startTick = tick;
            }
            return sneaking;
        }

        boolean holding() {
            return sneaking;
        }

        void reset() {
            sneaking = false;
            startTick = Integer.MIN_VALUE / 2;
        }
    }

    /** The first click waits for the inventory to open; subsequent clicks observe the configured cooldown. */
    static final class ContainerPacing {
        static final int OPEN_WAIT_TICKS = 2;
        static final int CAUTIOUS_MIN_SPACING = 2;

        private ContainerPacing() {
        }

        /**
         * {@code openTicks} starts at one when the menu appears; {@code cooldown} is the remaining wait
         * in ticks.
         */
        static boolean ready(int openTicks, int cooldown) {
            return openTicks > OPEN_WAIT_TICKS && cooldown <= 0;
        }

        static int spacing(int delay, boolean cautiousPacing) {
            return cautiousPacing ? Math.max(CAUTIOUS_MIN_SPACING, delay) : Math.max(1, delay);
        }
    }

    private static boolean hasRoomFor(Inventory inv, ItemStack incoming) {
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack cur = inv.getItem(i);
            if (cur.isEmpty()) return true;
            if (ItemStack.isSameItemSameComponents(cur, incoming) && cur.getCount() < cur.getMaxStackSize()) return true;
        }
        return false;
    }

    private final class MoverHost implements BuildMover.Host {
        @Override
        public int walkTargets(LocalPlayer player, long[] out) {
            return SchematicBuilder.this.walkTargets(player, out);
        }

        @Override
        public double reach() {
            return effectiveRange();
        }

        @Override
        public boolean inFootprint(long cell) {
            int[] b = footprint;
            if (b == null) return false;
            int x = WalkTerrain.unpackX(cell), y = WalkTerrain.unpackY(cell), z = WalkTerrain.unpackZ(cell);
            return x >= b[0] && y >= b[1] && z >= b[2] && x <= b[3] && y <= b[4] && z <= b[5];
        }

        @Override
        public void aim(Rotation rotation) {
            aimedThisTick = true;
            requestRotation(rotation);
        }

        @Override
        public int stuckTimeout() {
            return stuckTimeout.get();
        }

        @Override
        public boolean pillarEnabled() {
            return autoJumpPillar.get();
        }

        @Override
        public Set<String> helperIds() {
            return helperBlocks.get();
        }

        @Override
        public boolean canSpare(Block block) {
            Item item = block.asItem();
            SchematicDiff diff = state.currentDiff();
            if (diff == null || mc.player == null) return true;
            int needed = 0;
            for (int cell = 0, count = diff.cellCount(); cell < count; cell++) {
                if (diff.status(cell) == SchematicDiff.CORRECT) continue;
                BlockState expected = diff.expectedState(cell);
                if (SchematicMaterials.itemFor(expected) == item) needed += SchematicMaterials.itemsPerCell(expected);
            }
            return SchematicMaterials.countInInventory(mc.player, item) > needed;
        }

        @Override
        public void releaseHotbar() {
            InventorySwap.INSTANCE.releaseHotbar(SchematicBuilder.this);
        }

        @Override
        public boolean fetchIntoHotbar(int inventorySlot) {
            LocalPlayer player = mc.player;
            if (player == null || player.containerMenu != player.inventoryMenu || ticks < restockClickUntil) return false;
            int hotbar = restockSlot.get() - 1;
            int screenSlot = InventorySwap.mapInventoryToScreenSlot(inventorySlot);
            boolean queued = InventorySwap.INSTANCE.command(SchematicBuilder.this, InventoryActionKind.INVENTORY_CLICK,
                    () -> InventorySwap.INSTANCE.clickSwap(screenSlot, hotbar));
            if (queued) restockClickUntil = ticks + RESTOCK_CLICK_WAIT_TICKS;
            return queued;
        }

        @Override
        public boolean lookAllows(long target, double eyeX, double eyeY, double eyeZ) {
            if (lookWanted.isEmpty()) return true;
            long key = BlockPos.asLong(WalkTerrain.unpackX(target), WalkTerrain.unpackY(target), WalkTerrain.unpackZ(target));
            Direction look = lookWanted.get(key);
            if (look == null) return true;
            double dx = WalkTerrain.unpackX(target) + 0.5 - eyeX;
            double dy = WalkTerrain.unpackY(target) + 0.5 - eyeY;
            double dz = WalkTerrain.unpackZ(target) + 0.5 - eyeZ;
            // Only yaw determines repeater orientation.
            return dominantLook(dx, yawOnly.contains(key) ? 0.0 : dy, dz, look);
        }

        @Override
        public boolean bridgeEnabled() {
            return autoJumpPillar.get();
        }

        @Override
        public int bridgeLimit() {
            return 8;
        }
    }

    /** Tests whether the eye-to-cell direction has a stable dominant axis despite small aim offsets. */
    static boolean dominantLook(double dx, double dy, double dz, Direction look) {
        double along = dx * look.getStepX() + dy * look.getStepY() + dz * look.getStepZ();
        if (along <= 0.0) return false;
        double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
        double others = switch (look.getAxis()) {
            case X -> Math.max(ay, az);
            case Y -> Math.max(ax, az);
            case Z -> Math.max(ax, ay);
        };
        return along > others + 0.5;
    }

    private enum Kind {
        PLACE,
        HELPER,
        SCAFFOLD,
        ADJUST
    }

    private record Pending(BuildPlanner.Plan plan, BlockState expected, Item item, int hotbarSlot, Kind kind) {
    }
}
