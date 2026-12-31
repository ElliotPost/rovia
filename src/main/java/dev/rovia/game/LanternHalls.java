package dev.rovia.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * Lantern Halls: thirty doors in the dark, played together. Your lantern is your only light
 * and it burns oil; sneaking shutters it. Each thing in the halls treats light differently.
 */
public final class LanternHalls {
    static final int LAST_ROOM = 30;
    private static final int NERVE = 3;
    private static final int HALF_WIDTH = 5;
    private static final int CEILING = 6;

    private enum Threat { NONE, TIDE, MOTH }

    private static final class Pickup {
        final List<Entity> parts = new ArrayList<>();
        Interaction box;
        boolean key;

        void remove() {
            parts.forEach(Entity::discard);
            box.discard();
        }
    }

    private static final Map<UUID, Float> OIL = new HashMap<>();
    private static final Map<UUID, BlockPos> LIGHTS = new HashMap<>();
    private static final List<Pickup> PICKUPS = new ArrayList<>();
    private static final List<Entity> DECOR = new ArrayList<>();
    private static final Random RANDOM = new Random();

    private static int room;
    private static int nerve = NERVE;
    /** The x of the current room's first and last walls. */
    private static int startX;
    private static int endX;
    private static boolean locked;
    private static boolean haveKey;
    private static boolean built;
    private static Threat threat = Threat.NONE;
    private static long threatAt;
    private static long nextThreatAt;
    private static final List<Entity> STATUE = new ArrayList<>();
    private static Vec3 statue;
    private static long now;

    public static boolean isPlaying(Entity entity) {
        return OIL.containsKey(entity.getUUID());
    }

    static void join(ServerPlayer player, ServerLevel level) {
        boolean first = OIL.isEmpty();
        OIL.put(player.getUUID(), 100f);
        if (first) {
            // Carry on from the saved door.
            room = Math.max(1, SaveData.of(player.getUUID()).hallsRoom);
            nerve = NERVE;
            built = false;
        }
        if (!built) {
            buildRoom(level, room, Games.HALLS_START.getX());
        }
        sendToRoom(player, level);
        player.sendSystemMessage(Component.literal("Lantern Halls. Reach door " + LAST_ROOM + "."
                + " Sneak to shutter your lantern. Click oil and keys to take them. Listen for warnings:"
                + " when the black tide comes, get up off the floor; when wings beat, go dark."
                + " And don't turn your light off near porcelain."));
    }

    static void sendToRoom(ServerPlayer player, ServerLevel level) {
        GameBook.stow(player);
        player.teleportTo(level, startX + 1.5, Games.HALLS_START.getY() + 1, Games.HALLS_START.getZ() + 0.5,
                Set.of(), -90f, 0f, false);
    }

    static void leave(ServerPlayer player) {
        if (OIL.remove(player.getUUID()) != null) {
            douse((ServerLevel) player.level(), player.getUUID());
            player.removeEffect(MobEffects.DARKNESS);
        }
    }

    static void clear() {
        OIL.clear();
        LIGHTS.clear();
        removeContents();
        built = false;
        threat = Threat.NONE;
    }

    private static void removeContents() {
        PICKUPS.forEach(Pickup::remove);
        PICKUPS.clear();
        DECOR.forEach(Entity::discard);
        DECOR.clear();
        STATUE.forEach(Entity::discard);
        STATUE.clear();
        statue = null;
    }

    private static BlockPos at(int x, int y, int z) {
        return new BlockPos(x, Games.HALLS_START.getY() + y, Games.HALLS_START.getZ() + z);
    }

    private static void set(ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /**
     * Builds one room starting at x. The halls sit in their own stretch of sky, and each run
     * writes over the last one there.
     */
    private static void buildRoom(ServerLevel level, int number, int x0) {
        removeContents();
        int length = number == LAST_ROOM ? 9 : 10 + RANDOM.nextInt(8);
        startX = x0;
        endX = x0 + length;
        for (int x = x0; x <= endX; x++) {
            for (int z = -HALF_WIDTH; z <= HALF_WIDTH; z++) {
                for (int y = 0; y <= CEILING; y++) {
                    boolean end = x == x0 || x == endX;
                    boolean side = Math.abs(z) == HALF_WIDTH;
                    Block block = y == 0 ? (Math.abs(z) <= 1 ? Blocks.RED_TERRACOTTA : Blocks.DARK_OAK_PLANKS)
                            : y == CEILING ? Blocks.SPRUCE_PLANKS
                            : side ? (x % 4 == 0 ? Blocks.STRIPPED_DARK_OAK_LOG : Blocks.DEEPSLATE_BRICKS)
                            : end ? Blocks.DARK_OAK_PLANKS : Blocks.AIR;
                    set(level, at(x, y, z), block);
                }
            }
        }
        // The way back stays shut; the way on is a real door.
        BlockState door = Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        level.setBlock(at(endX, 1, 0), door, Block.UPDATE_CLIENTS);
        level.setBlock(at(endX, 2, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);

        // Crates and tables to climb on, and shelves along the walls.
        List<BlockPos> crates = new ArrayList<>();
        for (int x = x0 + 3; x < endX - 2; x += 4) {
            int z = (RANDOM.nextBoolean() ? 1 : -1) * (2 + RANDOM.nextInt(2));
            set(level, at(x, 1, z), Blocks.BARREL);
            set(level, at(x + 1, 1, z), Blocks.DARK_OAK_SLAB);
            crates.add(at(x, 2, z));
            for (int y = 1; y <= 3; y++) {
                set(level, at(x, y, z > 0 ? -HALF_WIDTH + 1 : HALF_WIDTH - 1), Blocks.BOOKSHELF);
            }
        }
        if (number % 5 == 1 || number == LAST_ROOM) {
            set(level, at(x0 + length / 2, CEILING - 1, 0), Blocks.SOUL_LANTERN);
        }

        locked = number > 2 && number < LAST_ROOM && number % 4 == 0;
        haveKey = false;
        if (locked && !crates.isEmpty()) {
            pickup(level, crates.remove(RANDOM.nextInt(crates.size())), true);
        } else {
            locked = false;
        }
        if (!crates.isEmpty() && RANDOM.nextInt(3) != 0) {
            pickup(level, crates.get(RANDOM.nextInt(crates.size())), false);
        }
        if (number > 5 && number < LAST_ROOM && number % 6 == 0) {
            statue = new Vec3(endX - 2.5, Games.HALLS_START.getY() + 1, Games.HALLS_START.getZ() + 1.5);
            STATUE.add(Props.block(level, statue, Blocks.QUARTZ_PILLAR, 0f, 0.5f, 0.9f, 0.35f));
            STATUE.add(Props.block(level, statue, Blocks.CALCITE, 0.9f, 0.7f, 0.55f, 0.45f));
            STATUE.add(Props.block(level, statue, Blocks.SMOOTH_QUARTZ, 1.45f, 0.45f, 0.45f, 0.45f));
        }
        Interaction sign = Props.clickBox(level, Vec3.atBottomCenterOf(at(endX - 1, 3, 0)), 0.1f, 0.3f);
        sign.setCustomName(Component.literal(number == LAST_ROOM ? "The way out" : "Door " + (number + 1)
                + (locked ? " (locked)" : "")));
        sign.setCustomNameVisible(true);
        DECOR.add(sign);

        threat = Threat.NONE;
        nextThreatAt = now + 100;
        built = true;
    }

    private static void pickup(ServerLevel level, BlockPos pos, boolean key) {
        Pickup pickup = new Pickup();
        pickup.key = key;
        Vec3 spot = Vec3.atBottomCenterOf(pos);
        if (key) {
            pickup.parts.add(Props.block(level, spot, Blocks.GOLD_BLOCK, 0f, 0.5f, 0.1f, 0.12f));
            pickup.parts.add(Props.block(level, spot.add(0.25, 0, 0), Blocks.GOLD_BLOCK, 0f, 0.22f, 0.1f, 0.3f));
        } else {
            pickup.parts.add(Props.block(level, spot, Blocks.HONEY_BLOCK, 0f, 0.3f, 0.35f, 0.3f));
            pickup.parts.add(Props.block(level, spot, Blocks.IRON_BLOCK, 0.35f, 0.14f, 0.14f, 0.14f));
        }
        pickup.box = Props.clickBox(level, spot, 0.7f, 0.6f);
        pickup.box.setCustomName(Component.literal(key ? "Brass key" : "Lamp oil"));
        pickup.box.setCustomNameVisible(true);
        PICKUPS.add(pickup);
    }

    public static boolean click(ServerPlayer player, Entity clicked) {
        if (!isPlaying(player) || player.distanceTo(clicked) > 5) {
            return false;
        }
        for (Pickup pickup : PICKUPS) {
            if (pickup.box != clicked) {
                continue;
            }
            if (pickup.key) {
                haveKey = true;
                everyone((ServerLevel) player.level(), p -> say(p, player.getScoreboardName() + " found the key"));
            } else {
                OIL.put(player.getUUID(), Math.min(100, OIL.get(player.getUUID()) + 40));
                say(player, "Lantern refilled");
            }
            sound((ServerLevel) player.level(), player.position(), SoundEvents.ITEM_PICKUP, 0.8f);
            pickup.remove();
            PICKUPS.remove(pickup);
            return true;
        }
        return false;
    }

    /** Opens the way on if the clicked block is this room's door. */
    public static boolean useDoor(ServerPlayer player, BlockPos pos) {
        if (!isPlaying(player) || pos.getX() != endX || pos.getZ() != Games.HALLS_START.getZ()
                || !player.level().getBlockState(pos).is(Blocks.DARK_OAK_DOOR)) {
            return false;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (locked && !haveKey) {
            say(player, "Locked. There is a key in this room.");
            sound(level, player.position(), SoundEvents.CHEST_LOCKED, 1f);
            return true;
        }
        if (room >= LAST_ROOM) {
            everyone(level, p -> {
                SaveData.PlayerData data = SaveData.of(p.getUUID());
                data.hallsEscapes++;
                data.hallsBest = LAST_ROOM;
                data.hallsRoom = 1;
                p.sendSystemMessage(Component.literal("You escaped the Lantern Halls! Escapes: " + data.hallsEscapes));
            });
            sound(level, player.position(), SoundEvents.PLAYER_LEVELUP, 0.8f);
            restart(level);
            return true;
        }
        room++;
        sound(level, player.position(), SoundEvents.WOODEN_DOOR_OPEN, 0.8f);
        buildRoom(level, room, endX);
        everyone(level, p -> {
            SaveData.PlayerData data = SaveData.of(p.getUUID());
            data.hallsRoom = room;
            data.hallsBest = Math.max(data.hallsBest, room);
            // Stragglers are brought through with whoever opened the door.
            if (p.getX() < startX + 1) {
                sendToRoom(p, level);
            }
        });
        // The doorway the group just came through is left open behind them.
        set(level, at(startX, 1, 0), Blocks.AIR);
        set(level, at(startX, 2, 0), Blocks.AIR);
        SaveData.save();
        return true;
    }

    private static void restart(ServerLevel level) {
        room = 1;
        nerve = NERVE;
        buildRoom(level, room, Games.HALLS_START.getX());
        everyone(level, p -> {
            OIL.put(p.getUUID(), 100f);
            sendToRoom(p, level);
        });
        SaveData.save();
    }

    private static void frighten(ServerLevel level, ServerPlayer player, String reason) {
        nerve--;
        sound(level, player.position(), SoundEvents.PLAYER_HURT, 0.7f);
        player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 60, 0, false, false, false));
        if (nerve > 0) {
            say(player, reason + " Nerve left: " + nerve);
            return;
        }
        everyone(level, p -> {
            SaveData.of(p.getUUID()).hallsRoom = 1;
            p.sendSystemMessage(Component.literal(reason + " Your nerve broke at door " + room + ". Back to the start."));
        });
        restart(level);
    }

    private static boolean lit(ServerPlayer player) {
        return !player.isShiftKeyDown() && OIL.getOrDefault(player.getUUID(), 0f) > 0;
    }

    /** The lantern is an invisible light block that follows its carrier. */
    private static void carryLight(ServerLevel level, ServerPlayer player) {
        BlockPos head = player.blockPosition().above();
        BlockPos old = LIGHTS.get(player.getUUID());
        if (!lit(player)) {
            douse(level, player.getUUID());
        } else if (!head.equals(old) && level.isEmptyBlock(head)) {
            douse(level, player.getUUID());
            set(level, head, Blocks.LIGHT);
            LIGHTS.put(player.getUUID(), head);
        }
    }

    private static void douse(ServerLevel level, UUID player) {
        BlockPos old = LIGHTS.remove(player);
        if (old != null && level.getBlockState(old).is(Blocks.LIGHT)) {
            set(level, old, Blocks.AIR);
        }
    }

    static void tick(MinecraftServer server) {
        now++;
        if (OIL.isEmpty()) {
            return;
        }
        ServerLevel level = server.overworld();
        if (!level.isPositionEntityTicking(at(startX + 2, 1, 0))) {
            return;
        }
        everyone(level, p -> {
            carryLight(level, p);
            if (lit(p)) {
                OIL.merge(p.getUUID(), -0.035f, Float::sum);
            }
            if (now % 20 == 0 && !p.hasEffect(MobEffects.NAUSEA)) {
                if (lit(p)) {
                    p.removeEffect(MobEffects.DARKNESS);
                } else {
                    p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false, false));
                }
            }
            if (now % 10 == 0 && threat == Threat.NONE) {
                say(p, "Door " + room + "/" + LAST_ROOM + "   Oil " + Math.max(0, Math.round(OIL.get(p.getUUID())))
                        + "%   Nerve " + nerve + "   Best " + SaveData.of(p.getUUID()).hallsBest
                        + (haveKey ? "   KEY" : ""));
            }
        });
        tickThreat(level);
        tickStatue(level);
    }

    private static void tickThreat(ServerLevel level) {
        Vec3 middle = Vec3.atCenterOf(at((startX + endX) / 2, 2, 0));
        if (threat == Threat.NONE) {
            if (now >= nextThreatAt) {
                nextThreatAt = now + 200;
                if (room > 2 && statue == null && RANDOM.nextInt(100) < 45) {
                    threat = room > 4 && RANDOM.nextBoolean() ? Threat.MOTH : Threat.TIDE;
                    threatAt = now + 100;
                    sound(level, middle, threat == Threat.MOTH ? SoundEvents.PHANTOM_FLAP
                            : SoundEvents.WARDEN_HEARTBEAT, threat == Threat.MOTH ? 0.6f : 0.8f);
                }
            }
            return;
        }
        String warning = threat == Threat.MOTH ? "Wings beat in the dark... SNEAK to shutter your lantern"
                : "The black tide is rising... GET OFF THE FLOOR";
        if (now % 10 == 0 && now < threatAt) {
            everyone(level, p -> say(p, warning + "  " + ((threatAt - now) / 20 + 1)));
            sound(level, middle, threat == Threat.MOTH ? SoundEvents.PHANTOM_FLAP : SoundEvents.WARDEN_HEARTBEAT, 1f);
        }
        if (now >= threatAt && now < threatAt + 40) {
            for (int x = startX + 1; x < endX; x += 2) {
                for (int z = -4; z <= 4; z += 2) {
                    level.sendParticles(threat == Threat.MOTH ? ParticleTypes.WHITE_ASH : ParticleTypes.SQUID_INK,
                            x + 0.5, Games.HALLS_START.getY() + (threat == Threat.MOTH ? 3 : 1.2),
                            Games.HALLS_START.getZ() + z + 0.5, threat == Threat.MOTH ? 8 : 2, 0.6, 0.2, 0.6, 0.01);
                }
            }
        }
        if (now == threatAt + 20) {
            // frighten() may restart the run, so collect the victims first.
            List<ServerPlayer> caught = new ArrayList<>();
            Threat striking = threat;
            everyone(level, p -> {
                boolean exposed = striking == Threat.MOTH ? lit(p) : p.getY() < Games.HALLS_START.getY() + 1.4;
                if (exposed) {
                    caught.add(p);
                }
            });
            threat = Threat.NONE;
            int before = room;
            for (ServerPlayer player : caught) {
                if (room == before) {
                    frighten(level, player, striking == Threat.MOTH ? "The moth found your light."
                            : "The tide took your legs.");
                }
            }
        }
    }

    private static void tickStatue(ServerLevel level) {
        if (statue == null) {
            return;
        }
        List<ServerPlayer> players = new ArrayList<>();
        everyone(level, players::add);
        ServerPlayer target = null;
        boolean watched = false;
        for (ServerPlayer player : players) {
            Vec3 to = statue.add(0, 1, 0).subtract(player.getEyePosition()).normalize();
            watched |= lit(player) && player.getLookAngle().dot(to) > 0.55;
            if (target == null || player.position().distanceTo(statue) < target.position().distanceTo(statue)) {
                target = player;
            }
        }
        if (watched || target == null || target.getX() < startX + 2) {
            return;
        }
        Vec3 step = target.position().subtract(statue).multiply(1, 0, 1);
        if (step.length() < 1) {
            STATUE.forEach(Entity::discard);
            STATUE.clear();
            statue = null;
            frighten(level, target, "Cold porcelain closed on your arm.");
            return;
        }
        statue = statue.add(step.normalize().scale(0.13));
        STATUE.forEach(part -> part.setPos(statue));
        if (now % 8 == 0) {
            sound(level, statue, SoundEvents.DECORATED_POT_STEP, 0.7f);
        }
    }

    private static void everyone(ServerLevel level, java.util.function.Consumer<ServerPlayer> action) {
        for (UUID id : List.copyOf(OIL.keySet())) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) {
                action.accept(player);
            }
        }
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.AMBIENT, 1.2f, pitch);
    }

    private LanternHalls() {}
}
