package dev.rovia.game;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Eggs, from cheapest to rarest. Each earns coins while it sits in your nest. */
enum EggType {
    PEBBLE("Pebble Egg", 50, 1, Blocks.SMOOTH_STONE),
    MOSS("Moss Egg", 250, 4, Blocks.MOSS_BLOCK),
    EMBER("Ember Egg", 1_200, 15, Blocks.MAGMA_BLOCK),
    FROST("Frost Egg", 6_000, 60, Blocks.BLUE_ICE),
    STORM("Storm Egg", 30_000, 250, Blocks.AMETHYST_BLOCK),
    STAR("Star Egg", 150_000, 1_000, Blocks.GOLD_BLOCK);

    final String title;
    final long cost;
    final long income;
    final Block shell;

    EggType(String title, long cost, long income, Block shell) {
        this.title = title;
        this.cost = cost;
        this.income = income;
        this.shell = shell;
    }

    /** Common eggs turn up far more often than rare ones. */
    static EggType roll(double random) {
        double[] upTo = {0.45, 0.72, 0.87, 0.95, 0.99, 1.0};
        int i = 0;
        while (random > upTo[i]) {
            i++;
        }
        return values()[i];
    }
}
