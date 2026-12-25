/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.sodium.terrain;

import combatant.client.render.helpers.SodiumMaterialFlags;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Set;

/** Classifies terrain once per block during Sodium meshing, independently of the runtime toggle. */
public final class VegetationWind {
    private static final int NONE = 0, GROUND = 1, LEAF = 2, HANGING = 3, VINE = 4;
    private static final int FREE_GROUND = 5, FREE_HANGING = 6;
    private static final Set<Block> GROUND_PLANTS = Set.of(
            Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.LARGE_FERN,
            Blocks.DEAD_BUSH, Blocks.BUSH, Blocks.SHORT_DRY_GRASS, Blocks.TALL_DRY_GRASS,
            Blocks.FIREFLY_BUSH, Blocks.SUGAR_CANE, Blocks.BAMBOO, Blocks.BAMBOO_SAPLING,
            Blocks.SEAGRASS, Blocks.TALL_SEAGRASS, Blocks.KELP, Blocks.KELP_PLANT,
            Blocks.SWEET_BERRY_BUSH, Blocks.NETHER_WART, Blocks.CRIMSON_ROOTS, Blocks.WARPED_ROOTS,
            Blocks.NETHER_SPROUTS, Blocks.CRIMSON_FUNGUS, Blocks.WARPED_FUNGUS,
            Blocks.BROWN_MUSHROOM, Blocks.RED_MUSHROOM, Blocks.TWISTING_VINES,
            Blocks.TWISTING_VINES_PLANT, Blocks.SMALL_DRIPLEAF, Blocks.MELON_STEM, Blocks.PUMPKIN_STEM,
            Blocks.ATTACHED_MELON_STEM, Blocks.ATTACHED_PUMPKIN_STEM, Blocks.TORCHFLOWER_CROP,
            Blocks.PITCHER_CROP, Blocks.PITCHER_PLANT, Blocks.SUNFLOWER, Blocks.LILAC, Blocks.ROSE_BUSH, Blocks.PEONY);
    private static final Set<Block> HANGING_PLANTS = Set.of(Blocks.WEEPING_VINES,
            Blocks.WEEPING_VINES_PLANT, Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT,
            Blocks.HANGING_ROOTS, Blocks.SPORE_BLOSSOM, Blocks.PALE_HANGING_MOSS);
    private static final Set<Block> EXCLUDED = Set.of(Blocks.MANGROVE_PROPAGULE, Blocks.CHORUS_FLOWER,
            Blocks.AZALEA, Blocks.FLOWERING_AZALEA);

    private VegetationWind() {}

    private static int kind(BlockState state) {
        if (state == null || EXCLUDED.contains(state.getBlock())) return NONE;
        if (state.is(BlockTags.LEAVES)) return LEAF;
        Block block = state.getBlock();
        if (block == Blocks.VINE) return VINE;
        if (HANGING_PLANTS.contains(block)) return HANGING;
        if (GROUND_PLANTS.contains(block) || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS)) return GROUND;
        return NONE;
    }

    public static int classify(BlockState state, BlockPos pos, BlockAndTintGetter level) {
        int type = kind(state);
        if (level != null && pos != null) {
            if (type == GROUND && kind(level.getBlockState(pos.below())) == GROUND) return FREE_GROUND;
            if (type == HANGING && kind(level.getBlockState(pos.above())) == HANGING) return FREE_HANGING;
        }
        return type;
    }

    public static int flags(int type, float localY) {
        return switch (type) {
            case GROUND -> SodiumMaterialFlags.wind(SodiumMaterialFlags.WIND_GRASS, localY);
            case HANGING -> SodiumMaterialFlags.wind(SodiumMaterialFlags.WIND_GRASS, 1f - localY);
            case FREE_GROUND, FREE_HANGING -> SodiumMaterialFlags.wind(SodiumMaterialFlags.WIND_GRASS, 1f);
            case LEAF -> SodiumMaterialFlags.wind(SodiumMaterialFlags.WIND_LEAF, 1f);
            case VINE -> SodiumMaterialFlags.wind(SodiumMaterialFlags.WIND_VINE, 1f);
            default -> 0;
        };
    }
}
