package dev.rovia.game;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Six nests around an egg market. Four are for players, two belong to sentries. */
final class HeistMap {
    static final int HALF_X = 32;
    static final int HALF_Z = 24;
    static final int PLOTS = 6;
    static final int PLAYER_PLOTS = 4;
    static final int PADS = 6;
    /** Nest centres, relative to the map centre. The last two are the sentry nests. */
    private static final int[][] CENTRES = {{-21, -15}, {0, -15}, {21, -15}, {0, 15}, {-21, 15}, {21, 15}};
    private static final Block[] FLOORS = {
        Blocks.LIGHT_BLUE_CONCRETE, Blocks.LIME_CONCRETE, Blocks.YELLOW_CONCRETE,
        Blocks.PINK_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.GRAY_CONCRETE
    };

    static BlockPos plot(int plot) {
        return Games.HEIST_CENTER.offset(CENTRES[plot][0], 0, CENTRES[plot][1]);
    }

    static boolean inPlot(int plot, double x, double y, double z) {
        BlockPos c = plot(plot);
        return Math.abs(x - c.getX() - 0.5) <= 7 && Math.abs(z - c.getZ() - 0.5) <= 7
                && y > c.getY() && y < c.getY() + 6;
    }

    static BlockPos pad(int plot, int pad) {
        return plot(plot).offset((pad % 3 - 1) * 4, 1, pad < 3 ? -2 : 2);
    }

    /** The block to stand on to shield a nest, on the side facing the market. */
    static BlockPos shieldButton(int plot) {
        return plot(plot).offset(0, 0, CENTRES[plot][1] < 0 ? 6 : -6);
    }

    static BlockPos pedestal(int stall) {
        return Games.HEIST_CENTER.offset((stall - 1) * 7, 2, 0);
    }

    static void build(ServerLevel level, BlockPos center) {
        for (int x = -HALF_X; x <= HALF_X; x++) {
            for (int z = -HALF_Z; z <= HALF_Z; z++) {
                BlockPos floor = center.offset(x, 0, z);
                place(level, floor, Math.abs(z) <= 3 ? Blocks.SMOOTH_SANDSTONE : Blocks.GRASS_BLOCK);
                if (Math.abs(x) == HALF_X || Math.abs(z) == HALF_Z) {
                    place(level, floor.above(), Blocks.STONE_BRICK_WALL);
                    for (int y = 2; y <= 12; y++) {
                        place(level, floor.above(y), Blocks.BARRIER);
                    }
                }
            }
        }
        for (int plot = 0; plot < PLOTS; plot++) {
            BlockPos c = plot(plot);
            for (int x = -7; x <= 7; x++) {
                for (int z = -7; z <= 7; z++) {
                    // The floor was just laid, so nests are painted over it.
                    level.setBlock(c.offset(x, 0, z), (Math.abs(x) == 7 || Math.abs(z) == 7
                            ? Blocks.WHITE_CONCRETE : FLOORS[plot]).defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            for (int pad = 0; pad < PADS; pad++) {
                level.setBlock(pad(plot, pad).below(), Blocks.HAY_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            if (plot < PLAYER_PLOTS) {
                level.setBlock(shieldButton(plot), Blocks.SEA_LANTERN.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        for (int stall = 0; stall < 3; stall++) {
            place(level, pedestal(stall).below(), Blocks.QUARTZ_PILLAR);
        }
        // Lamp posts along the market road.
        for (int x = -28; x <= 28; x += 14) {
            for (int z : new int[] {-4, 4}) {
                for (int y = 1; y <= 3; y++) {
                    place(level, center.offset(x, y, z), Blocks.DARK_OAK_FENCE);
                }
                place(level, center.offset(x, 4, z), Blocks.SEA_LANTERN);
            }
        }
    }

    private static void place(ServerLevel level, BlockPos pos, Block block) {
        if (level.isEmptyBlock(pos)) {
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private HeistMap() {}
}
