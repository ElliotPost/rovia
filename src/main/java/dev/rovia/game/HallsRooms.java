package dev.rovia.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Builds the rooms of Lantern Halls. Every room runs along x with its way in and way out on the
 * middle line; y is measured from the floor block and z from the middle.
 */
final class HallsRooms {
    enum Kind {
        CORRIDOR("The Passage"),
        CROSS("The Crossing"),
        LIBRARY("The Library"),
        DINING("The Dining Hall"),
        BEDROOM("The Quarters"),
        STORES("The Storeroom"),
        ZIGZAG("The Crooked Hall"),
        GALLERY("The Gallery"),
        BOILER("The Boiler Room"),
        ELEVATOR("The Elevator");

        final String title;

        Kind(String title) {
            this.title = title;
        }
    }

    static final int CEILING = 6;
    /** Every room is written this far to each side, so nothing of the last one shows through. */
    private static final int REACH = 13;

    static final class Room {
        Kind kind;
        int x0;
        int x1;
        /** Feet positions on top of which a drawer chest can stand. */
        final List<BlockPos> drawerSpots = new ArrayList<>();
        /** Ceiling lamps, which flicker when something is coming. */
        final List<BlockPos> lamps = new ArrayList<>();
    }

    private final ServerLevel level;
    private final Random random;
    private final Room room = new Room();
    private int half = 5;
    private int length;

    private HallsRooms(ServerLevel level, Random random) {
        this.level = level;
        this.random = random;
    }

    static BlockPos at(int x, int y, int z) {
        return new BlockPos(x, Games.HALLS_START.getY() + y, Games.HALLS_START.getZ() + z);
    }

    static Room build(ServerLevel level, Random random, Kind kind, int x0) {
        HallsRooms builder = new HallsRooms(level, random);
        builder.room.kind = kind;
        builder.room.x0 = x0;
        builder.make(kind);
        return builder.room;
    }

    private void make(Kind kind) {
        length = switch (kind) {
            case ELEVATOR -> 22;
            case CROSS, LIBRARY, ZIGZAG -> 18 + random.nextInt(4);
            default -> 13 + random.nextInt(6);
        };
        half = switch (kind) {
            case ELEVATOR -> 10;
            case LIBRARY, DINING, STORES -> 7;
            case CROSS -> 3;
            default -> 5;
        };
        room.x1 = room.x0 + length;
        shell(kind);
        switch (kind) {
            case CORRIDOR -> corridor();
            case CROSS -> cross();
            case LIBRARY -> library();
            case DINING -> dining();
            case BEDROOM -> bedroom();
            case STORES -> stores();
            case ZIGZAG -> zigzag();
            case GALLERY -> gallery();
            case BOILER -> boiler();
            case ELEVATOR -> elevator();
        }
        // A chest of drawers only goes where nothing else was put.
        room.drawerSpots.removeIf(spot -> !level.getBlockState(spot).isAir());
        lamps();
        if (kind != Kind.ELEVATOR) {
            BlockState door = Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
            level.setBlock(at(room.x1, 1, 0), door, Block.UPDATE_CLIENTS);
            level.setBlock(at(room.x1, 2, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
        }
    }

    private void set(int x, int y, int z, Block block) {
        level.setBlock(at(room.x0 + x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    set(x, y, z, block);
                }
            }
        }
    }

    private void shell(Kind kind) {
        Block floor = switch (kind) {
            case LIBRARY, BEDROOM -> Blocks.SPRUCE_PLANKS;
            case BOILER, ELEVATOR -> Blocks.POLISHED_DEEPSLATE;
            case GALLERY -> Blocks.POLISHED_BLACKSTONE;
            default -> Blocks.DARK_OAK_PLANKS;
        };
        Block wall = switch (kind) {
            case BOILER -> Blocks.BRICKS;
            case STORES -> Blocks.COBBLED_DEEPSLATE;
            case ELEVATOR -> Blocks.DEEPSLATE_TILES;
            case GALLERY -> Blocks.MANGROVE_PLANKS;
            default -> Blocks.DEEPSLATE_BRICKS;
        };
        for (int x = 0; x <= length; x++) {
            for (int z = -REACH; z <= REACH; z++) {
                boolean open = x > 0 && x < length && Math.abs(z) < half;
                for (int y = 0; y <= CEILING; y++) {
                    Block block = y == 0 ? (Math.abs(z) <= 1 ? Blocks.RED_TERRACOTTA : floor)
                            : y == CEILING ? Blocks.DARK_OAK_PLANKS
                            : open ? Blocks.AIR
                            : x == 0 || x == length ? Blocks.DARK_OAK_PLANKS
                            : x % 4 == 0 ? Blocks.STRIPPED_DARK_OAK_LOG : wall;
                    set(x, y, z, block);
                }
            }
        }
    }

    /** A barrel to climb on when the floor floods, with room beside it for a drawer chest. */
    private void perch(int x, int z) {
        set(x, 1, z, Blocks.BARREL);
    }

    private void drawer(int x, int z) {
        room.drawerSpots.add(at(room.x0 + x, 1, z));
    }

    /** A nook to stand in while the Usher passes. Its open face looks toward the middle. */
    private void wardrobe(int x, int z) {
        int back = z + Integer.signum(z);
        for (int y = 1; y <= 3; y++) {
            set(x - 1, y, z, Blocks.SPRUCE_PLANKS);
            set(x + 1, y, z, Blocks.SPRUCE_PLANKS);
            set(x, y, back, Blocks.SPRUCE_PLANKS);
        }
        set(x, 3, z, Blocks.SPRUCE_PLANKS);
        set(x, 0, z, Blocks.BLACK_WOOL);
    }

    private void corridor() {
        for (int x = 3; x < length - 2; x += 4) {
            int side = random.nextBoolean() ? 1 : -1;
            perch(x, side * 3);
            drawer(x + 1, side * 4);
            drawer(x, -side * 4);
        }
        wardrobe(length / 2, random.nextBoolean() ? 3 : -3);
    }

    private void cross() {
        int mid = length / 2;
        // Two side passages ending in dead ends.
        for (int side = -1; side <= 1; side += 2) {
            for (int x = mid - 2; x <= mid + 2; x++) {
                for (int z = 3; z <= 11; z++) {
                    fill(x, 1, side * z, x, CEILING - 1, side * z, Blocks.AIR);
                }
            }
            drawer(mid - 2, side * 11);
            drawer(mid + 2, side * 11);
            drawer(mid + 2, side * 7);
            perch(mid - 2, side * 6);
            room.lamps.add(at(room.x0 + mid, CEILING - 1, side * 8));
        }
        wardrobe(mid, random.nextBoolean() ? 11 : -11);
        perch(3, 2);
        perch(length - 3, -2);
        drawer(4, -2);
    }

    private void library() {
        for (int x = 4; x < length - 2; x += 3) {
            boolean left = (x / 3) % 2 == 0;
            fill(x, 1, left ? -6 : -1, x, 3, left ? 1 : 6, Blocks.BOOKSHELF);
            int gap = (left ? -1 : 1) * (2 + random.nextInt(3));
            fill(x, 1, gap, x, 3, gap, Blocks.AIR);
            perch(x + 1, left ? -5 : 5);
            drawer(x + 1, left ? -3 : 3);
            drawer(x + 1, left ? 6 : -6);
        }
        wardrobe(length - 2, 5);
        wardrobe(2, -5);
    }

    private void dining() {
        for (int x = 4; x < length - 3; x++) {
            set(x, 1, -3, Blocks.DARK_OAK_SLAB);
            set(x, 1, 3, Blocks.DARK_OAK_SLAB);
            if (x % 3 == 0) {
                set(x, 2, -3, Blocks.CANDLE);
                set(x, 2, 3, Blocks.CAKE);
            }
        }
        perch(3, -3);
        perch(length - 3, 3);
        for (int x = 2; x < length - 1; x += 4) {
            drawer(x, -6);
            drawer(x + 1, 6);
        }
        wardrobe(length / 2, -5);
        wardrobe(length / 2, 5);
    }

    private void bedroom() {
        for (int x = 2; x < length - 3; x += 4) {
            for (int side = -1; side <= 1; side += 2) {
                set(x, 1, side * 4, Blocks.RED_WOOL);
                set(x + 1, 1, side * 4, Blocks.WHITE_WOOL);
                drawer(x + 2, side * 4);
            }
        }
        wardrobe(length - 3, random.nextBoolean() ? 3 : -3);
        wardrobe(4, random.nextBoolean() ? 2 : -2);
    }

    private void stores() {
        for (int x = 3; x < length - 2; x += 2) {
            for (int z = -6; z <= 6; z += 3) {
                if (Math.abs(z) > 1 && random.nextInt(3) != 0) {
                    int tall = 1 + random.nextInt(3);
                    fill(x, 1, z, x, tall, z, random.nextBoolean() ? Blocks.BARREL : Blocks.COMPOSTER);
                    if (random.nextBoolean()) {
                        drawer(x + 1, z);
                    }
                }
            }
        }
        perch(3, 2);
        perch(length - 3, -2);
        drawer(length - 2, -6);
        drawer(2, 6);
        wardrobe(length / 2, random.nextBoolean() ? 5 : -5);
    }

    private void zigzag() {
        int side = random.nextBoolean() ? 1 : -1;
        for (int x = 4; x < length - 3; x += 4) {
            fill(x, 1, side > 0 ? -4 : -1, x, CEILING - 1, side > 0 ? 1 : 4, Blocks.DEEPSLATE_BRICKS);
            drawer(x - 1, -side * 4);
            drawer(x + 1, -side * 4);
            perch(x + 2, side * 3);
            side = -side;
        }
        wardrobe(2, random.nextBoolean() ? 3 : -3);
        wardrobe(length - 2, random.nextBoolean() ? 3 : -3);
    }

    private void gallery() {
        Block[] art = {Blocks.PURPLE_GLAZED_TERRACOTTA, Blocks.CYAN_GLAZED_TERRACOTTA, Blocks.BROWN_GLAZED_TERRACOTTA,
            Blocks.GRAY_GLAZED_TERRACOTTA};
        for (int x = 2; x < length - 2; x += 3) {
            for (int side = -1; side <= 1; side += 2) {
                fill(x, 2, side * 5, x + 1, 3, side * 5, art[random.nextInt(art.length)]);
                drawer(x, side * 4);
            }
        }
        for (int x = 5; x < length - 3; x += 5) {
            fill(x, 1, -2, x, CEILING - 1, -2, Blocks.QUARTZ_PILLAR);
            fill(x, 1, 2, x, CEILING - 1, 2, Blocks.QUARTZ_PILLAR);
        }
        perch(3, 3);
        perch(length - 3, -3);
        wardrobe(length / 2, random.nextBoolean() ? 3 : -3);
    }

    private void boiler() {
        for (int x = 3; x < length - 3; x += 4) {
            int side = random.nextBoolean() ? 1 : -1;
            fill(x, 1, side * 3, x + 1, 2, side * 4, Blocks.BLAST_FURNACE);
            fill(x, 3, side * 3, x, CEILING - 1, side * 3, Blocks.IRON_BARS);
            perch(x + 2, side * 3);
            drawer(x, -side * 4);
            drawer(x + 2, -side * 4);
        }
        wardrobe(length - 2, random.nextBoolean() ? 3 : -3);
    }

    private void elevator() {
        // The car beyond the far wall, shut behind iron until the power is back.
        fill(length + 1, 0, -2, length + 4, 4, 2, Blocks.IRON_BLOCK);
        fill(length + 1, 1, -1, length + 3, 3, 1, Blocks.AIR);
        fill(length, 1, -1, length, 3, 1, Blocks.IRON_BLOCK);
        fill(length, 4, -2, length, 4, 2, Blocks.GOLD_BLOCK);
        for (int x = 4; x < length - 3; x += 5) {
            fill(x, 1, -5, x, CEILING - 1, -5, Blocks.IRON_BARS);
            fill(x, 1, 5, x, CEILING - 1, 5, Blocks.IRON_BARS);
            perch(x + 1, -5);
            perch(x + 1, 5);
        }
        for (int x = 3; x < length - 2; x += 3) {
            drawer(x, -9);
            drawer(x + 1, 9);
        }
        wardrobe(8, -8);
        wardrobe(8, 8);
        wardrobe(15, -8);
        wardrobe(15, 8);
    }

    private void lamps() {
        for (int x = 3; x < length - 1; x += 6) {
            room.lamps.add(at(room.x0 + x, CEILING - 1, 0));
        }
        room.lamps.forEach(pos -> level.setBlock(pos, lamp(), Block.UPDATE_CLIENTS));
    }

    static BlockState lamp() {
        return Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
    }
}
