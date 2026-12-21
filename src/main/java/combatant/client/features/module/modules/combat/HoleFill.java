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
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.automation.placement.PlacementConstraints;
import combatant.client.automation.placement.PlacementRotationMode;
import combatant.client.automation.placement.PlacementSlot;
import combatant.client.util.block.placer.BlockPlacer;
import combatant.client.util.target.TargetingUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

@ModuleInfo(
        id = "holefill",
        displayName = "HoleFill",
        aliases = {"FillHoles", "AntiHole"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.ATTACK,
        description = "module.holefill.description")
public final class HoleFill extends Module implements WorldRenderContributions.Contributor {

    private static final Set<Block> SAFE_BLOCKS = Set.of(
            Blocks.BEDROCK,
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
    @CommonSetting({"combat.range", "target_range", "range"}) @SettingId("range") private final NumberValue<Double> range = new NumberValue<Double>("holeFillRange", 4.5D, 1.0D, 6.0D);
    @CommonSetting("combat.wall_range") @SettingId("wall_range") private final NumberValue<Double> wallRange = new NumberValue<Double>("holeFillWallRange", 3.0D, 0.0D, 6.0D);
    @SettingId("enemy_range") private final NumberValue<Double> enemyRange = new NumberValue<Double>("holeFillEnemyRange", 6.0D, 2.0D, 12.0D);
    @CommonSetting("target") @SettingId("targets") private final TargetFilterValue targetFilters =
            targetDefaults().build("holeFillTargets");
    @SettingId("blocks_mode") private final EnumValue<BlocksMode> blocksMode = new EnumValue<>("holeFillBlocksMode", BlocksMode.OBSIDIAN, BlocksMode.values());
    @SettingId("max_holes") private final NumberValue<Integer> maxHoles = new NumberValue<Integer>("holeFillMaxHoles", 8, 1, 32);
    @SettingId("scan_interval_ticks") private final NumberValue<Integer> scanInterval = new NumberValue<Integer>("holeFillScanInterval", 2, 1, 10);
    @SettingId("auto_disable") private final BooleanValue autoDisable = new BooleanValue("holeFillAutoDisable", false);
    @SettingId("rotation") private final EnumValue<PlacementRotationMode> rotation = new EnumValue<>("holeFillRotation", PlacementRotationMode.NORMAL, PlacementRotationMode.values());
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<Integer>("holeFillDelay", 0, 0, 10);
    @SettingId("render") private final BooleanValue render = new BooleanValue("holeFillRender", true);
    @SettingId("fill_color") private final RGBAColorValue fillColor = new RGBAColorValue("holeFillFillColor", "#285A9C44");
    @SettingId("line_color") private final RGBAColorValue lineColor = new RGBAColorValue("holeFillLineColor", "#55AAFFFF");
    @CommonSetting("line_width") @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("holeFillLineWidth", 2.0F, 1.0F, 6.0F);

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
    private int scanTicker;

    @Override
    public void onEnable() {
        scanTicker = 0;
        blockPlacer.enable();
        updateTargets();
    }

    @Override
    public void onDisable() {
        blockPlacer.disable();
        currentTargets.clear();
        scanTicker = 0;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        if (mc.player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        blockPlacer.tick();
        if (++scanTicker >= scanInterval.get()) {
            scanTicker = 0;
            updateTargets();
        }
        if (autoDisable.get() && currentTargets.isEmpty()) setEnabled(false);
    }

    private void updateTargets() {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            currentTargets.clear();
            blockPlacer.clear();
            return;
        }

        List<Player> opponents = findOpponents();
        if (opponents.isEmpty()) {
            currentTargets.clear();
            blockPlacer.clear();
            return;
        }

        BlockPos origin = player.blockPosition();
        int radius = (int) Math.ceil(effPlaceRange());
        double placementRangeSq = effPlaceRange() * effPlaceRange();
        double enemyRangeSq = enemyRange.get() * enemyRange.get();
        List<HoleCandidate> candidates = new ArrayList<>();

        for (int x = -radius; x <= radius; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = -radius; z <= radius; z++) {
                    BlockPos pos = origin.offset(x, y, z);
                    double px = pos.getX() + 0.5D;
                    double py = pos.getY();
                    double pz = pos.getZ() + 0.5D;
                    if (player.distanceToSqr(px, py, pz) > placementRangeSq || !isHole(level, pos)) continue;
                    // A block never goes into the cell the player stands in: the server rejects it every time.
                    if (player.getBoundingBox().intersects(new AABB(pos))) continue;

                    double nearestEnemySq = Double.MAX_VALUE;
                    for (Player opponent : opponents) {
                        if (opponent.blockPosition().equals(pos)) continue;
                        nearestEnemySq = Math.min(nearestEnemySq, opponent.distanceToSqr(px, py, pz));
                    }
                    if (nearestEnemySq <= enemyRangeSq) candidates.add(new HoleCandidate(pos.immutable(), nearestEnemySq));
                }
            }
        }

        candidates.sort(Comparator.comparingDouble(HoleCandidate::enemyDistanceSq)
                .thenComparingDouble(candidate -> player.distanceToSqr(
                        candidate.pos().getX() + 0.5D, candidate.pos().getY(), candidate.pos().getZ() + 0.5D)));

        List<BlockPos> selected = candidates.stream().limit(maxHoles.get()).map(HoleCandidate::pos).toList();
        currentTargets.clear();
        currentTargets.addAll(selected);
        blockPlacer.update(selected);
    }

    private List<Player> findOpponents() {
        double searchRange = enemyRange.get() + effPlaceRange();
        List<LivingEntity> targets = TargetingUtil.findTargets(mc, new TargetingUtil.TargetingSettings(
                searchRange,
                180.0F,
                targetFilters,
                TargetingUtil.TargetPriority.DISTANCE));
        List<Player> players = new ArrayList<>();
        for (LivingEntity target : targets) {
            if (target instanceof Player player) players.add(player);
        }
        return players;
    }

    private static boolean isHole(ClientLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).canBeReplaced()
                || !level.getBlockState(pos.above()).canBeReplaced()
                || !level.getBlockState(pos.above(2)).canBeReplaced()
                || !isSafe(level, pos.below())) return false;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (!isSafe(level, pos.relative(direction))) return false;
        }
        return true;
    }

    private static boolean isSafe(ClientLevel level, BlockPos pos) {
        return SAFE_BLOCKS.contains(level.getBlockState(pos).getBlock());
    }

    private PlacementSlot findPlacementSlot(BlockPos ignored) {
        return PlacementSlot.find(mc.player, this::isTargetItem);
    }

    private PlacementConstraints placementConstraints() {
        return new PlacementConstraints(
                range.get(), wallRange.get(), rotation.get(), MovementCorrection.SILENT,
                false, 1, 0, 0, true, 0);
    }

    private double effPlaceRange() {
        return range.get();
    }

    private boolean isTargetItem(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) return false;
        Block block = blockItem.getBlock();
        return switch (blocksMode.get()) {
            case OBSIDIAN -> block == Blocks.OBSIDIAN || block == Blocks.CRYING_OBSIDIAN;
            case WEBS -> block == Blocks.COBWEB;
            case ANY_SAFE -> SAFE_BLOCKS.contains(block) || block == Blocks.COBWEB;
        };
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
        if (!isEnabled() || !render.get() || currentTargets.isEmpty()) return;
        for (BlockPos pos : currentTargets) {
            AABB box = new AABB(pos);
            renderer.filledBox(box, fillColor.getArgb());
            renderer.outlineBox(box, lineColor.getArgb(), lineWidth.get());
        }
    }

    private record HoleCandidate(BlockPos pos, double enemyDistanceSq) {
    }

    public enum BlocksMode {
        OBSIDIAN,
        WEBS,
        ANY_SAFE
    }
}
