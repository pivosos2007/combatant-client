/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Schematic-specific comparison of block states. The comparison ignores selected transient or
 * world-derived properties; it does not compare block-entity data or require exact state equality.
 * The rule for powered openings depends on the expected state, so matching is not necessarily symmetric.
 * Derived cells have a separate acceptance rule used by {@link SchematicDiff#classify}.
 */
public final class StateComparison {

    /** Properties ignored regardless of block type, when present in the expected state. */
    private static final Property<?>[] ALWAYS_IGNORED = {
            BlockStateProperties.POWER,
            BlockStateProperties.LIT,
            BlockStateProperties.TRIGGERED,
            BlockStateProperties.EXTENDED,
            BlockStateProperties.ENABLED,
            BlockStateProperties.LOCKED,
            BlockStateProperties.SIGNAL_FIRE,
            BlockStateProperties.SCULK_SENSOR_PHASE,
            BlockStateProperties.CRAFTING,
            BlockStateProperties.WATERLOGGED
    };

    /** Lazily published per-block exclusions; arrays are private and never mutated after publication. */
    private static final Map<Block, Property<?>[]> IGNORED = new ConcurrentHashMap<>();

    private StateComparison() {
    }

    /**
     * Compares states of the same block using the exclusions of the expected state.
     *
     * @param actual the observed state, possibly {@code null}
     * @param expected the reference state, possibly {@code null}
     * @return whether the states are identical (including two null references), or all non-ignored
     *         properties match for the same non-null block
     */
    public static boolean matches(BlockState actual, BlockState expected) {
        if (actual == expected) return true;
        if (actual == null || expected == null) return false;
        Block block = expected.getBlock();
        if (actual.getBlock() != block) return false;
        var properties = expected.getProperties();
        if (properties.isEmpty()) return true;
        Property<?>[] exclusions = ignoredFor(block);
        for (Property<?> property : properties) {
            if (ignored(expected, property, block, exclusions)) continue;
            if (!actual.getValue(property).equals(expected.getValue(property))) return false;
        }
        return true;
    }

    /**
     * Determines whether the comparison excludes a property for the supplied reference state.
     * Does not require the queried property to be present in that state.
     *
     * @param expected the non-null reference state
     * @param property the property to test by identity
     * @return whether the property is excluded by a static block rule or a powered-opening rule
     */
    public static boolean ignored(BlockState expected, Property<?> property) {
        Block block = expected.getBlock();
        return ignored(expected, property, block, ignoredFor(block));
    }

    /** Applies the cached block exclusions and the reference-state-dependent opening rule. */
    private static boolean ignored(BlockState expected, Property<?> property, Block block, Property<?>[] exclusions) {
        for (Property<?> candidate : exclusions) {
            if (candidate == property) return true;
        }
        // A powered door or gate is open because of the circuit; an unpowered one was opened by hand.
        if (property == BlockStateProperties.OPEN && opensByPower(block)
                && expected.hasProperty(BlockStateProperties.POWERED)) {
            return expected.getValue(BlockStateProperties.POWERED);
        }
        return false;
    }

    /**
     * Identifies reference cells that use derived-state acceptance rather than ordinary matching.
     *
     * @param expected the non-null reference state
     * @return whether the block is a piston head, moving piston, liquid or bubble column
     */
    public static boolean derived(BlockState expected) {
        Block block = expected.getBlock();
        return block instanceof PistonHeadBlock || block instanceof MovingPistonBlock
                || block instanceof LiquidBlock || block instanceof BubbleColumnBlock;
    }

    /**
     * Tests a derived cell without comparing its individual properties.
     *
     * @param actual the non-null observed state
     * @param expected the non-null reference state, normally accepted by {@link #derived}
     * @return whether the observed block is the same, is replaceable, or is a moving piston
     *         in place of a piston head
     */
    public static boolean derivedSatisfied(BlockState actual, BlockState expected) {
        if (actual.getBlock() == expected.getBlock() || actual.canBeReplaced()) return true;
        // An extended piston leaves its head or a moving block in the cell in front of it.
        return expected.getBlock() instanceof PistonHeadBlock
                && (actual.getBlock() instanceof PistonHeadBlock || actual.getBlock() instanceof MovingPistonBlock);
    }

    private static boolean opensByPower(Block block) {
        return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock;
    }

    /** Returns the private, immutable-after-publication exclusion array for a block. */
    private static Property<?>[] ignoredFor(Block block) {
        return IGNORED.computeIfAbsent(block, StateComparison::computeIgnored);
    }

    /** Builds static exclusions only; powered openings must still be evaluated against the reference state. */
    private static Property<?>[] computeIgnored(Block block) {
        List<Property<?>> out = new ArrayList<>(List.of(ALWAYS_IGNORED));
        // A lever's position is the player's choice; everywhere else powered follows the circuit.
        if (!(block instanceof LeverBlock)) out.add(BlockStateProperties.POWERED);
        if (block instanceof RedstoneWireBlock) {
            out.add(RedstoneWireBlock.NORTH);
            out.add(RedstoneWireBlock.EAST);
            out.add(RedstoneWireBlock.SOUTH);
            out.add(RedstoneWireBlock.WEST);
        }
        if (block instanceof TripWireBlock) {
            out.add(TripWireBlock.ATTACHED);
            out.add(TripWireBlock.DISARMED);
            out.add(TripWireBlock.NORTH);
            out.add(TripWireBlock.EAST);
            out.add(TripWireBlock.SOUTH);
            out.add(TripWireBlock.WEST);
        }
        if (block instanceof TripWireHookBlock) out.add(TripWireHookBlock.ATTACHED);
        // The instrument follows the block underneath (or a head on top).
        if (block instanceof NoteBlock) out.add(NoteBlock.INSTRUMENT);
        return out.toArray(new Property<?>[0]);
    }
}
