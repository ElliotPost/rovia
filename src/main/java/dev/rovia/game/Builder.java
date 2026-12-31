package dev.rovia.game;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Block placing relative to a map's centre. Only blocks that differ are written. */
record Builder(ServerLevel level, BlockPos center) {
    void set(int x, int y, int z, BlockState state) {
        BlockPos pos = center.offset(x, y, z);
        if (level.getBlockState(pos) != state) {
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    void set(int x, int y, int z, Block block) {
        BlockState state = block.defaultBlockState();
        set(x, y, z, block instanceof LeavesBlock ? state.setValue(LeavesBlock.PERSISTENT, true) : state);
    }

    void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    set(x, y, z, block);
                }
            }
        }
    }
}
