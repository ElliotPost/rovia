package dev.rovia.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.util.Mth;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Calamity Isle: a small island, a new disaster every round, and you only have to live. */
public final class Disasters {
    static final BlockPos CENTER = new BlockPos(3000, 150, 1400);
    private static final int HALF = 28;
    private static final int TOP = 22;

    private enum Kind {
        FLOOD("RISING FLOOD", "Climb as high as you can."),
        METEORS("METEOR SHOWER", "Keep moving and watch the sky."),
        TORNADO("TORNADO", "Keep well away from the funnel."),
        QUAKE("EARTHQUAKE", "Get clear of anything tall."),
        STORM("LIGHTNING STORM", "Get under a roof."),
        BLIZZARD("BLIZZARD", "Get under a roof or freeze."),
        ACID("ACID RAIN", "Get under a roof. Roofs don't last."),
        WAVE("TIDAL WAVE", "Get above the water line, high.");

        final String title;
        final String hint;

        Kind(String title, String hint) {
            this.title = title;
            this.hint = hint;
        }
    }

    private enum Phase { CALM, WARNING, STRIKING }

    /** A look for the island, with its own landmark. */
    private enum Isle {
        MEADOW("Meadow Village", Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.SAND, Blocks.STONE_BRICKS, Blocks.BRICKS,
                Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.OAK_LEAVES),
        DESERT("Sunbaked Outpost", Blocks.SAND, Blocks.SANDSTONE, Blocks.SAND, Blocks.CUT_SANDSTONE,
                Blocks.TERRACOTTA, Blocks.ACACIA_PLANKS, Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES),
        FROST("Frozen Harbour", Blocks.SNOW_BLOCK, Blocks.DIRT, Blocks.GRAVEL, Blocks.PACKED_ICE,
                Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES),
        JUNGLE("Wild Canopy", Blocks.MOSS_BLOCK, Blocks.DIRT, Blocks.SAND, Blocks.MOSSY_STONE_BRICKS,
                Blocks.BAMBOO_PLANKS, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES);

        final String title;
        final Block top;
        final Block soil;
        final Block shore;
        final Block tower;
        final Block walls;
        final Block planks;
        final Block log;
        final Block leaves;

        Isle(String title, Block top, Block soil, Block shore, Block tower, Block walls, Block planks, Block log,
                Block leaves) {
            this.title = title;
            this.top = top;
            this.soil = soil;
            this.shore = shore;
            this.tower = tower;
            this.walls = walls;
            this.planks = planks;
            this.log = log;
            this.leaves = leaves;
        }
    }

    private static final int MAX_FLYING = 180;
    private static final List<FallingBlockEntity> FLYING = new ArrayList<>();
    private static Isle isle = Isle.MEADOW;

    private static final class Survivor {
        boolean eternal;
        float health = 100;
        boolean alive;
        double fallFrom;
    }

    private static final class Meteor {
        Entity rock;
        Vec3 at;
        Vec3 target;
    }

    private static final Random RANDOM = new Random();
    private static final Map<UUID, Survivor> PLAYERS = new HashMap<>();
    private static final List<Meteor> METEORS = new ArrayList<>();
    private static final Set<BlockPos> WAVE = new HashSet<>();
    private static final List<Entity> FUNNEL = new ArrayList<>();
    private static Builder builder;
    private static Phase phase = Phase.CALM;
    private static Kind kind;
    private static long phaseEnds;
    private static long struck;
    private static long now;
    private static Vec3 twister;
    private static int water;

    public static boolean isPlaying(Entity entity) {
        return PLAYERS.containsKey(entity.getUUID());
    }

    static void join(ServerPlayer player, ServerLevel level) {
        if (PLAYERS.isEmpty()) {
            newIsland(level);
            phase = Phase.CALM;
            phaseEnds = now + 200;
        }
        Survivor survivor = PLAYERS.computeIfAbsent(player.getUUID(), id -> new Survivor());
        survivor.alive = phase != Phase.STRIKING;
        survivor.health = 100;
        survivor.eternal = Eternal.in(player);
        survivor.fallFrom = CENTER.getY() + 1;
        GameBook.stow(player);
        if (survivor.alive) {
            sendToShore(player, level);
        } else {
            toWatch(player, level);
        }
        player.sendSystemMessage(Component.literal("Calamity Isle: " + isle.title
                + ". Something bad is coming every round. Survive it."));
    }

    static void sendToShore(ServerPlayer player, ServerLevel level) {
        BlockPos shore = builder.at(RANDOM.nextInt(5) - 2, 1, 17);
        player.teleportTo(level, shore.getX() + 0.5, shore.getY(), shore.getZ() + 0.5, Set.of(),
                Mth.wrapDegrees(180 + 90f * builder.turns()), 0f, false);
    }

    private static void toWatch(ServerPlayer player, ServerLevel level) {
        Games.teleport(player, level, CENTER.getX() + 0.5, CENTER.getY() + TOP + 4, CENTER.getZ() + 0.5);
    }

    static void leave(ServerPlayer player) {
        if (PLAYERS.remove(player.getUUID()) != null) {
            player.removeEffect(MobEffects.SLOWNESS);
            if (PLAYERS.isEmpty()) {
                calm();
            }
        }
    }

    static void clear() {
        PLAYERS.clear();
        calm();
        phase = Phase.CALM;
    }

    private static void calm() {
        METEORS.forEach(m -> m.rock.discard());
        METEORS.clear();
        FUNNEL.forEach(Entity::discard);
        FUNNEL.clear();
        WAVE.clear();
        FLYING.forEach(Entity::discard);
        FLYING.clear();
    }

    /** Rebuilds with a different look from last time, turned a random way round. */
    private static void newIsland(ServerLevel level) {
        Isle last = isle;
        while (isle == last) {
            isle = Isle.values()[RANDOM.nextInt(Isle.values().length)];
        }
        builder = new Builder(level, CENTER, RANDOM.nextInt(4));
        build(builder);
    }

    // ---- the island, rebuilt whole before every round ----

    private static int ground(int x, int z) {
        double r = Math.sqrt(x * x + z * z);
        return r <= 19 ? 0 : (int) Math.max(-7, -(r - 19));
    }

    private static void build(Builder b) {
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                boolean edge = Math.abs(x) == HALF || Math.abs(z) == HALF;
                int ground = ground(x, z);
                for (int y = -7; y <= TOP; y++) {
                    Block block = edge ? Blocks.BARRIER
                            : y == -7 ? Blocks.STONE
                            : y <= ground ? (y == 0 ? isle.top : ground < 0 ? isle.shore : isle.soil)
                            : y <= -2 ? Blocks.WATER : Blocks.AIR;
                    b.set(x, y, z, block);
                }
            }
        }
        // A watch floor high above for the fallen.
        b.fill(-4, TOP + 3, -4, 4, TOP + 3, 4, Blocks.TINTED_GLASS);
        for (int i = -5; i <= 5; i++) {
            for (int y = TOP + 4; y <= TOP + 5; y++) {
                b.set(i, y, -5, Blocks.BARRIER);
                b.set(i, y, 5, Blocks.BARRIER);
                b.set(-5, y, i, Blocks.BARRIER);
                b.set(5, y, i, Blocks.BARRIER);
            }
        }
        // Lookout tower with a stair winding round it.
        b.fill(-12, 1, -12, -10, 12, -10, isle.tower);
        int[][] ring = {{-13, -13}, {-12, -13}, {-11, -13}, {-10, -13}, {-9, -13}, {-9, -12}, {-9, -11}, {-9, -10},
            {-9, -9}, {-10, -9}, {-11, -9}, {-12, -9}, {-13, -9}, {-13, -10}, {-13, -11}, {-13, -12}};
        for (int step = 0; step < 24; step++) {
            int[] at = ring[step % ring.length];
            b.set(at[0], 1 + step / 2, at[1], step % 2 == 0 ? Blocks.STONE_BRICK_SLAB : isle.tower);
        }
        b.fill(-14, 13, -14, -8, 13, -8, isle.planks);
        // Open above the top of the stair, with headroom for the last few steps.
        b.fill(-9, 13, -13, -9, 13, -10, Blocks.AIR);
        b.set(-10, 13, -13, Blocks.AIR);
        // A two storey house with a stair to the roof.
        for (int y = 1; y <= 8; y++) {
            for (int x = 5; x <= 13; x++) {
                for (int z = -12; z <= -4; z++) {
                    boolean wall = x == 5 || x == 13 || z == -12 || z == -4;
                    boolean door = z == -4 && x >= 8 && x <= 10 && y <= 3;
                    boolean window = wall && (y == 2 || y == 6) && (x + z) % 3 == 0;
                    if (y == 4 || y == 8) {
                        b.set(x, y, z, x <= 7 && z <= -10 && y == 4 ? Blocks.AIR : isle.planks);
                    } else if (wall) {
                        b.set(x, y, z, door ? Blocks.AIR : window ? Blocks.GLASS : isle.walls);
                    }
                }
            }
        }
        for (int i = 0; i < 4; i++) {
            b.fill(6 + (i > 2 ? 1 : 0), 1, -8 - i, 7 + (i > 2 ? 1 : 0), 1 + i, -8 - i, isle.planks);
        }
        // Outside steps from the ground to the roof.
        for (int i = 0; i < 8; i++) {
            b.fill(14, 1, -4 - i, 15, 1 + i, -4 - i, Blocks.COBBLESTONE);
        }
        // A squat stone shelter.
        b.fill(-14, 1, 4, -7, 4, 11, Blocks.COBBLED_DEEPSLATE);
        b.fill(-13, 1, 5, -8, 3, 10, Blocks.AIR);
        b.fill(-7, 1, 7, -7, 2, 8, Blocks.AIR);
        b.fill(-12, 4, 7, -11, 4, 8, Blocks.SEA_LANTERN);
        landmark(b);
        for (int[] tree : new int[][] {{-3, -14}, {2, 12}, {15, 1}, {-16, -2}}) {
            int tall = isle == Isle.JUNGLE ? 7 : isle == Isle.DESERT ? 3 : 4;
            b.fill(tree[0], 1, tree[1], tree[0], tall, tree[1], isle.log);
            b.fill(tree[0] - 2, tall, tree[1] - 2, tree[0] + 2, tall + 1, tree[1] + 2, isle.leaves);
            b.fill(tree[0] - 1, tall + 2, tree[1] - 1, tree[0] + 1, tall + 2, tree[1] + 1, isle.leaves);
        }
        b.set(0, 1, 0, Blocks.LANTERN);
    }

    /** The high ground on the south east corner, which differs from isle to isle. */
    private static void landmark(Builder b) {
        switch (isle) {
            case MEADOW -> {
                for (int y = 1; y <= 7; y++) {
                    int r = 8 - y;
                    for (int x = -r; x <= r; x++) {
                        for (int z = -r; z <= r; z++) {
                            if (x * x + z * z <= r * r) {
                                b.set(9 + x, y, 8 + z, y > 5 ? Blocks.ANDESITE : Blocks.STONE);
                            }
                        }
                    }
                }
            }
            case DESERT -> {
                // A stepped pyramid.
                for (int y = 1; y <= 7; y++) {
                    int r = 7 - y;
                    b.fill(8 - r, y, 7 - r, 8 + r, y, 7 + r, y % 3 == 0 ? Blocks.ORANGE_TERRACOTTA : Blocks.SANDSTONE);
                }
            }
            case FROST -> {
                // A beached ship with a mast to climb to.
                for (int x = 3; x <= 15; x++) {
                    int half = x < 5 || x > 13 ? 1 : 3;
                    b.fill(x, 1, 8 - half, x, 3, 8 + half, Blocks.SPRUCE_PLANKS);
                    b.fill(x, 4, 8 - half, x, 4, 8 - half, Blocks.SPRUCE_FENCE);
                    b.fill(x, 4, 8 + half, x, 4, 8 + half, Blocks.SPRUCE_FENCE);
                }
                for (int step = 1; step <= 3; step++) {
                    b.fill(6 + step, step, 12, 6 + step, step, 13, Blocks.SPRUCE_PLANKS);
                }
                b.fill(10, 4, 8, 10, 12, 8, Blocks.SPRUCE_LOG);
                b.fill(8, 7, 8, 12, 10, 8, Blocks.WHITE_WOOL);
            }
            case JUNGLE -> {
                // A platform in the trees, reached by a ramp of logs.
                for (int[] post : new int[][] {{6, 5}, {12, 5}, {6, 11}, {12, 11}}) {
                    b.fill(post[0], 1, post[1], post[0], 7, post[1], Blocks.JUNGLE_LOG);
                }
                b.fill(6, 7, 5, 12, 7, 11, Blocks.JUNGLE_PLANKS);
                for (int step = 1; step <= 7; step++) {
                    b.fill(13, step, 13 - step, 13, step, 13 - step, Blocks.JUNGLE_PLANKS);
                }
            }
        }
    }

    // ---- rounds ----

    static void tick(MinecraftServer server) {
        now++;
        if (PLAYERS.isEmpty()) {
            return;
        }
        ServerLevel level = server.overworld();
        if (!level.isPositionEntityTicking(CENTER)) {
            return;
        }
        List<ServerPlayer> players = new ArrayList<>();
        for (UUID id : PLAYERS.keySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                player.getFoodData().setFoodLevel(20);
                players.add(player);
            }
        }
        switch (phase) {
            case CALM -> {
                if (now % 20 == 0) {
                    players.forEach(p -> say(p, "Next disaster in " + Math.max(0, (phaseEnds - now) / 20) + "s"));
                }
                if (now >= phaseEnds) {
                    Kind[] kinds = Kind.values();
                    Kind last = kind;
                    do {
                        kind = kinds[RANDOM.nextInt(kinds.length)];
                    } while (kind == last);
                    phase = Phase.WARNING;
                    phaseEnds = now + 140;
                    players.forEach(p -> title(p, "§c" + kind.title));
                    players.forEach(p -> p.sendSystemMessage(Component.literal(kind.title + ": " + kind.hint)));
                    sound(level, Vec3.atCenterOf(CENTER), SoundEvents.RAID_HORN.value(), 1f);
                }
            }
            case WARNING -> {
                if (now % 10 == 0) {
                    players.forEach(p -> say(p, kind.hint + "  " + ((phaseEnds - now) / 20 + 1)));
                }
                if (now >= phaseEnds) {
                    phase = Phase.STRIKING;
                    struck = now;
                    phaseEnds = now + 800;
                    water = -2;
                    twister = new Vec3(CENTER.getX() - 20, CENTER.getY() + 1, CENTER.getZ() + RANDOM.nextInt(20) - 10);
                }
            }
            case STRIKING -> {
                strike(level, players);
                for (ServerPlayer player : players) {
                    survive(level, player, PLAYERS.get(player.getUUID()));
                }
                boolean anyone = PLAYERS.values().stream().anyMatch(s -> s.alive);
                if (now >= phaseEnds || !anyone) {
                    finish(level, players);
                }
            }
        }
    }

    private static void finish(ServerLevel level, List<ServerPlayer> players) {
        calm();
        newIsland(level);
        players.forEach(p -> p.sendSystemMessage(Component.literal("New island: " + isle.title)));
        for (ServerPlayer player : players) {
            Survivor survivor = PLAYERS.get(player.getUUID());
            SaveData.PlayerData data = SaveData.of(player.getUUID());
            if (survivor.alive) {
                data.isleSurvived++;
                title(player, "§aYOU SURVIVED");
            }
            player.sendSystemMessage(Component.literal("Disasters survived: " + data.isleSurvived));
            player.removeEffect(MobEffects.SLOWNESS);
            survivor.alive = true;
            survivor.health = 100;
            survivor.fallFrom = CENTER.getY() + 1;
            sendToShore(player, level);
        }
        phase = Phase.CALM;
        phaseEnds = now + 240;
        SaveData.save();
    }

    /** Health, drowning, falling and the sea, counted by the game so nobody dies for real. */
    private static void survive(ServerLevel level, ServerPlayer player, Survivor survivor) {
        if (!survivor.alive) {
            return;
        }
        if (player.onGround() || player.isInWater()) {
            double fell = survivor.fallFrom - player.getY();
            if (fell > 4 && !player.isInWater()) {
                hurt(survivor, (float) (fell - 3) * 7);
            }
            survivor.fallFrom = player.getY();
        } else {
            survivor.fallFrom = Math.max(survivor.fallFrom, player.getY());
        }
        if (now % 10 == 0 && player.isInWater()) {
            hurt(survivor, player.isUnderWater() ? 8 : 3);
        }
        if (survivor.health <= 0 || player.getY() < CENTER.getY() - 10) {
            survivor.alive = false;
            player.removeEffect(MobEffects.SLOWNESS);
            title(player, "§cYOU DIDN'T MAKE IT");
            sound(level, player.position(), SoundEvents.PLAYER_DEATH, 1f);
            toWatch(player, level);
        } else if (now % 5 == 0) {
            say(player, kind.title + "   Health " + Math.round(survivor.health) + "   "
                    + Math.max(0, (phaseEnds - now) / 20) + "s left");
        }
    }

    private static void hurt(Survivor survivor, float amount) {
        if (!survivor.eternal) {
            survivor.health -= amount;
        }
    }

    private static void strike(ServerLevel level, List<ServerPlayer> players) {
        long age = now - struck;
        switch (kind) {
            case FLOOD -> {
                if (age % 60 == 0 && water < 10) {
                    water++;
                    for (int x = -HALF + 1; x < HALF; x++) {
                        for (int z = -HALF + 1; z < HALF; z++) {
                            if (level.getBlockState(CENTER.offset(x, water, z)).isAir()) {
                                builder.set(x, water, z, Blocks.WATER);
                            }
                        }
                    }
                    sound(level, Vec3.atCenterOf(CENTER.above(water)), SoundEvents.AMBIENT_UNDERWATER_ENTER, 0.6f);
                }
            }
            case METEORS -> meteors(level, players);
            case TORNADO -> tornado(level, players);
            case QUAKE -> {
                if (age % 3 == 0) {
                    crumble(level, 1);
                }
                if (age % 15 == 0) {
                    sound(level, Vec3.atCenterOf(CENTER), SoundEvents.WARDEN_EMERGE, 0.5f);
                    for (ServerPlayer player : players) {
                        if (player.onGround() && PLAYERS.get(player.getUUID()).alive) {
                            push(player, new Vec3((RANDOM.nextDouble() - 0.5) * 0.4, 0.2, (RANDOM.nextDouble() - 0.5) * 0.4));
                        }
                    }
                }
            }
            case STORM -> {
                if (age % 14 == 0) {
                    lightning(level, players);
                }
            }
            case BLIZZARD, ACID -> {
                boolean acid = kind == Kind.ACID;
                ParticleOptions flake = acid ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.SNOWFLAKE;
                for (ServerPlayer player : players) {
                    Survivor survivor = PLAYERS.get(player.getUUID());
                    level.sendParticles(flake, player.getX(), player.getY() + 3, player.getZ(), 40, 6, 2, 6, 0.02);
                    if (survivor.alive && !covered(level, player.blockPosition()) && age % 10 == 0) {
                        hurt(survivor, acid ? 6 : 5);
                        if (!acid) {
                            player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 0, false, false, false));
                        }
                    }
                }
                if (acid && age % 4 == 0) {
                    dissolve(level);
                }
            }
            case WAVE -> wave(level, players, age);
        }
    }

    private static void meteors(ServerLevel level, List<ServerPlayer> players) {
        if (now % 8 == 0 && !players.isEmpty()) {
            Meteor meteor = new Meteor();
            Vec3 aim = RANDOM.nextInt(4) == 0 ? players.get(RANDOM.nextInt(players.size())).position()
                    : Vec3.atCenterOf(CENTER.offset(RANDOM.nextInt(39) - 19, 0, RANDOM.nextInt(39) - 19));
            BlockPos column = BlockPos.containing(aim.x, CENTER.getY(), aim.z);
            meteor.target = new Vec3(aim.x, surface(level, column) + 1, aim.z);
            meteor.at = meteor.target.add(8, 24, 4);
            meteor.rock = Props.block(level, meteor.at, Blocks.MAGMA_BLOCK, 0f, 1.5f, 1.5f, 1.5f);
            METEORS.add(meteor);
        }
        for (Meteor meteor : List.copyOf(METEORS)) {
            Vec3 way = meteor.target.subtract(meteor.at);
            level.sendParticles(ParticleTypes.FLAME, meteor.target.x, meteor.target.y + 0.1, meteor.target.z,
                    3, 0.8, 0, 0.8, 0);
            if (way.length() > 1) {
                meteor.at = meteor.at.add(way.normalize().scale(1));
                meteor.rock.setPos(meteor.at);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, meteor.at.x, meteor.at.y + 1, meteor.at.z,
                        2, 0.3, 0.3, 0.3, 0);
                continue;
            }
            meteor.rock.discard();
            METEORS.remove(meteor);
            crater(level, BlockPos.containing(meteor.target).below(), 2);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, meteor.target.x, meteor.target.y, meteor.target.z,
                    1, 0, 0, 0, 0);
            sound(level, meteor.target, SoundEvents.GENERIC_EXPLODE.value(), 0.9f);
            for (ServerPlayer player : players) {
                if (player.position().distanceTo(meteor.target) < 3.5) {
                    hurt(PLAYERS.get(player.getUUID()), 35);
                    push(player, player.position().subtract(meteor.target).normalize().add(0, 0.5, 0));
                }
            }
        }
    }

    private static void tornado(ServerLevel level, List<ServerPlayer> players) {
        if (FUNNEL.isEmpty()) {
            for (int i = 0; i < 10; i++) {
                float width = 1.2f + i * 0.7f;
                FUNNEL.add(Props.block(level, twister, Blocks.LIGHT_GRAY_STAINED_GLASS, i * 1.6f, width, 1.4f, width));
            }
        }
        // It wanders, leaning toward whoever is closest.
        Vec3 toward = Vec3.atCenterOf(CENTER).subtract(twister);
        for (ServerPlayer player : players) {
            if (PLAYERS.get(player.getUUID()).alive) {
                toward = player.position().subtract(twister);
            }
        }
        twister = twister.add(toward.multiply(1, 0, 1).normalize().scale(0.09))
                .add(Math.sin(now * 0.07) * 0.08, 0, Math.cos(now * 0.05) * 0.08);
        for (int i = 0; i < FUNNEL.size(); i++) {
            FUNNEL.get(i).setPos(twister.add(Math.sin(now * 0.3 + i) * i * 0.12, 0, Math.cos(now * 0.3 + i) * i * 0.12));
        }
        level.sendParticles(ParticleTypes.CLOUD, twister.x, twister.y + 2, twister.z, 8, 1.5, 2, 1.5, 0.1);
        if (now % 4 == 0) {
            BlockPos at = BlockPos.containing(twister).offset(RANDOM.nextInt(7) - 3, RANDOM.nextInt(9),
                    RANDOM.nextInt(7) - 3);
            crater(level, at, 1);
        }
        if (now % 20 == 0) {
            sound(level, twister, SoundEvents.ELYTRA_FLYING, 0.6f);
        }
        for (ServerPlayer player : players) {
            Vec3 pull = twister.subtract(player.position()).multiply(1, 0, 1);
            if (pull.length() < 8 && PLAYERS.get(player.getUUID()).alive && now % 2 == 0) {
                push(player, pull.normalize().scale(0.14).add(0, pull.length() < 3 ? 0.35 : 0.02, 0)
                        .add(player.getDeltaMovement().multiply(1, 0.5, 1)));
                if (pull.length() < 3 && now % 10 == 0) {
                    hurt(PLAYERS.get(player.getUUID()), 7);
                }
            }
        }
    }

    private static void lightning(ServerLevel level, List<ServerPlayer> players) {
        BlockPos column = CENTER.offset(RANDOM.nextInt(39) - 19, 0, RANDOM.nextInt(39) - 19);
        if (!players.isEmpty() && RANDOM.nextInt(6) == 0) {
            column = players.get(RANDOM.nextInt(players.size())).blockPosition().atY(CENTER.getY());
        }
        // It hits the highest thing in that spot, so a roof takes it for you.
        Vec3 hit = Vec3.atBottomCenterOf(column.atY(surface(level, column) + 1));
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
        bolt.setPos(hit);
        bolt.setVisualOnly(true);
        level.addFreshEntity(bolt);
        for (ServerPlayer player : players) {
            if (player.position().distanceTo(hit) < 2.5) {
                hurt(PLAYERS.get(player.getUUID()), 34);
            }
        }
    }

    private static void wave(ServerLevel level, List<ServerPlayer> players, long age) {
        // Two passes of a wall of water, each a little taller.
        long pass = age / 320;
        int x = (int) (-HALF + 1 + age % 320 / 5);
        if (age % 5 != 0 || pass > 1) {
            return;
        }
        for (BlockPos pos : List.copyOf(WAVE)) {
            if (pos.getX() - CENTER.getX() < x - 4 || age % 320 == 0) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                WAVE.remove(pos);
            }
        }
        if (x >= HALF) {
            return;
        }
        for (int z = -HALF + 1; z < HALF; z++) {
            for (int y = -1; y <= 6 + pass * 2; y++) {
                BlockPos pos = CENTER.offset(x, y, z);
                BlockState state = level.getBlockState(pos);
                // The wave carries off glass, and much of the leaves and timber.
                if (state.is(Blocks.GLASS) || state.is(BlockTags.LEAVES) && RANDOM.nextBoolean()
                        || state.is(BlockTags.PLANKS) && RANDOM.nextInt(4) == 0) {
                    fling(level, pos, scatter(0.2, 0.5).add(0.6, 0, 0));
                    state = level.getBlockState(pos);
                }
                if (state.isAir()) {
                    builder.set(x, y, z, Blocks.WATER);
                    WAVE.add(pos);
                }
            }
        }
        sound(level, Vec3.atCenterOf(CENTER.offset(x, 2, 0)), SoundEvents.GENERIC_SPLASH, 0.5f);
        for (ServerPlayer player : players) {
            if (player.isInWater() && PLAYERS.get(player.getUUID()).alive) {
                hurt(PLAYERS.get(player.getUUID()), 8);
                push(player, new Vec3(0.7, 0.1, 0));
            }
        }
    }

    /** The y of the highest block in a column, relative to the world. */
    private static int surface(ServerLevel level, BlockPos column) {
        for (int y = CENTER.getY() + TOP; y > CENTER.getY() - 7; y--) {
            BlockState state = level.getBlockState(column.atY(y));
            if (!state.isAir() && !state.is(Blocks.BARRIER)) {
                return y;
            }
        }
        return CENTER.getY();
    }

    private static boolean covered(ServerLevel level, BlockPos feet) {
        return surface(level, feet) > feet.getY() + 1;
    }

    /** Tears a block loose. It flies as a falling block and is a block again where it lands. */
    private static void fling(ServerLevel level, BlockPos pos, Vec3 velocity) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty() || state.is(Blocks.BARRIER)) {
            return;
        }
        FLYING.removeIf(Entity::isRemoved);
        if (FLYING.size() >= MAX_FLYING) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            return;
        }
        FallingBlockEntity block = FallingBlockEntity.fall(level, pos, state);
        // Landing somewhere it can't sit must not leave an item behind.
        block.dropItem = false;
        block.setDeltaMovement(velocity);
        block.hurtMarked = true;
        FLYING.add(block);
    }

    private static Vec3 scatter(double sideways, double up) {
        return new Vec3((RANDOM.nextDouble() - 0.5) * sideways * 2, up * (0.6 + RANDOM.nextDouble() * 0.8),
                (RANDOM.nextDouble() - 0.5) * sideways * 2);
    }

    /** Throws out the blocks above the ground around a point; the island itself stays. */
    private static void crater(ServerLevel level, BlockPos at, int radius) {
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-radius, -radius, -radius), at.offset(radius, radius, radius))) {
            if (pos.getY() > CENTER.getY() && pos.getY() <= CENTER.getY() + TOP && pos.distSqr(at) <= radius * radius + 1
                    && !level.getBlockState(pos).is(Blocks.BARRIER)) {
                Vec3 out = Vec3.atCenterOf(pos).subtract(Vec3.atCenterOf(at));
                Vec3 push = switch (kind) {
                    // The funnel whirls them round and up.
                    case TORNADO -> new Vec3(-out.z, 0, out.x).normalize().scale(0.5).add(scatter(0.2, 0.9));
                    case METEORS -> out.normalize().scale(0.45).add(scatter(0.15, 0.6));
                    default -> scatter(0.25, 0.35);
                };
                fling(level, pos.immutable(), push);
            }
        }
    }

    private static void crumble(ServerLevel level, int radius) {
        for (int tries = 0; tries < 30; tries++) {
            BlockPos pos = CENTER.offset(RANDOM.nextInt(33) - 16, 1 + RANDOM.nextInt(13), RANDOM.nextInt(33) - 16);
            BlockState state = level.getBlockState(pos);
            if (!state.isAir()) {
                level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        4, 0.5, 0.5, 0.5, 0);
                crater(level, pos, radius);
                return;
            }
        }
    }

    private static void dissolve(ServerLevel level) {
        BlockPos column = CENTER.offset(RANDOM.nextInt(37) - 18, 0, RANDOM.nextInt(37) - 18);
        BlockPos top = column.atY(surface(level, column));
        BlockState state = level.getBlockState(top);
        if (top.getY() > CENTER.getY() && (state.is(BlockTags.LEAVES) || state.is(BlockTags.PLANKS)
                || state.is(Blocks.GLASS))) {
            level.setBlock(top, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static void push(ServerPlayer player, Vec3 velocity) {
        player.setDeltaMovement(velocity);
        player.hurtMarked = true;
    }

    private static void title(ServerPlayer player, String text) {
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(text)));
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.AMBIENT, 2f, pitch);
    }
}
