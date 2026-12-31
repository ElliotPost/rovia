package dev.rovia.game;

import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A floating grass arena with mountains, trees and trash cans. Only fills air. */
final class Arena {
    private static final int RADIUS = 48;
    private static final int WALL_HEIGHT = 24;
    /** x, z, height. Mountains sit in the corners and on two sides. */
    private static final int[][] PEAKS = {
        {-34, -34, 18}, {35, -33, 15}, {-33, 34, 14}, {34, 35, 19}, {0, -40, 11}, {-2, 41, 10}
    };

    static void build(ServerLevel level, BlockPos center) {
        Random random = new Random(7);
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                BlockPos floor = center.offset(x, 0, z);
                place(level, floor.below(), Blocks.STONE);
                place(level, floor, Blocks.GRASS_BLOCK);
                int height = mountainHeight(x, z);
                for (int y = 1; y <= height; y++) {
                    Block block = y > 13 ? Blocks.SNOW_BLOCK : y == height && y < 8 ? Blocks.GRASS_BLOCK : Blocks.STONE;
                    place(level, floor.above(y), block);
                }
                if (Math.abs(x) == RADIUS || Math.abs(z) == RADIUS) {
                    // An invisible wall keeps launched fighters from falling off.
                    for (int y = height + 1; y <= WALL_HEIGHT; y++) {
                        place(level, floor.above(y), y == 1 ? Blocks.DEEPSLATE_BRICK_WALL : Blocks.BARRIER);
                    }
                }
            }
        }
        for (int i = 0, planted = 0; i < 400 && planted < 45; i++) {
            int x = random.nextInt(RADIUS * 2 - 8) - RADIUS + 4;
            int z = random.nextInt(RADIUS * 2 - 8) - RADIUS + 4;
            // Leave the middle open for fighting.
            if (x * x + z * z > 18 * 18 && mountainHeight(x, z) == 0) {
                tree(level, center.offset(x, 1, z), 4 + random.nextInt(3));
                planted++;
            }
        }
        for (int i = 0; i < 6; i++) {
            double angle = Math.PI * 2 * i / 6 + 0.5;
            TrashCans.spawn(level, center.getX() + 0.5 + Math.cos(angle) * 11, center.getY() + 1,
                    center.getZ() + 0.5 + Math.sin(angle) * 11);
        }
    }

    private static int mountainHeight(int x, int z) {
        int height = 0;
        for (int[] peak : PEAKS) {
            double distance = Math.hypot(x - peak[0], z - peak[1]);
            height = Math.max(height, (int) Math.round(peak[2] - distance * 1.1));
        }
        return height;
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
