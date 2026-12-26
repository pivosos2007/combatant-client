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
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Util;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@ModuleInfo(
        id = "surround",
        displayName = "Surround",
        aliases = {"AutoSurround", "FeetTrap", "ObsidianFeet", "SelfSurround"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.PROTECT,
        description = "module.surround.description")
public final class Surround extends Module implements WorldRenderContributions.Contributor {

    /** Gap between two "out of blocks" warnings, so a fight does not flood the HUD. */
    private static final long NO_BLOCKS_WARN_INTERVAL_MS = 3000L;

    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("mode") private final EnumValue<Mode> mode = new EnumValue<>("surroundMode", Mode.FEET, Mode.values());
    @SettingId("center") private final EnumValue<CenterMode> center = new EnumValue<>("surroundCenter", CenterMode.NONE, CenterMode.values());
    @CommonSetting("shell.block_priority") @SettingId("block_priority") private final EnumValue<BlockPriority> blockPriority = new EnumValue<>("surroundBlockPriority", BlockPriority.ANY, BlockPriority.values());
    @CommonSetting("shell.blocks_per_tick") // Rotating places one cell per tick (one rotation per movement packet); only rotation-free placing batches.
    @SettingId("blocks_per_tick") private final NumberValue<Integer> blocksPerTick = new NumberValue<Integer>("surroundBlocksPerTick", 4, 1, 8).visibleWhen(() -> this.rotation.get() == PlacementRotationMode.NO_ROTATION);
    @CommonSetting("shell.dynamic_hitbox") @SettingId("dynamic_hitbox") private final BooleanValue dynamicHitbox = new BooleanValue("surroundDynamicHitbox", true);
    @CommonSetting("shell.support") @SettingId("support") private final BooleanValue support = new BooleanValue("surroundSupport", true);
    @CommonSetting("shell.attack_crystals") @SettingId("attack_crystals") private final BooleanValue attackCrystals = new BooleanValue("surroundAttackCrystals", true);
    @CommonSetting("shell.crystal_delay") @SettingId("crystal_delay") private final NumberValue<Integer> crystalDelay = new NumberValue<Integer>("surroundCrystalDelay", 0, 0, 10).visibleWhen(attackCrystals::get);
    @CommonSetting("shell.place_while_using") @SettingId("place_while_using") private final BooleanValue placeWhileUsing = new BooleanValue("surroundPlaceWhileUsing", false);
    @CommonSetting("shell.swap_back_delay") @SettingId("swap_back_delay") private final NumberValue<Integer> swapBackDelay = new NumberValue<Integer>("surroundSwapBackDelay", 0, 0, 10);
    @CommonSetting("player.fall_check") @SettingId("disable_on_jump") private final BooleanValue disableOnJump = new BooleanValue("surroundDisableOnJump", true);
    @CommonSetting("shell.disable_in_air") @SettingId("disable_in_air") private final BooleanValue disableInAir = new BooleanValue("surroundDisableInAir", false);
    @SettingId("disable_on_move") private final BooleanValue disableOnMove = new BooleanValue("surroundDisableOnMove", false);
    @SettingId("auto_disable") private final BooleanValue autoDisable = new BooleanValue("surroundAutoDisable", false);
    @CommonSetting("shell.warn_no_blocks") @SettingId("warn_no_blocks") private final BooleanValue warnNoBlocks = new BooleanValue("surroundWarnNoBlocks", true);
    @SettingId("rotation") private final EnumValue<PlacementRotationMode> rotation = new EnumValue<>("surroundRotation", PlacementRotationMode.NORMAL, PlacementRotationMode.values());
    @SettingId("movement_correction") private final EnumValue<MovementCorrection> movementCorrection = new EnumValue<>("surroundMovementCorrection", MovementCorrection.SILENT, MovementCorrection.values());
    @CommonSetting({"combat.range", "target_range", "range"}) @SettingId("range") private final NumberValue<Double> range = new NumberValue<Double>("surroundRange", 4.5D, 1.0D, 6.0D);
    @CommonSetting("combat.wall_range") @SettingId("wall_range") private final NumberValue<Double> wallRange = new NumberValue<Double>("surroundWallRange", 3.0D, 0.0D, 6.0D);
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<Integer>("surroundDelay", 0, 0, 10);
    @SettingId("render") private final BooleanValue render = new BooleanValue("surroundRender", true);
    @SettingId("fill_color") private final RGBAColorValue fillColor = new RGBAColorValue("surroundFillColor", "#285A9C44");
    @SettingId("line_color") private final RGBAColorValue lineColor = new RGBAColorValue("surroundLineColor", "#55AAFFFF");
    @CommonSetting("line_width") @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("surroundLineWidth", 2.0F, 1.0F, 6.0F);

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
    private List<BlockPos> currentTargets = List.of();
    private Set<Pos> plannedFootprint = Set.of();
    private final PlacementPreviewRenderer placementPreview = new PlacementPreviewRenderer();
    /** Columns (x, z) the player stood over when the module came on; "disable on move" watches these. */
    private final Set<Long> homeColumns = new HashSet<>();
    private long lastNoBlocksWarningMs;

    @Override
    public void onEnable() {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        applyCentering(player);
        crystalClearer.reset();
        lastNoBlocksWarningMs = 0L;
        rememberHome(player);
        placementPreview.reset();
        blockPlacer.enable(this::stillWanted);
        updateTargets();
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());
    }

    @Override
    public void onDisable() {
        blockPlacer.disable();
        crystalClearer.reset();
        placementPreview.reset();
        currentTargets = List.of();
        plannedFootprint = Set.of();
        homeColumns.clear();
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
        if (disableOnMove.get() && hasLeftHome(player)) {
            setEnabled(false);
            return;
        }
        if (center.get() == CenterMode.MOTION && player.onGround() && !player.isPassenger()) {
            moveTowardCenter(player, 0.4D);
        }

        updateTargets();
        warnIfOutOfBlocks(player);
        blockPlacer.tick();
        if (render.get()) placementPreview.tick(mc.level, currentTargets, previewBlockState(), lineColor.getArgb());

        if (autoDisable.get() && blockPlacer.isDone()) {
            setEnabled(false);
        }
    }

    /** Only clear crystals still blocking the current shell. */
    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled() || !attackCrystals.get()) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !sameFootprint(player)) return;
        crystalClearer.clear(mc, player, currentTargets, range.get(), crystalDelay.get());
    }

    private void applyCentering(LocalPlayer player) {
        CenterMode cm = center.get();
        if (cm == CenterMode.NONE || player.isPassenger() || !player.onGround()) return;

        double x = Math.floor(player.getX()) + 0.5D;
        double z = Math.floor(player.getZ()) + 0.5D;

        if (cm == CenterMode.MOTION) {
            moveTowardCenter(player, 0.5D);
            return;
        }

        // Apply collision resolution and leave position synchronization to normal player movement.
        player.move(MoverType.SELF, new Vec3(x - player.getX(), 0, z - player.getZ()));
        if (cm == CenterMode.STRICT_TELEPORT) {
            player.setDeltaMovement(0.0D, player.getDeltaMovement().y, 0.0D);
        }
    }

    private static void moveTowardCenter(LocalPlayer player, double strength) {
        double x = Math.floor(player.getX()) + 0.5D;
        double z = Math.floor(player.getZ()) + 0.5D;
        double dx = x - player.getX();
        double dz = z - player.getZ();
        if (Math.abs(dx) <= 0.05D && Math.abs(dz) <= 0.05D) return;
        player.setDeltaMovement(dx * strength, player.getDeltaMovement().y, dz * strength);
    }

    private void rememberHome(LocalPlayer player) {
        homeColumns.clear();
        for (Pos cell : ShellBlocks.footprint(player, dynamicHitbox.get())) {
            homeColumns.add(columnKey(cell.x(), cell.z()));
        }
        homeColumns.add(columnKey((int) Math.floor(player.getX()), (int) Math.floor(player.getZ())));
    }

    /** True once the player is over a column that was not under them when the module came on. */
    private boolean hasLeftHome(LocalPlayer player) {
        return !homeColumns.contains(columnKey((int) Math.floor(player.getX()), (int) Math.floor(player.getZ())));
    }

    private static long columnKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private void warnIfOutOfBlocks(LocalPlayer player) {
        if (!warnNoBlocks.get() || currentTargets.isEmpty()) return;
        if (ShellBlocks.find(player, blockPriority.get()) != null) return;
        long now = Util.getMillis();
        if (now - lastNoBlocksWarningMs < NO_BLOCKS_WARN_INTERVAL_MS) return;
        lastNoBlocksWarningMs = now;
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(Surround.class, NotificationMessage.Severity.WARNING, I18n.get("notification.surround.no_blocks")));
    }

    private void updateTargets() {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            currentTargets = List.of();
            plannedFootprint = Set.of();
            blockPlacer.clear();
            return;
        }

        Mode currentMode = mode.get();
        boolean floor = currentMode == Mode.FULL || currentMode == Mode.FULL_BOX;
        boolean head = currentMode == Mode.ANTI_FACE_PLACE || currentMode == Mode.FULL_BOX;
        boolean roof = currentMode == Mode.COVER || currentMode == Mode.FULL_BOX;

        plannedFootprint = ShellBlocks.footprint(player, dynamicHitbox.get());
        currentTargets = ShellBlocks.toBlockPos(SurroundPlanner.order(
                SurroundPlanner.shell(plannedFootprint, floor, head, roof),
                ShellBlocks.replaceable(mc.level),
                SurroundPlanner.bodyCells(plannedFootprint),
                support.get()));
        blockPlacer.update(currentTargets);
    }

    private boolean stillWanted(BlockPos pos) {
        LocalPlayer player = mc.player;
        return player != null && sameFootprint(player) && (placeWhileUsing.get() || !player.isUsingItem())
                && (!disableInAir.get() || player.onGround())
                && (!disableOnJump.get() || (!mc.options.keyJump.isDown() && player.getDeltaMovement().y <= 0.15D));
    }

    private boolean sameFootprint(LocalPlayer player) {
        return plannedFootprint.equals(ShellBlocks.footprint(player, dynamicHitbox.get()));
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
        FEET,
        FULL,
        ANTI_FACE_PLACE,
        COVER,
        FULL_BOX
    }

    public enum CenterMode {
        NONE,
        TELEPORT,
        STRICT_TELEPORT,
        MOTION
    }

}
