package dev.rovia.game;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** The mech arena: a walled steel yard with stacked containers and reactor pylons. */
final class FoundryMap {
    static final int HALF = 60;

    static void build(ServerLevel level, BlockPos center) {
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                BlockPos floor = center.offset(x, 0, z);
                boolean edge = Math.abs(x) == HALF || Math.abs(z) == HALF;
                boolean hazard = Math.abs(x) >= HALF - 3 || Math.abs(z) >= HALF - 3;
                Block block = hazard ? ((x + z) / 2 % 2 == 0 ? Blocks.YELLOW_CONCRETE : Blocks.BLACK_CONCRETE)
                        : x % 9 == 0 || z % 9 == 0 ? Blocks.IRON_BLOCK
                        : x * x + z * z < 49 ? Blocks.POLISHED_BLACKSTONE : Blocks.DEEPSLATE_TILES;
                place(level, floor, block);
                if (edge) {
                    for (int y = 1; y <= 20; y++) {
                        place(level, floor.above(y), y <= 4 ? Blocks.POLISHED_DEEPSLATE
                                : y == 5 ? Blocks.SEA_LANTERN : Blocks.BARRIER);
                    }
                }
            }
        }
        // Containers: x, z, length, width, height, colour. Placed in mirrored pairs.
        Object[][] containers = {
            {10, 8, 7, 3, 3, Blocks.RED_TERRACOTTA}, {18, -6, 3, 8, 3, Blocks.CYAN_TERRACOTTA},
            {5, 20, 8, 3, 3, Blocks.ORANGE_TERRACOTTA}, {22, 22, 4, 4, 6, Blocks.GRAY_TERRACOTTA},
            {36, 4, 3, 9, 4, Blocks.BLUE_TERRACOTTA}, {8, 40, 9, 3, 4, Blocks.GREEN_TERRACOTTA},
            {42, 30, 5, 5, 8, Blocks.GRAY_TERRACOTTA}, {28, -44, 9, 3, 3, Blocks.RED_TERRACOTTA},
            {46, -20, 3, 7, 6, Blocks.ORANGE_TERRACOTTA}, {20, 46, 4, 4, 10, Blocks.LIGHT_GRAY_TERRACOTTA}};
        for (Object[] c : containers) {
            for (int side : new int[] {1, -1}) {
                for (int dx = 0; dx < (int) c[2]; dx++) {
                    for (int dz = 0; dz < (int) c[3]; dz++) {
                        for (int y = 1; y <= (int) c[4]; y++) {
                            place(level, center.offset(side * ((int) c[0] + dx), y, side * ((int) c[1] + dz)),
                                    y % 3 == 0 ? Blocks.IRON_BLOCK : (Block) c[5]);
                        }
                    }
                }
            }
        }
        // Two loading decks with ramps of single steps, which a mech can stride up.
        for (int side : new int[] {1, -1}) {
            for (int x = -10; x <= 10; x++) {
                for (int z = 30; z <= 38; z++) {
                    for (int y = 1; y <= 3; y++) {
                        place(level, center.offset(x, y, side * z), y == 3 ? Blocks.IRON_BLOCK : Blocks.POLISHED_DEEPSLATE);
                    }
                }
                for (int step = 1; step <= 2; step++) {
                    for (int y = 1; y <= 3 - step; y++) {
                        place(level, center.offset(x, y, side * (30 - step)), Blocks.SMOOTH_STONE);
                    }
                }
            }
        }
        // The dead reactor in the middle: a ring of columns to fight around.
        for (int[] column : new int[][] {{6, 0}, {-6, 0}, {0, 6}, {0, -6}}) {
            for (int y = 1; y <= 7; y++) {
                place(level, center.offset(column[0], y, column[1]),
                        y % 3 == 0 ? Blocks.OCHRE_FROGLIGHT : Blocks.POLISHED_BASALT);
            }
        }
        for (int[] pylon : new int[][] {{-18, 18}, {18, -18}, {0, 26}, {0, -46}, {44, 0}, {-44, 0}, {38, 44},
            {-38, -44}}) {
            for (int y = 1; y <= 14; y++) {
                place(level, center.offset(pylon[0], y, pylon[1]),
                        y % 4 == 0 ? Blocks.SEA_LANTERN : Blocks.CRYING_OBSIDIAN);
            }
        }
    }

    private static void place(ServerLevel level, BlockPos pos, Block block) {
        if (level.isEmptyBlock(pos)) {
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private FoundryMap() {}
}
