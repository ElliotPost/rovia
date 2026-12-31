package dev.rovia.game;

import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A floating city battleground: an open plaza where two roads cross, damaged tower blocks,
 * a park, rubble and hills around the edge. Only fills air.
 */
final class Arena {
    private static final int RADIUS = 52;
    private static final int WALL_HEIGHT = 34;
    private static final int PLAZA = 15;
    /** x, z, width, depth, height, style. The fourth quarter is left as a park. */
    private static final int[][] BUILDINGS = {
        {-36, -36, 13, 11, 18, 0}, {-19, -35, 9, 9, 10, 1}, {-35, -20, 10, 9, 13, 2},
        {23, -36, 12, 12, 23, 1}, {10, -33, 8, 8, 9, 2}, {25, -19, 11, 9, 14, 0},
        {-36, 22, 11, 13, 15, 2}, {-20, 27, 10, 9, 9, 0}
    };
    private static final Block[] WALLS = {Blocks.WHITE_CONCRETE, Blocks.BRICKS, Blocks.LIGHT_GRAY_CONCRETE};
    /** x, z, height of each hill. */
    private static final int[][] HILLS = {{47, 44, 14}, {-47, -48, 11}, {46, -47, 9}, {-48, 46, 12}};

    static void build(ServerLevel level, BlockPos center) {
        Random random = new Random(11);
        ground(level, center, random);
        for (int[] b : BUILDINGS) {
            building(level, center.offset(b[0], 1, b[1]), b[2], b[3], b[4], WALLS[b[5]], random);
        }
        for (int i = 0, planted = 0; i < 300 && planted < 22; i++) {
            int x = 9 + random.nextInt(34);
            int z = 9 + random.nextInt(34);
            if (x * x + z * z > PLAZA * PLAZA * 2) {
                tree(level, center.offset(x, 1, z), 4 + random.nextInt(3));
                planted++;
            }
        }
        // Street lamps along both roads.
        for (int d = PLAZA + 3; d < RADIUS - 4; d += 9) {
            for (int[] at : new int[][] {{d, 5}, {-d, -5}, {5, -d}, {-5, d}}) {
                for (int y = 1; y <= 4; y++) {
                    place(level, center.offset(at[0], y, at[1]), Blocks.IRON_BARS);
                }
                place(level, center.offset(at[0], 5, at[1]), Blocks.SEA_LANTERN);
            }
        }
        // Rubble heaps thrown across the streets.
        for (int heap = 0; heap < 16; heap++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = PLAZA + 3 + random.nextInt(14);
            BlockPos base = center.offset((int) (Math.cos(angle) * distance), 1, (int) (Math.sin(angle) * distance));
            for (int i = 0; i < 9; i++) {
                BlockPos pos = base.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1);
                while (!level.isEmptyBlock(pos) && pos.getY() < base.getY() + 2) {
                    pos = pos.above();
                }
                place(level, pos, random.nextBoolean() ? Blocks.COBBLESTONE : Blocks.CRACKED_STONE_BRICKS);
            }
        }
    }

    private static void ground(ServerLevel level, BlockPos center, Random random) {
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                BlockPos floor = center.offset(x, 0, z);
                boolean road = Math.abs(x) <= 4 || Math.abs(z) <= 4;
                double fromMiddle = Math.hypot(x, z);
                Block block;
                if (fromMiddle <= PLAZA) {
                    block = (int) fromMiddle % 5 == 0 ? Blocks.POLISHED_ANDESITE
                            : random.nextInt(12) == 0 ? Blocks.ANDESITE : Blocks.SMOOTH_STONE;
                } else if (road) {
                    boolean dash = (x == 0 && z % 6 < 0 || x == 0 && z % 6 > 2) || (z == 0 && Math.abs(x) % 6 > 2);
                    block = dash ? Blocks.WHITE_CONCRETE : Blocks.GRAY_CONCRETE;
                } else if (x > 0 && z > 0) {
                    block = Blocks.GRASS_BLOCK;
                } else {
                    block = Math.abs(x) <= 6 || Math.abs(z) <= 6 ? Blocks.SMOOTH_STONE : Blocks.STONE;
                }
                place(level, floor.below(), Blocks.STONE);
                place(level, floor, block);
                int hill = 0;
                for (int[] h : HILLS) {
                    hill = Math.max(hill, (int) Math.round(h[2] - Math.hypot(x - h[0], z - h[1])));
                }
                for (int y = 1; y <= hill; y++) {
                    place(level, floor.above(y), y == hill ? Blocks.GRASS_BLOCK : Blocks.STONE);
                }
                if (Math.abs(x) == RADIUS || Math.abs(z) == RADIUS) {
                    for (int y = hill + 1; y <= WALL_HEIGHT; y++) {
                        place(level, floor.above(y), y == 1 ? Blocks.STONE_BRICK_WALL : Blocks.BARRIER);
                    }
                }
            }
        }
    }

    /** A hollow block of floors and windows with its top broken away. */
    private static void building(ServerLevel level, BlockPos base, int width, int depth, int height, Block wall,
                                 Random random) {
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                boolean outside = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                // One corner has collapsed further than the rest.
                int top = height - Math.max(0, 7 - (x + z)) - random.nextInt(3);
                for (int y = 0; y < top; y++) {
                    boolean floor = y % 4 == 3;
                    boolean corner = (x == 0 || x == width - 1) && (z == 0 || z == depth - 1);
                    boolean window = !corner && (y % 4 == 1 || y % 4 == 2) && (x + z) % 3 != 0;
                    boolean door = y < 3 && z == depth - 1 && Math.abs(x - width / 2) <= 1;
                    if (outside && !door) {
                        place(level, base.offset(x, y, z), corner || floor ? Blocks.POLISHED_ANDESITE
                                : window ? Blocks.LIGHT_BLUE_STAINED_GLASS : wall);
                    } else if (floor) {
                        place(level, base.offset(x, y, z), Blocks.SMOOTH_STONE);
                    }
                }
            }
        }
    }

    private static void tree(ServerLevel level, BlockPos base, int trunk) {
        BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int y = trunk - 2; y <= trunk + 1; y++) {
            int r = y < trunk ? 2 : 1;
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    BlockPos pos = base.offset(x, y, z);
                    if (Math.abs(x) + Math.abs(z) < r * 2 && level.isEmptyBlock(pos)) {
                        level.setBlock(pos, leaves, Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
        for (int y = 0; y < trunk; y++) {
            level.setBlock(base.above(y), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static void place(ServerLevel level, BlockPos pos, Block block) {
        if (level.isEmptyBlock(pos)) {
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private Arena() {}
}
