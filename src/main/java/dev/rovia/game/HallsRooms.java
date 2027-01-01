package dev.rovia.game;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;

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
        CHAPEL("The Chapel"),
        GREENHOUSE("The Glasshouse"),
        INFIRMARY("The Sickroom"),
        KITCHEN("The Kitchens"),
        STUDY("The Study"),
        BALLROOM("The Ballroom"),
        CELLAR("The Flooded Cellar"),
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
            case LIBRARY, DINING, STORES, CHAPEL, GREENHOUSE, KITCHEN, BALLROOM -> 7;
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
            case CHAPEL -> chapel();
            case GREENHOUSE -> greenhouse();
            case INFIRMARY -> infirmary();
            case KITCHEN -> kitchen();
            case STUDY -> study();
            case BALLROOM -> ballroom();
            case CELLAR -> cellar();
            case ELEVATOR -> elevator();
        }
        trim(kind);
        // A chest of drawers only goes where nothing else was put.
        // It must also be somewhere you can walk up to, or a key in it could never be had.
        Set<BlockPos> walkable = walkable();
        Set<BlockPos> seen = new HashSet<>();
        room.drawerSpots.removeIf(spot -> !level.getBlockState(spot).isAir() || !seen.add(spot)
                || Direction.Plane.HORIZONTAL.stream().noneMatch(side -> walkable.contains(spot.relative(side))));
        lamps();
        if (kind != Kind.ELEVATOR) {
            BlockState door = Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
            level.setBlock(at(room.x1, 1, 0), door, Block.UPDATE_CLIENTS);
            level.setBlock(at(room.x1, 2, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
        }
    }

    /** Floor cells reachable from the way in, stepping over anything one block high. */
    private Set<BlockPos> walkable() {
        Set<BlockPos> found = new HashSet<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        next.add(at(room.x0 + 1, 1, 0));
        while (!next.isEmpty()) {
            BlockPos cell = next.poll();
            boolean inside = cell.getX() > room.x0 && cell.getX() < room.x1
                    && Math.abs(cell.getZ() - Games.HALLS_START.getZ()) <= REACH;
            // Either the cell is clear to walk through, or it is one block to climb over.
            if (inside && clear(cell.above()) && (clear(cell) || clear(cell.above(2))) && found.add(cell)) {
                Direction.Plane.HORIZONTAL.forEach(side -> next.add(cell.relative(side)));
            }
        }
        // Only cells you stand in at floor level can be searched from.
        found.removeIf(cell -> !clear(cell));
        return found;
    }

    private boolean clear(BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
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
            case LIBRARY, BEDROOM, STUDY -> Blocks.SPRUCE_PLANKS;
            case CHAPEL -> Blocks.POLISHED_ANDESITE;
            case GREENHOUSE -> Blocks.MOSS_BLOCK;
            case INFIRMARY -> Blocks.SMOOTH_STONE;
            case KITCHEN, CELLAR -> Blocks.STONE_BRICKS;
            case BALLROOM -> Blocks.POLISHED_BLACKSTONE;
            case BOILER, ELEVATOR -> Blocks.POLISHED_DEEPSLATE;
            case GALLERY -> Blocks.POLISHED_BLACKSTONE;
            default -> Blocks.DARK_OAK_PLANKS;
        };
        Block wall = switch (kind) {
            case BOILER -> Blocks.BRICKS;
            case STORES -> Blocks.COBBLED_DEEPSLATE;
            case ELEVATOR -> Blocks.DEEPSLATE_TILES;
            case GALLERY -> Blocks.MANGROVE_PLANKS;
            case CHAPEL, KITCHEN -> Blocks.STONE_BRICKS;
            case GREENHOUSE, CELLAR -> Blocks.MOSSY_STONE_BRICKS;
            case INFIRMARY -> Blocks.CALCITE;
            case STUDY, BALLROOM -> Blocks.CRIMSON_PLANKS;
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

    /** Panelling, cornices, ceiling beams, sconces and a frame round each door. */
    private void trim(Kind kind) {
        if (kind == Kind.ELEVATOR) {
            return;
        }
        boolean panelled = kind != Kind.BOILER && kind != Kind.STORES && kind != Kind.CELLAR
                && kind != Kind.GREENHOUSE;
        for (int x = 1; x < length; x++) {
            if (x % 4 == 0) {
                for (int z = -half + 1; z < half; z++) {
                    level.setBlock(at(room.x0 + x, CEILING, z), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState()
                            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z), Block.UPDATE_CLIENTS);
                }
            }
            for (int side = -1; side <= 1; side += 2) {
                BlockPos wall = at(room.x0 + x, 1, side * half);
                if (level.getBlockState(wall).isAir()) {
                    continue;
                }
                if (panelled && x % 4 != 0) {
                    level.setBlock(wall, Blocks.DARK_OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                BlockPos cornice = at(room.x0 + x, CEILING - 1, side * (half - 1));
                if (level.getBlockState(cornice).isAir()) {
                    level.setBlock(cornice, Blocks.DARK_OAK_STAIRS.defaultBlockState()
                            .setValue(StairBlock.HALF, Half.TOP)
                            .setValue(StairBlock.FACING, side > 0 ? Direction.SOUTH : Direction.NORTH),
                            Block.UPDATE_CLIENTS);
                }
                if (x % 4 == 2 && !level.getBlockState(at(room.x0 + x, 3, side * half)).isAir()) {
                    BlockPos sconce = at(room.x0 + x, 3, side * (half - 1));
                    if (level.getBlockState(sconce).isAir()) {
                        level.setBlock(sconce, Blocks.SOUL_WALL_TORCH.defaultBlockState()
                                .setValue(WallTorchBlock.FACING, side > 0 ? Direction.NORTH : Direction.SOUTH),
                                Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
        for (int x : new int[] {0, length}) {
            fill(x, 1, -1, x, 3, -1, Blocks.STRIPPED_SPRUCE_LOG);
            fill(x, 1, 1, x, 3, 1, Blocks.STRIPPED_SPRUCE_LOG);
            set(x, 3, 0, Blocks.GILDED_BLACKSTONE);
        }
    }

    private void chapel() {
        for (int x = 3; x < length - 4; x += 2) {
            for (int side = -1; side <= 1; side += 2) {
                for (int z = 2; z <= 4; z++) {
                    level.setBlock(at(room.x0 + x, 1, side * z), Blocks.DARK_OAK_STAIRS.defaultBlockState()
                            .setValue(StairBlock.FACING, Direction.WEST), Block.UPDATE_CLIENTS);
                }
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            fill(length - 2, 1, side * 2, length - 2, 1, side * 4, Blocks.SMOOTH_QUARTZ);
            set(length - 2, 2, side * 2, Blocks.CANDLE);
            set(length - 2, 2, side * 4, Blocks.CANDLE);
            for (int x = 3; x < length - 2; x += 4) {
                fill(x, 2, side * 7, x, 4, side * 7,
                        random.nextBoolean() ? Blocks.PURPLE_STAINED_GLASS : Blocks.RED_STAINED_GLASS);
                drawer(x + 1, side * 6);
            }
        }
        perch(2, -3);
        perch(length - 4, 5);
        wardrobe(length / 2, -6);
        wardrobe(length / 2, 6);
    }

    private void greenhouse() {
        Block[] plants = {Blocks.AZALEA, Blocks.FLOWERING_AZALEA, Blocks.FERN, Blocks.DEAD_BUSH};
        for (int x = 3; x < length - 2; x += 3) {
            for (int side = -1; side <= 1; side += 2) {
                for (int z = 3; z <= 4; z++) {
                    set(x, 1, side * z, Blocks.ROOTED_DIRT);
                    set(x, 2, side * z, plants[random.nextInt(plants.length)]);
                }
                if (random.nextInt(3) == 0) {
                    fill(x, 1, side * 6, x, 4, side * 6, Blocks.OAK_LOG);
                    fill(x, 5, side * 5, x, 5, side * 6, Blocks.OAK_LEAVES);
                }
                drawer(x + 1, side * 5);
            }
            set(x, CEILING, -2, Blocks.TINTED_GLASS);
            set(x, CEILING, 2, Blocks.TINTED_GLASS);
        }
        perch(2, 3);
        perch(length - 3, -3);
        wardrobe(length / 2 + 1, random.nextBoolean() ? 5 : -5);
        wardrobe(4, random.nextBoolean() ? 2 : -2);
    }

    private void infirmary() {
        for (int x = 2; x < length - 3; x += 4) {
            for (int side = -1; side <= 1; side += 2) {
                set(x, 1, side * 4, Blocks.LIGHT_GRAY_WOOL);
                set(x, 1, side * 3, Blocks.WHITE_WOOL);
                fill(x + 2, 1, side * 3, x + 2, 3, side * 4, Blocks.IRON_BARS);
                drawer(x + 1, side * 4);
            }
        }
        set(length - 2, 1, 4, Blocks.CAULDRON);
        set(length - 2, 1, -4, Blocks.BREWING_STAND);
        perch(3, 2);
        perch(length - 3, -2);
        wardrobe(length - 3, random.nextBoolean() ? 3 : -3);
    }

    private void kitchen() {
        Block[] counter = {Blocks.SMOKER, Blocks.CRAFTING_TABLE, Blocks.SMOOTH_STONE, Blocks.CAULDRON,
            Blocks.FURNACE};
        for (int x = 2; x < length - 1; x++) {
            for (int side = -1; side <= 1; side += 2) {
                if (x % 5 != 0) {
                    set(x, 1, side * 6, counter[random.nextInt(counter.length)]);
                }
            }
        }
        for (int x = 4; x < length - 3; x += 4) {
            for (int side = -1; side <= 1; side += 2) {
                fill(x, 1, side * 3, x + 1, 1, side * 3, Blocks.STRIPPED_SPRUCE_LOG);
                set(x, 2, side * 3, random.nextBoolean() ? Blocks.CAKE : Blocks.CANDLE);
                drawer(x + 2, side * 3);
                drawer(x, side * 5);
            }
        }
        drawer(2, 4);
        drawer(length - 2, -4);
        perch(3, -3);
        perch(length - 3, 3);
        wardrobe(length / 2, random.nextBoolean() ? 5 : -5);
        wardrobe(3, random.nextBoolean() ? 5 : -5);
    }

    private void study() {
        for (int x = 2; x < length - 1; x++) {
            if (x % 4 != 2) {
                fill(x, 1, -4, x, 3, -4, Blocks.BOOKSHELF);
                fill(x, 1, 4, x, 3, 4, Blocks.BOOKSHELF);
            } else {
                drawer(x, -4);
                drawer(x, 4);
            }
        }
        for (int x = 4; x < length - 3; x += 5) {
            int side = random.nextBoolean() ? 2 : -2;
            set(x, 1, side, Blocks.LECTERN);
            set(x + 1, 1, side, Blocks.DARK_OAK_SLAB);
            drawer(x + 1, -side);
            perch(x, side > 0 ? -3 : 3);
        }
        wardrobe(length / 2, random.nextBoolean() ? 3 : -3);
    }

    private void ballroom() {
        for (int x = 1; x < length; x++) {
            for (int z = -6; z <= 6; z++) {
                if (Math.abs(z) > 1 && (x + z & 1) == 0) {
                    set(x, 0, z, Blocks.SMOOTH_QUARTZ);
                }
            }
        }
        for (int x = 5; x < length - 3; x += 5) {
            // A chandelier either side of the middle line.
            for (int side = -1; side <= 1; side += 2) {
                set(x, 5, side * 3, Blocks.DARK_OAK_FENCE);
                set(x, 4, side * 3, Blocks.SHROOMLIGHT);
            }
        }
        for (int x = 3; x < length - 2; x += 6) {
            fill(x, 1, -5, x, CEILING - 1, -5, Blocks.QUARTZ_PILLAR);
            fill(x, 1, 5, x, CEILING - 1, 5, Blocks.QUARTZ_PILLAR);
        }
        // The grand piano nobody plays.
        int side = random.nextBoolean() ? 1 : -1;
        fill(length - 4, 1, side * 3, length - 3, 1, side * 4, Blocks.BLACK_CONCRETE);
        set(length - 5, 1, side * 3, Blocks.QUARTZ_SLAB);
        for (int x = 2; x < length - 1; x += 3) {
            drawer(x, -6);
            drawer(x + 1, 6);
        }
        perch(2, 4);
        perch(length - 2, -side * 3);
        wardrobe(length / 2, -5);
        wardrobe(length / 2, 5);
    }

    private void cellar() {
        for (int x = 1; x < length; x++) {
            for (int z = -4; z <= 4; z++) {
                if (random.nextInt(4) == 0) {
                    set(x, 0, z, Blocks.BLUE_STAINED_GLASS);
                }
            }
        }
        for (int x = 3; x < length - 2; x += 3) {
            for (int side = -1; side <= 1; side += 2) {
                fill(x, 1, side * 3, x, 1 + random.nextInt(2), side * 4, Blocks.BARREL);
                if (random.nextBoolean()) {
                    set(x, CEILING - 1, side * 3, Blocks.COBWEB);
                }
                drawer(x + 1, side * 4);
            }
        }
        perch(2, -2);
        perch(length - 2, 2);
        wardrobe(length / 2, random.nextBoolean() ? 3 : -3);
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
