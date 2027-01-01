package dev.rovia.game;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Driftworks: buy materials, build on to your raft at the dock, then ride it down the river past
 * rocks, gates and cannons to the treasure. Every player has a lane of their own.
 */
public final class Driftworks {
    static final BlockPos ORIGIN = new BlockPos(3000, 120, 600);
    private static final int LANE_GAP = 40;
    private static final int LENGTH = 250;
    private static final int FINISH = 236;

    private enum Material {
        PLANK("Planks", Blocks.OAK_PLANKS, Items.OAK_PLANKS, 2, 1, 1, 5, 25),
        BARREL("Floats", Blocks.BARREL, Items.BARREL, 5, 1, 1, 2, 40),
        STONE("Stone", Blocks.STONE_BRICKS, Items.STONE_BRICKS, 1, 2, 3, 5, 60),
        IRON("Iron plate", Blocks.IRON_BLOCK, Items.IRON_BLOCK, 0, 2, 6, 3, 120),
        SAIL("Sail cloth", Blocks.WHITE_WOOL, Items.WHITE_WOOL, 1, 1, 1, 2, 50),
        RUDDER("Rudder", Blocks.DARK_OAK_PLANKS, Items.DARK_OAK_TRAPDOOR, 1, 1, 2, 1, 40);

        final String title;
        final Block block;
        final Item item;
        final int lift;
        final int weight;
        final int toughness;
        final int pack;
        final int price;

        Material(String title, Block block, Item item, int lift, int weight, int toughness, int pack, int price) {
            this.title = title;
            this.block = block;
            this.item = item;
            this.lift = lift;
            this.weight = weight;
            this.toughness = toughness;
            this.pack = pack;
            this.price = price;
        }
    }

    /** One block of a boat under way, placed relative to where the boat started. */
    private static final class Piece {
        int[] at;
        Material material;
        int health;
        Display.BlockDisplay display;
        BlockPos lastHit;
    }

    private static final class Shot {
        Display.BlockDisplay ball;
        Vec3 at;
        Vec3 step;
        int life;
    }

    private static final class Captain {
        int lane;
        boolean sailing;
        final List<Piece> pieces = new ArrayList<>();
        final List<Shot> shots = new ArrayList<>();
        Display.BlockDisplay seat;
        Vec3 seatOffset;
        double travelled;
        double drift;
        double sunk;
        long endsAt;
        long startedAt;
    }

    private static final Random RANDOM = new Random();
    private static final Map<UUID, Captain> PLAYERS = new HashMap<>();
    private static final Map<Interaction, Integer> STALL = new HashMap<>();
    private static final List<Entity> SIGNS = new ArrayList<>();
    private static long now;

    public static boolean isPlaying(Entity entity) {
        return PLAYERS.containsKey(entity.getUUID());
    }

    static void join(ServerPlayer player, ServerLevel level) {
        Captain captain = PLAYERS.get(player.getUUID());
        if (captain == null) {
            captain = new Captain();
            captain.lane = freeLane();
            PLAYERS.put(player.getUUID(), captain);
        }
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        if (data.boat == null) {
            starterRaft(data);
        }
        if (Eternal.in(player)) {
            java.util.Arrays.fill(data.boatStock, 999);
        }
        Builder map = map(level, captain);
        buildRiver(map, captain.lane);
        buildDock(map);
        showBoat(map, data);
        sendToDock(player, level);
        giveTools(player);
        player.sendSystemMessage(Component.literal("Driftworks. Right click with a material to add it to your raft,"
                + " left click a raft block to take it back. Click the stalls behind you to buy more and the"
                + " LAUNCH post to sail. Steer with left and right."));
    }

    private static void starterRaft(SaveData.PlayerData data) {
        data.boat = new ArrayList<>();
        for (int x = 4; x <= 8; x++) {
            for (int z = -1; z <= 1; z++) {
                data.boat.add(new int[] {x, 1, z, Material.PLANK.ordinal()});
            }
        }
        data.boatStock = new int[Material.values().length];
        data.boatStock[Material.PLANK.ordinal()] = 5;
    }

    private static int freeLane() {
        for (int lane = 0; ; lane++) {
            int wanted = lane;
            if (PLAYERS.values().stream().noneMatch(c -> c.lane == wanted)) {
                return lane;
            }
        }
    }

    private static Builder map(ServerLevel level, Captain captain) {
        return new Builder(level, ORIGIN.offset(0, 0, captain.lane * LANE_GAP));
    }

    static void sendToDock(ServerPlayer player, ServerLevel level) {
        Captain captain = PLAYERS.get(player.getUUID());
        if (captain == null) {
            return;
        }
        BlockPos base = map(level, captain).center();
        player.teleportTo(level, base.getX() - 1.5, base.getY() + 2, base.getZ() + 0.5,
                java.util.Set.of(), -90f, 15f, false);
    }

    static void leave(ServerPlayer player) {
        Captain captain = PLAYERS.get(player.getUUID());
        if (captain == null) {
            return;
        }
        endRun((ServerLevel) player.level(), player, captain, false);
        GameBook.disarm(player);
        PLAYERS.remove(player.getUUID());
        if (PLAYERS.isEmpty()) {
            removeSigns();
        }
    }

    static void clear() {
        PLAYERS.values().forEach(Driftworks::removeBoat);
        PLAYERS.clear();
        removeSigns();
    }

    private static void removeSigns() {
        STALL.keySet().forEach(Props::discard);
        STALL.clear();
        SIGNS.forEach(Props::discard);
        SIGNS.clear();
    }

    // ---- the map ----

    private static void buildDock(Builder b) {
        for (int x = -9; x <= 0; x++) {
            for (int z = -8; z <= 8; z++) {
                b.set(x, 1, z, x == 0 ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.SPRUCE_PLANKS);
            }
        }
        for (int x = 1; x <= 14; x++) {
            for (int side = -1; side <= 1; side += 2) {
                b.set(x, 1, side * 8, Blocks.SPRUCE_PLANKS);
                if (x % 4 == 0) {
                    b.set(x, 2, side * 8, Blocks.SPRUCE_FENCE);
                    b.set(x, 3, side * 8, Blocks.LANTERN);
                }
            }
        }
        // The shop: a striped awning over a counter, one stall for each material.
        for (int z = -7; z <= 7; z++) {
            b.set(-7, 2, z, Blocks.DARK_OAK_PLANKS);
            b.set(-8, 5, z, z % 2 == 0 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL);
            b.set(-7, 5, z, z % 2 == 0 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL);
        }
        for (int z : new int[] {-7, 7}) {
            b.fill(-8, 2, z, -8, 4, z, Blocks.SPRUCE_LOG);
        }
        b.set(0, 2, 6, Blocks.SPRUCE_FENCE);
        b.set(0, 3, 6, Blocks.GOLD_BLOCK);
    }

    private static int[] stallPlace(int index) {
        return new int[] {-7, 3, -5 + index * 2};
    }

    private static void buildRiver(Builder b, int lane) {
        Random course = new Random(91L);
        for (int x = -10; x <= LENGTH; x++) {
            for (int z = -13; z <= 13; z++) {
                boolean bank = Math.abs(z) > 8 || x == -10 || x == LENGTH;
                int section = x / 60;
                b.set(x, -3, z, Blocks.GRAVEL);
                for (int y = -2; y <= 9; y++) {
                    Block block = Blocks.AIR;
                    if (bank) {
                        int top = Math.abs(z) > 10 ? 3 + Math.floorMod(x / 3 + z, 3) : 1;
                        Block rock = section == 1 ? Blocks.RED_SANDSTONE : section == 2 ? Blocks.PACKED_ICE
                                : section == 3 ? Blocks.BLACKSTONE : Blocks.STONE;
                        Block cover = section == 1 ? Blocks.SAND : section == 2 ? Blocks.SNOW_BLOCK
                                : section == 3 ? Blocks.BASALT : Blocks.GRASS_BLOCK;
                        block = y < top ? rock : y == top ? cover : Blocks.AIR;
                    } else if (y <= 0) {
                        block = Blocks.WATER;
                    }
                    b.set(x, y, z, block);
                }
            }
        }
        // Hazards: rock stacks, then log booms, then ice pillars, then a gauntlet of gates.
        for (int x = 28; x < 72; x += 9) {
            int z = course.nextInt(13) - 6;
            b.fill(x, -2, z - 1, x + 1, 2, z + 1, Blocks.COBBLESTONE);
        }
        for (int x = 78; x < 128; x += 11) {
            boolean left = course.nextBoolean();
            b.fill(x, 1, left ? -8 : -1, x, 1, left ? 1 : 8, Blocks.OAK_LOG);
        }
        for (int x = 132; x < 180; x += 6) {
            int z = course.nextInt(15) - 7;
            b.fill(x, -2, z, x, 4, z, Blocks.BLUE_ICE);
        }
        for (int x = 190; x < 224; x += 16) {
            int gap = course.nextInt(9) - 4;
            for (int z = -8; z <= 8; z++) {
                if (Math.abs(z - gap) > 3) {
                    b.fill(x, 1, z, x, 2, z, Blocks.NETHER_BRICK_FENCE);
                }
            }
        }
        // Treasure dock.
        b.fill(FINISH + 6, 0, -8, LENGTH - 1, 0, 8, Blocks.SMOOTH_SANDSTONE);
        b.fill(FINISH + 9, 1, -1, FINISH + 10, 2, 1, Blocks.GOLD_BLOCK);
        for (int z = -8; z <= 8; z++) {
            b.set(FINISH, 7, z, z % 2 == 0 ? Blocks.GOLD_BLOCK : Blocks.BLACK_WOOL);
        }
    }

    private static void showBoat(Builder b, SaveData.PlayerData data) {
        for (int x = 1; x <= 14; x++) {
            for (int z = -7; z <= 7; z++) {
                b.fill(x, 1, z, x, 6, z, Blocks.AIR);
            }
        }
        for (int[] piece : data.boat) {
            b.set(piece[0], piece[1], piece[2], Material.values()[piece[3]].block);
        }
    }

    // ---- building and buying ----

    private static void giveTools(ServerPlayer player) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        for (Material material : Material.values()) {
            int owned = data.boatStock[material.ordinal()];
            ItemStack stack = new ItemStack(material.item, Math.max(1, Math.min(64, owned)));
            GameBook.put(player, material.ordinal(), stack, material.title + ": " + owned);
        }
    }

    public static boolean isBuilding(ServerPlayer player) {
        Captain captain = PLAYERS.get(player.getUUID());
        return captain != null && !captain.sailing;
    }

    /** Right click on a block face with a material in hand. */
    public static void place(ServerPlayer player, BlockPos clicked, Direction face) {
        if (!isBuilding(player)) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        int held = player.getInventory().getSelectedSlot();
        if (held >= Material.values().length) {
            return;
        }
        Material material = Material.values()[held];
        BlockPos base = map(level, PLAYERS.get(player.getUUID())).center();
        BlockPos at = clicked.relative(face);
        int x = at.getX() - base.getX();
        int y = at.getY() - base.getY();
        int z = at.getZ() - base.getZ();
        if (x < 2 || x > 13 || y < 1 || y > 5 || Math.abs(z) > 5) {
            say(player, "Build on the water in front of the dock");
        } else if (data.boatStock[held] <= 0) {
            say(player, "No " + material.title.toLowerCase() + " left. Buy more at the shop.");
        } else if (level.getBlockState(at).isAir() && !player.getBoundingBox().intersects(
                new net.minecraft.world.phys.AABB(at))) {
            level.setBlock(at, material.block.defaultBlockState(), Block.UPDATE_CLIENTS);
            data.boat.add(new int[] {x, y, z, held});
            data.boatStock[held]--;
            sound(level, Vec3.atCenterOf(at), SoundEvents.WOOD_PLACE, 1f);
            giveTools(player);
        }
        player.containerMenu.sendAllDataToRemote();
    }

    /** Left click on a block of the raft takes it back. */
    public static void remove(ServerPlayer player, BlockPos clicked) {
        if (!isBuilding(player)) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        BlockPos base = map(level, PLAYERS.get(player.getUUID())).center();
        for (int[] piece : data.boat) {
            if (base.offset(piece[0], piece[1], piece[2]).equals(clicked)) {
                data.boat.remove(piece);
                data.boatStock[piece[3]]++;
                level.setBlock(clicked, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                sound(level, Vec3.atCenterOf(clicked), SoundEvents.WOOD_BREAK, 1f);
                giveTools(player);
                return;
            }
        }
    }

    public static boolean click(ServerPlayer player, Entity clicked) {
        Captain captain = PLAYERS.get(player.getUUID());
        Integer what = STALL.get(clicked);
        if (captain == null || what == null || captain.sailing || player.distanceTo(clicked) > 6) {
            return false;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (what < 0) {
            // The LAUNCH post of another lane is out of reach, so this is the player's own.
            launch(player, level, captain);
            return true;
        }
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        Material material = Material.values()[what];
        if (data.boatCoins < material.price) {
            say(player, "You need " + (material.price - data.boatCoins) + " more gold");
            sound(level, player.position(), SoundEvents.VILLAGER_NO, 1f);
        } else {
            data.boatCoins -= material.price;
            data.boatStock[what] += material.pack;
            say(player, "Bought " + material.pack + " " + material.title.toLowerCase() + ". Gold: " + data.boatCoins);
            sound(level, player.position(), SoundEvents.VILLAGER_YES, 1.2f);
            giveTools(player);
            SaveData.save();
        }
        return true;
    }

    // ---- sailing ----

    private static void launch(ServerPlayer player, ServerLevel level, Captain captain) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        if (data.boat.isEmpty()) {
            // A captain who has taken everything apart gets the pieces for a raft back.
            starterRaft(data);
            showBoat(map(level, captain), data);
            giveTools(player);
            say(player, "Here is a fresh raft");
            return;
        }
        BlockPos base = map(level, captain).center();
        // Sit where the player is standing if that is on the raft, else on the highest middle block.
        int[] seat = null;
        for (int[] piece : data.boat) {
            double dx = piece[0] + 0.5 - (player.getX() - base.getX());
            double dz = piece[2] + 0.5 - (player.getZ() - base.getZ());
            double score = dx * dx + dz * dz - piece[1] * 0.1;
            if (seat == null || score < (seat[0] + 0.5 - (player.getX() - base.getX())) * (seat[0] + 0.5 - (player.getX() - base.getX()))
                    + (seat[2] + 0.5 - (player.getZ() - base.getZ())) * (seat[2] + 0.5 - (player.getZ() - base.getZ())) - seat[1] * 0.1) {
                seat = piece;
            }
        }
        captain.sailing = true;
        captain.travelled = 0;
        captain.drift = 0;
        captain.sunk = 0;
        captain.endsAt = 0;
        captain.startedAt = now;
        for (int[] at : data.boat) {
            Piece piece = new Piece();
            piece.at = at.clone();
            piece.material = Material.values()[at[3]];
            piece.health = Eternal.in(player) ? 1_000_000 : piece.material.toughness;
            level.setBlock(base.offset(at[0], at[1], at[2]), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            piece.display = Props.block(level, position(base, captain, piece), piece.material.block, 0f, 1f, 1f, 1f);
            captain.pieces.add(piece);
        }
        captain.seatOffset = new Vec3(seat[0] + 0.5, seat[1] + 1, seat[2] + 0.5);
        captain.seat = Props.block(level, Vec3.atLowerCornerOf(base).add(captain.seatOffset), Blocks.AIR, 0f, 0.1f, 0.1f, 0.1f);
        GameBook.disarm(player);
        player.startRiding(captain.seat, true, false);
        player.setYRot(-90);
        title(player, "§6Set sail!");
        sound(level, player.position(), SoundEvents.BOAT_PADDLE_WATER, 0.8f);
        if (!floats(captain)) {
            say(player, "Too heavy! It's sinking. Add planks or floats.");
        }
    }

    private static boolean floats(Captain captain) {
        return captain.pieces.stream().mapToInt(p -> p.material.lift - p.material.weight).sum() >= 0;
    }

    private static Vec3 position(BlockPos base, Captain captain, Piece piece) {
        return new Vec3(base.getX() + piece.at[0] + 0.5 + captain.travelled,
                base.getY() + piece.at[1] - captain.sunk,
                base.getZ() + piece.at[2] + 0.5 + captain.drift);
    }

    private static void sail(ServerLevel level, ServerPlayer player, Captain captain) {
        BlockPos base = map(level, captain).center();
        if (captain.endsAt > 0) {
            if (now >= captain.endsAt) {
                endRun(level, player, captain, true);
            }
            return;
        }
        int sails = (int) captain.pieces.stream().filter(p -> p.material == Material.SAIL).count();
        boolean rudder = captain.pieces.stream().anyMatch(p -> p.material == Material.RUDDER);
        captain.travelled += 0.11 * (1 + 0.08 * Math.min(6, sails));
        double steer = player.getLastClientInput().left() ? -1 : player.getLastClientInput().right() ? 1 : 0;
        int minZ = captain.pieces.stream().mapToInt(p -> p.at[2]).min().orElse(0);
        int maxZ = captain.pieces.stream().mapToInt(p -> p.at[2]).max().orElse(0);
        captain.drift = Math.max(-8 - minZ, Math.min(8 - maxZ, captain.drift + steer * (rudder ? 0.14 : 0.07)));
        if (!floats(captain)) {
            captain.sunk += 0.012;
        }

        for (Piece piece : List.copyOf(captain.pieces)) {
            Vec3 at = position(base, captain, piece);
            piece.display.setPos(at);
            // The leading face of each block is what strikes things.
            BlockPos ahead = BlockPos.containing(at.x + 0.45, at.y + 0.5, at.z);
            BlockState state = level.getBlockState(ahead);
            if (!state.isAir() && state.getFluidState().isEmpty() && !ahead.equals(piece.lastHit)
                    && captain.travelled > 4) {
                piece.lastHit = ahead;
                level.setBlock(ahead, at.y < base.getY() + 1 ? Blocks.WATER.defaultBlockState()
                        : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                // Whatever stood on top comes down with it, so riders don't pass through a pillar.
                for (BlockPos above = ahead.above(); above.getY() <= base.getY() + 4; above = above.above()) {
                    level.setBlock(above, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                sound(level, at, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 1.2f);
                level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.5, at.z, 5, 0.3, 0.3, 0.3, 0.02);
                damage(level, captain, piece);
            }
        }
        cannons(level, captain, base);
        dropLoose(level, captain);
        Vec3 seatAt = Vec3.atLowerCornerOf(base).add(captain.seatOffset).add(captain.travelled, -captain.sunk, captain.drift);
        captain.seat.setPos(seatAt);
        if (player.getVehicle() != captain.seat) {
            player.startRiding(captain.seat, true, false);
        }
        if (now % 5 == 0) {
            level.sendParticles(ParticleTypes.SPLASH, base.getX() + 4 + captain.travelled, base.getY() + 1,
                    base.getZ() + 0.5 + captain.drift, 12, 0.3, 0, 1.5, 0.1);
            say(player, "Distance " + Math.round(captain.travelled) + "m   Raft " + captain.pieces.size()
                    + " blocks" + (floats(captain) ? "" : "   SINKING"));
        }
        double seatX = captain.seatOffset.x + captain.travelled;
        if (seatX >= FINISH) {
            finish(level, player, captain);
        } else if (captain.pieces.stream().noneMatch(p -> holdsSeat(captain, p))) {
            wreck(player, captain, "Your seat was smashed!");
        } else if (captain.sunk > 1.6) {
            wreck(player, captain, "Your raft sank!");
        } else if (now - captain.startedAt > 3600) {
            wreck(player, captain, "You ran out of daylight");
        }
    }

    private static boolean holdsSeat(Captain captain, Piece piece) {
        return piece.at[0] + 0.5 == captain.seatOffset.x && piece.at[1] + 1 == captain.seatOffset.y
                && piece.at[2] + 0.5 == captain.seatOffset.z;
    }

    private static void damage(ServerLevel level, Captain captain, Piece piece) {
        if (--piece.health > 0) {
            return;
        }
        sound(level, piece.display.position(), SoundEvents.ITEM_BREAK.value(), 0.8f);
        piece.display.discard();
        captain.pieces.remove(piece);
    }

    /** Blocks no longer joined to the seat fall away. */
    private static void dropLoose(ServerLevel level, Captain captain) {
        Map<String, Piece> loose = new HashMap<>();
        ArrayDeque<Piece> found = new ArrayDeque<>();
        for (Piece piece : captain.pieces) {
            if (holdsSeat(captain, piece)) {
                found.add(piece);
            } else {
                loose.put(piece.at[0] + "," + piece.at[1] + "," + piece.at[2], piece);
            }
        }
        if (found.isEmpty()) {
            return;
        }
        while (!found.isEmpty()) {
            Piece piece = found.poll();
            for (Direction side : Direction.values()) {
                Piece next = loose.remove((piece.at[0] + side.getStepX()) + "," + (piece.at[1] + side.getStepY())
                        + "," + (piece.at[2] + side.getStepZ()));
                if (next != null) {
                    found.add(next);
                }
            }
        }
        for (Piece piece : loose.values()) {
            level.sendParticles(ParticleTypes.SPLASH, piece.display.getX(), piece.display.getY(), piece.display.getZ(),
                    10, 0.3, 0.1, 0.3, 0.1);
            piece.display.discard();
            captain.pieces.remove(piece);
        }
    }

    /** Cannons on the banks of the last two stretches fire across the river. */
    private static void cannons(ServerLevel level, Captain captain, BlockPos base) {
        double front = captain.travelled + captain.seatOffset.x;
        if (front > 120 && front < FINISH - 10 && now % 45 == 0) {
            Shot shot = new Shot();
            int side = RANDOM.nextBoolean() ? 1 : -1;
            shot.at = new Vec3(base.getX() + front + 5, base.getY() + 1.5, base.getZ() + 0.5 + side * 9);
            shot.step = new Vec3(0, 0, -side * 0.28);
            shot.life = 66;
            shot.ball = Props.block(level, shot.at, Blocks.COAL_BLOCK, 0f, 0.7f, 0.7f, 0.7f);
            captain.shots.add(shot);
            sound(level, shot.at, SoundEvents.GENERIC_EXPLODE.value(), 1.6f);
        }
        for (Shot shot : List.copyOf(captain.shots)) {
            shot.at = shot.at.add(shot.step);
            shot.ball.setPos(shot.at);
            Piece struck = null;
            for (Piece piece : captain.pieces) {
                if (piece.display.position().add(0, 0.5, 0).distanceTo(shot.at) < 0.8) {
                    struck = piece;
                    break;
                }
            }
            if (struck != null) {
                level.sendParticles(ParticleTypes.EXPLOSION, shot.at.x, shot.at.y, shot.at.z, 1, 0, 0, 0, 0);
                damage(level, captain, struck);
            }
            if (struck != null || --shot.life <= 0) {
                shot.ball.discard();
                captain.shots.remove(shot);
            }
        }
    }

    private static void wreck(ServerPlayer player, Captain captain, String why) {
        captain.endsAt = now + 50;
        title(player, "§cShipwreck");
        player.sendSystemMessage(Component.literal(why));
    }

    private static void finish(ServerLevel level, ServerPlayer player, Captain captain) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        data.boatCoins += 250;
        data.boatFinishes++;
        captain.endsAt = now + 80;
        title(player, "§6TREASURE! +250 gold");
        sound(level, player.position(), SoundEvents.PLAYER_LEVELUP, 1f);
    }

    /** Pays out for the distance, then puts the captain and the whole raft back at the dock. */
    private static void endRun(ServerLevel level, ServerPlayer player, Captain captain, boolean goHome) {
        if (!captain.sailing) {
            return;
        }
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        long earned = Math.round(captain.travelled / 3);
        data.boatCoins += earned;
        data.boatBest = Math.max(data.boatBest, (int) captain.travelled);
        player.stopRiding();
        removeBoat(captain);
        captain.sailing = false;
        Builder map = map(level, captain);
        buildRiver(map, captain.lane);
        buildDock(map);
        showBoat(map, data);
        if (goHome) {
            player.sendSystemMessage(Component.literal("+" + earned + " gold for the distance. Gold: " + data.boatCoins
                    + ". Best: " + data.boatBest + "m. Your raft is repaired at the dock."));
            sendToDock(player, level);
            giveTools(player);
        }
        SaveData.save();
    }

    private static void removeBoat(Captain captain) {
        captain.pieces.forEach(p -> p.display.discard());
        captain.pieces.clear();
        captain.shots.forEach(s -> s.ball.discard());
        captain.shots.clear();
        if (captain.seat != null) {
            captain.seat.discard();
            captain.seat = null;
        }
    }

    static void tick(MinecraftServer server) {
        now++;
        if (PLAYERS.isEmpty()) {
            return;
        }
        ServerLevel level = server.overworld();
        for (Map.Entry<UUID, Captain> entry : PLAYERS.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Captain captain = entry.getValue();
            BlockPos base = map(level, captain).center();
            // A raft under way is followed to wherever it is; the dock may be long since asleep.
            if (player == null || !level.isPositionEntityTicking(
                    captain.sailing ? player.blockPosition() : base)) {
                continue;
            }
            player.getFoodData().setFoodLevel(20);
            if (captain.sailing) {
                sail(level, player, captain);
            } else {
                stalls(level, base);
                if (now % 10 == 0) {
                    sweep(level, base);
                }
                if (player.getY() < base.getY() - 0.5) {
                    sendToDock(player, level);
                }
                if (now % 20 == 0) {
                    say(player, "Gold " + SaveData.of(player.getUUID()).boatCoins);
                }
            }
        }
    }

    /** The click boxes and price tags of one lane, made again if they have gone. */
    private static void stalls(ServerLevel level, BlockPos base) {
        if (STALL.keySet().stream().anyMatch(box -> box.isAlive() && Math.abs(box.getZ() - base.getZ()) < 20)) {
            return;
        }
        // Whatever is left of this lane's stalls goes before they are made again.
        STALL.keySet().removeIf(box -> discardIfInLane(box, base));
        SIGNS.removeIf(sign -> discardIfInLane(sign, base));
        for (Material material : Material.values()) {
            int[] p = stallPlace(material.ordinal());
            Vec3 at = Vec3.atBottomCenterOf(base.offset(p[0], p[1], p[2]));
            SIGNS.add(Props.block(level, at, material.block, 0.1f, 0.6f, 0.6f, 0.6f));
            // Every other tag sits higher, so neighbouring prices don't run into each other.
            Interaction box = Props.clickBox(level, at, 0.9f, material.ordinal() % 2 == 0 ? 0.9f : 1.45f);
            box.setCustomName(Component.literal(material.pack + " " + material.title + " - " + material.price + "g"));
            box.setCustomNameVisible(true);
            STALL.put(box, material.ordinal());
        }
        Interaction launch = Props.clickBox(level, Vec3.atBottomCenterOf(base.offset(0, 2, 6)), 1.2f, 2.2f);
        launch.setCustomName(Component.literal("LAUNCH"));
        launch.setCustomNameVisible(true);
        STALL.put(launch, -1);
    }

    /** A dock that slept can wake up with old copies of its stalls still on it. */
    private static void sweep(ServerLevel level, BlockPos base) {
        var counter = new net.minecraft.world.phys.AABB(base.getX() - 9, base.getY() + 1, base.getZ() - 8,
                base.getX() + 2, base.getY() + 6, base.getZ() + 8);
        level.getEntities((Entity) null, counter, e -> (e instanceof Interaction || e instanceof Display)
                && !STALL.containsKey(e) && !SIGNS.contains(e)).forEach(Props::discard);
    }

    private static boolean discardIfInLane(Entity entity, BlockPos base) {
        if (Math.abs(entity.getZ() - base.getZ()) >= 20) {
            return false;
        }
        Props.discard(entity);
        return true;
    }

    private static void title(ServerPlayer player, String text) {
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(text)));
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 1f, pitch);
    }
}
