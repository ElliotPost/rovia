package dev.rovia.game;

import dev.rovia.mixin.MannequinInvoker;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Midnight Manor: a murder mystery. One Stalker with a knife, one Warden with a revolver, and
 * guests who only have their wits. Empty places are filled by computer guests.
 */
public final class Mystery {
    static final BlockPos CENTER = new BlockPos(3000, 180, 2000);
    private static final int GUESTS = 8;
    private static final int ROUND_TICKS = 180 * 20;
    private static final String[] NAMES = {"Ash", "Briar", "Coral", "Dune", "Ember", "Fern", "Glen", "Hazel"};

    private enum Role { STALKER, WARDEN, GUEST }

    private enum Phase { WAITING, PLAYING, ENDED }

    /** What the house is tonight. */
    private enum Theme {
        MANOR("The Old Manor", Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.OAK_PLANKS,
                Blocks.POLISHED_BLACKSTONE, Blocks.QUARTZ_BLOCK, Blocks.MANGROVE_PLANKS, Blocks.DARK_OAK_PLANKS),
        MUSEUM("The Night Museum", Blocks.SMOOTH_STONE, Blocks.POLISHED_ANDESITE, Blocks.POLISHED_DIORITE,
                Blocks.POLISHED_DEEPSLATE, Blocks.SMOOTH_QUARTZ, Blocks.QUARTZ_BRICKS, Blocks.STONE_BRICKS),
        LODGE("The Winter Lodge", Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS, Blocks.SPRUCE_PLANKS,
                Blocks.PACKED_ICE, Blocks.SNOW_BLOCK, Blocks.STRIPPED_SPRUCE_WOOD, Blocks.COBBLESTONE),
        LINER("The Drifting Liner", Blocks.BIRCH_PLANKS, Blocks.OAK_PLANKS, Blocks.BIRCH_PLANKS,
                Blocks.RED_TERRACOTTA, Blocks.SMOOTH_SANDSTONE, Blocks.WHITE_CONCRETE, Blocks.BLUE_TERRACOTTA);

        final String title;
        final Block west;
        final Block east;
        final Block middle;
        final Block dark;
        final Block light;
        final Block walls;
        final Block base;

        Theme(String title, Block west, Block east, Block middle, Block dark, Block light, Block walls, Block base) {
            this.title = title;
            this.west = west;
            this.east = east;
            this.middle = middle;
            this.dark = dark;
            this.light = light;
            this.walls = walls;
            this.base = base;
        }
    }

    private static Theme theme = Theme.MANOR;

    private static final class Actor {
        UUID player;
        Mannequin body;
        String name;
        Role role = Role.GUEST;
        boolean alive = true;
        long readyAt;
        // Computer guests only.
        Vec3 goal;
        Actor suspect;
        int aiming;
        int coins;
    }

    private static final Random RANDOM = new Random();
    private static final Set<UUID> PLAYERS = new HashSet<>();
    private static final List<Actor> ACTORS = new ArrayList<>();
    private static final List<Entity> PROPS = new ArrayList<>();
    private static final List<Entity> COINS = new ArrayList<>();
    private static Entity droppedRevolver;
    private static Phase phase = Phase.WAITING;
    private static long phaseEnds;
    private static long now;

    public static boolean isPlaying(Entity entity) {
        return PLAYERS.contains(entity.getUUID());
    }

    /** Computer guests can't be hurt the ordinary way. */
    public static boolean isGuest(Entity entity) {
        return ACTORS.stream().anyMatch(a -> a.body == entity);
    }

    static void join(ServerPlayer player, ServerLevel level) {
        if (PLAYERS.isEmpty()) {
            build(new Builder(level, CENTER));
            phase = Phase.WAITING;
            phaseEnds = now + 100;
        }
        PLAYERS.add(player.getUUID());
        GameBook.stow(player);
        if (phase == Phase.PLAYING) {
            toGallery(player, level);
            player.sendSystemMessage(Component.literal("A round is running. Watch from the gallery until it ends."));
        } else {
            sendToFloor(player, level);
        }
        player.sendSystemMessage(Component.literal("Midnight Manor. Stalker: left click to stab, right click to"
                + " throw. Warden: right click to fire, but shoot an innocent and you both fall."));
    }

    static void sendToFloor(ServerPlayer player, ServerLevel level) {
        Games.teleport(player, level, CENTER.getX() + 0.5 + RANDOM.nextInt(7) - 3, CENTER.getY() + 1,
                CENTER.getZ() + 0.5 + RANDOM.nextInt(7) - 3);
    }

    private static void toGallery(ServerPlayer player, ServerLevel level) {
        Games.teleport(player, level, CENTER.getX() + 0.5, CENTER.getY() + 10, CENTER.getZ() + 22.5);
    }

    static void leave(ServerPlayer player) {
        if (!PLAYERS.remove(player.getUUID())) {
            return;
        }
        GameBook.disarm(player);
        ServerLevel level = (ServerLevel) player.level();
        for (Actor actor : List.copyOf(ACTORS)) {
            if (player.getUUID().equals(actor.player) && actor.alive) {
                eliminate(level, actor, false);
            }
        }
        if (PLAYERS.isEmpty()) {
            clear();
        }
    }

    static void clear() {
        PLAYERS.clear();
        reset();
        phase = Phase.WAITING;
    }

    private static void reset() {
        ACTORS.stream().filter(a -> a.body != null).forEach(a -> a.body.discard());
        ACTORS.clear();
        PROPS.forEach(Entity::discard);
        PROPS.clear();
        COINS.forEach(Entity::discard);
        COINS.clear();
        if (droppedRevolver != null) {
            droppedRevolver.discard();
            droppedRevolver = null;
        }
    }

    // ---- map ----

    /** A new theme, a new spread of open walls and new furniture every time. */
    private static void build(Builder b) {
        Theme last = theme;
        while (theme == last) {
            theme = Theme.values()[RANDOM.nextInt(Theme.values().length)];
        }
        // Some stretches of inner wall are knocked through: x wall or z wall, which line, which third.
        boolean[][][] open = new boolean[2][2][3];
        for (boolean[][] axis : open) {
            for (boolean[] line : axis) {
                for (int i = 0; i < line.length; i++) {
                    line[i] = RANDOM.nextInt(4) == 0;
                }
            }
        }
        for (int x = -24; x <= 24; x++) {
            for (int z = -24; z <= 24; z++) {
                boolean inside = Math.abs(x) <= 20 && Math.abs(z) <= 20;
                boolean wall = Math.abs(x) == 21 && Math.abs(z) <= 21 || Math.abs(z) == 21 && Math.abs(x) <= 21;
                if (inside) {
                    b.fill(x, 1, z, x, 8, z, Blocks.AIR);
                    boolean hall = Math.abs(x) < 7 && Math.abs(z) < 7;
                    b.set(x, 0, z, hall ? ((x + z & 1) == 0 ? theme.dark : theme.light)
                            : x < -7 ? theme.west : x > 7 ? theme.east : theme.middle);
                } else {
                    b.set(x, 0, z, Blocks.STONE_BRICKS);
                }
                // The gallery: a glass walk above the walls, railed so nobody drops in.
                if (!inside) {
                    b.set(x, 9, z, Blocks.TINTED_GLASS);
                    if (Math.abs(x) == 24 || Math.abs(z) == 24 || Math.abs(x) == 21 && Math.abs(z) <= 21
                            || Math.abs(z) == 21 && Math.abs(x) <= 21) {
                        b.set(x, 10, z, Blocks.BARRIER);
                        b.set(x, 11, z, Blocks.BARRIER);
                    }
                }
                boolean inner = inside && (Math.abs(x) == 7 || Math.abs(z) == 7);
                // A doorway three wide in the middle of every stretch of inner wall.
                boolean doorway = Math.abs(x) == 7 && (Math.abs(z) <= 1 || Math.abs(Math.abs(z) - 14) <= 1)
                        || Math.abs(z) == 7 && (Math.abs(x) <= 1 || Math.abs(Math.abs(x) - 14) <= 1);
                boolean knocked = inner && (Math.abs(x) == 7 && Math.abs(z) != 7
                        && open[0][x < 0 ? 0 : 1][z < -7 ? 0 : z > 7 ? 2 : 1]
                        || Math.abs(z) == 7 && Math.abs(x) != 7 && open[1][z < 0 ? 0 : 1][x < -7 ? 0 : x > 7 ? 2 : 1]);
                if (wall || inner && !knocked) {
                    for (int y = 1; y <= 5; y++) {
                        b.set(x, y, z, doorway && y <= 3 ? Blocks.AIR
                                : y == 1 ? theme.base
                                : y == 5 ? Blocks.STRIPPED_DARK_OAK_LOG
                                : wall && (x + z) % 7 == 0 && y >= 2 && y <= 3 ? Blocks.TINTED_GLASS
                                : theme.walls);
                    }
                }
                if (inside && !inner && (Math.abs(x) == 8 || Math.abs(x) == 20) && (Math.abs(z) == 8 || Math.abs(z) == 20)) {
                    b.set(x, 1, z, Blocks.DARK_OAK_FENCE);
                    b.set(x, 2, z, Blocks.LANTERN);
                }
            }
        }
        for (int x = -5; x <= 5; x += 10) {
            for (int z = -5; z <= 5; z += 10) {
                b.fill(x, 1, z, x, 4, z, theme == Theme.LODGE ? Blocks.SPRUCE_LOG : Blocks.QUARTZ_PILLAR);
                b.set(x, 5, z, Blocks.SHROOMLIGHT);
            }
        }
        centrepiece(b);
        // Furniture stays in the corners, leaving clear lines from each door to each middle.
        for (int cx = -14; cx <= 14; cx += 14) {
            for (int cz = -14; cz <= 14; cz += 14) {
                if (cx == 0 && cz == 0) {
                    continue;
                }
                int style = RANDOM.nextInt(5);
                for (int sx = -1; sx <= 1; sx += 2) {
                    for (int sz = -1; sz <= 1; sz += 2) {
                        furnish(b, style, cx + sx * 4, cz + sz * 4, sx);
                    }
                }
                b.set(cx, 0, cz, Blocks.SEA_LANTERN);
                b.set(cx, 1, cz, theme == Theme.LODGE ? Blocks.WHITE_CARPET : Blocks.RED_CARPET);
            }
        }
    }

    /** The great hall's feature, set against its north side. */
    private static void centrepiece(Builder b) {
        switch (theme) {
            case MANOR, LODGE -> {
                b.fill(-3, 1, -6, -3, 3, -6, Blocks.BRICKS);
                b.fill(3, 1, -6, 3, 3, -6, Blocks.BRICKS);
                b.fill(-3, 3, -6, 3, 3, -6, Blocks.BRICKS);
                b.set(-1, 1, -6, Blocks.SOUL_LANTERN);
                b.set(1, 1, -6, Blocks.SOUL_LANTERN);
            }
            case MUSEUM -> {
                // Great bones arching over the north door, on plinths either side of it.
                for (int side = -1; side <= 1; side += 2) {
                    b.fill(side * 2, 1, -5, side * 4, 1, -4, Blocks.SMOOTH_STONE_SLAB);
                    b.fill(side * 2, 1, -5, side * 2, 3, -5, Blocks.BONE_BLOCK);
                    b.fill(side * 4, 1, -5, side * 4, 3, -5, Blocks.BONE_BLOCK);
                }
                b.fill(-4, 4, -5, 4, 4, -5, Blocks.BONE_BLOCK);
                b.fill(4, 4, -5, 5, 5, -5, Blocks.BONE_BLOCK);
            }
            case LINER -> {
                // The ship's bar, in two halves with the way out between them.
                for (int side = -1; side <= 1; side += 2) {
                    b.fill(side * 2, 1, -5, side * 4, 1, -5, Blocks.DARK_OAK_PLANKS);
                    b.set(side * 2, 2, -5, Blocks.CANDLE);
                    b.set(side * 4, 2, -5, Blocks.CANDLE);
                    b.fill(side * 2, 1, -6, side * 4, 3, -6, Blocks.BOOKSHELF);
                }
            }
        }
    }

    private static void furnish(Builder b, int style, int x, int z, int sx) {
        switch (style) {
            case 0 -> b.fill(x, 1, z, x + sx, 3, z, Blocks.BOOKSHELF);
            case 1 -> {
                b.set(x, 1, z, Blocks.BARREL);
                b.set(x + sx, 1, z, Blocks.SMOKER);
                b.set(x, 2, z, Blocks.LANTERN);
            }
            case 2 -> {
                b.set(x, 1, z, Blocks.DARK_OAK_SLAB);
                b.set(x + sx, 1, z, Blocks.DARK_OAK_STAIRS);
                b.set(x, 2, z, Blocks.CANDLE);
            }
            case 3 -> {
                b.set(x, 1, z, Blocks.RED_WOOL);
                b.set(x + sx, 1, z, Blocks.WHITE_WOOL);
            }
            default -> {
                b.set(x, 1, z, Blocks.COMPOSTER);
                b.set(x, 2, z, Blocks.AZALEA);
                b.fill(x + sx, 1, z, x + sx, 2, z, theme.base);
            }
        }
    }

    // ---- rounds ----

    private static void start(ServerLevel level) {
        reset();
        build(new Builder(level, CENTER));
        tell(level, "Tonight: " + theme.title);
        for (UUID id : PLAYERS) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) {
                Actor actor = new Actor();
                actor.player = id;
                actor.name = player.getScoreboardName();
                ACTORS.add(actor);
                GameBook.disarm(player);
                sendToFloor(player, level);
            }
        }
        for (int i = 0; ACTORS.size() < GUESTS; i++) {
            Actor actor = new Actor();
            actor.name = NAMES[i % NAMES.length];
            actor.body = EntityType.MANNEQUIN.create(level, EntitySpawnReason.TRIGGERED);
            ((MannequinInvoker) actor.body).rovia$setHideDescription(true);
            actor.body.setCustomName(Component.literal(actor.name));
            actor.body.setCustomNameVisible(true);
            Vec3 at = roomCenter(i % 8 < 4 ? i % 8 : i % 8 + 1);
            actor.body.setPos(at);
            Skins.wear(actor.body, actor.name);
            Props.adopt(level, actor.body);
            ACTORS.add(actor);
        }
        List<Actor> order = new ArrayList<>(ACTORS);
        Collections.shuffle(order, RANDOM);
        // Eternal players get the revolver, the best thing in the house.
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).player != null && SaveData.boosted(order.get(i).player)) {
                Collections.swap(order, i, 1);
                break;
            }
        }
        order.get(0).role = Role.STALKER;
        order.get(1).role = Role.WARDEN;
        order.get(0).readyAt = now + 160;
        for (Actor actor : ACTORS) {
            ServerPlayer player = playerOf(level, actor);
            if (player != null) {
                title(player, switch (actor.role) {
                    case STALKER -> "§cYou are the STALKER";
                    case WARDEN -> "§9You are the WARDEN";
                    case GUEST -> "§aYou are a GUEST";
                });
                if (actor.role == Role.STALKER) {
                    GameBook.arm(player, new ItemStack(Items.IRON_SWORD), "Stalker's Knife");
                } else if (actor.role == Role.WARDEN) {
                    GameBook.arm(player, new ItemStack(Items.CROSSBOW), "Warden's Revolver");
                }
            }
        }
        phase = Phase.PLAYING;
        phaseEnds = now + ROUND_TICKS;
    }

    private static void end(ServerLevel level, boolean guestsWin, String how) {
        String stalker = ACTORS.stream().filter(a -> a.role == Role.STALKER).map(a -> a.name).findFirst().orElse("?");
        for (UUID id : PLAYERS) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player == null) {
                continue;
            }
            title(player, guestsWin ? "§aGUESTS WIN" : "§cTHE STALKER WINS");
            player.sendSystemMessage(Component.literal(how + " The Stalker was " + stalker + "."));
            for (Actor actor : ACTORS) {
                if (id.equals(actor.player) && guestsWin != (actor.role == Role.STALKER)) {
                    SaveData.of(id).manorWins++;
                }
            }
            GameBook.disarm(player);
        }
        phase = Phase.ENDED;
        phaseEnds = now + 160;
        SaveData.save();
    }

    private static void eliminate(ServerLevel level, Actor actor, boolean leaveBody) {
        if (actor.player != null && SaveData.boosted(actor.player)) {
            return;
        }
        actor.alive = false;
        Vec3 where = actor.body != null ? actor.body.position()
                : playerOf(level, actor) != null ? playerOf(level, actor).position() : null;
        if (leaveBody && where != null) {
            PROPS.add(Props.block(level, where, Blocks.RED_CARPET, 0f, 1.6f, 0.6f, 1.6f));
            PROPS.add(Props.block(level, where, Blocks.GRAY_WOOL, 0.05f, 1.4f, 0.3f, 0.5f));
            PROPS.add(Props.block(level, where.add(0.8, 0, 0), Blocks.BROWN_WOOL, 0.05f, 0.4f, 0.4f, 0.4f));
        }
        if (actor.body != null) {
            actor.body.discard();
        } else {
            ServerPlayer player = playerOf(level, actor);
            if (player != null && PLAYERS.contains(actor.player)) {
                GameBook.disarm(player);
                toGallery(player, level);
            }
        }
        // The revolver stays where its owner fell.
        if (actor.role == Role.WARDEN && where != null && droppedRevolver == null) {
            droppedRevolver = Props.block(level, where.add(0, 0.2, 0), Blocks.IRON_BLOCK, 0f, 0.6f, 0.2f, 0.2f);
            droppedRevolver.setGlowingTag(true);
            tell(level, "The Warden is down. Their revolver is on the floor.");
        }
    }

    private static void stab(ServerLevel level, Actor killer, Actor victim) {
        sound(level, victim.body != null ? victim.body.position() : playerOf(level, victim).position(),
                SoundEvents.PLAYER_ATTACK_CRIT, 0.6f);
        // Anyone who can see it now knows who did it.
        for (Actor witness : ACTORS) {
            if (witness.body != null && witness.alive && witness != victim && sees(level, witness.body, killer)
                    && witness.body.position().distanceTo(position(level, killer)) < 14) {
                witness.suspect = killer;
            }
        }
        eliminate(level, victim, true);
    }

    private static void shoot(ServerLevel level, Actor shooter, Vec3 from, Vec3 look) {
        Vec3 end = level.clip(new ClipContext(from, from.add(look.scale(40)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, shooter.body != null ? shooter.body : playerOf(level, shooter))).getLocation();
        Actor hit = null;
        double best = from.distanceTo(end);
        for (Actor actor : ACTORS) {
            LivingEntity entity = entity(level, actor);
            if (actor == shooter || !actor.alive || entity == null) {
                continue;
            }
            var point = entity.getBoundingBox().inflate(0.2).clip(from, end);
            if (point.isPresent() && from.distanceTo(point.get()) < best) {
                best = from.distanceTo(point.get());
                hit = actor;
                end = point.get();
            }
        }
        Vec3 step = end.subtract(from);
        for (double d = 1; d < step.length(); d += 0.7) {
            Vec3 at = from.add(step.normalize().scale(d));
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
        sound(level, from, SoundEvents.FIREWORK_ROCKET_BLAST, 0.7f);
        if (hit == null) {
            return;
        }
        boolean right = hit.role == Role.STALKER;
        eliminate(level, hit, true);
        if (!right) {
            tell(level, shooter.name + " shot an innocent!");
            eliminate(level, shooter, true);
        }
    }

    /** Left click on someone. */
    public static boolean punch(ServerPlayer player, Entity target) {
        if (!isPlaying(player)) {
            return false;
        }
        Actor attacker = actorOf(player);
        if (phase == Phase.PLAYING && attacker != null && attacker.alive && attacker.role == Role.STALKER
                && GameBook.isWeapon(player.getMainHandItem()) && now >= attacker.readyAt
                && player.distanceTo(target) < 4) {
            ServerLevel level = (ServerLevel) player.level();
            for (Actor victim : ACTORS) {
                if (victim != attacker && victim.alive && entity(level, victim) == target) {
                    attacker.readyAt = now + 20;
                    stab(level, attacker, victim);
                    break;
                }
            }
        }
        return true;
    }

    /** Right click with a weapon. */
    public static void useWeapon(ServerPlayer player) {
        Actor actor = actorOf(player);
        if (phase != Phase.PLAYING || actor == null || !actor.alive || now < actor.readyAt) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (actor.role == Role.WARDEN) {
            actor.readyAt = now + (Eternal.in(player) ? 5 : 50);
            shoot(level, actor, player.getEyePosition(), player.getLookAngle());
        } else if (actor.role == Role.STALKER) {
            actor.readyAt = now + 140;
            Vec3 from = player.getEyePosition();
            Vec3 end = level.clip(new ClipContext(from, from.add(player.getLookAngle().scale(20)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
            for (double d = 1; d < from.distanceTo(end); d += 0.6) {
                Vec3 at = from.add(player.getLookAngle().scale(d));
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
            sound(level, from, SoundEvents.TRIDENT_THROW.value(), 1.2f);
            for (Actor victim : ACTORS) {
                LivingEntity entity = entity(level, victim);
                if (victim != actor && victim.alive && entity != null
                        && entity.getBoundingBox().inflate(0.25).clip(from, end).isPresent()) {
                    stab(level, actor, victim);
                    break;
                }
            }
        }
    }

    static void tick(MinecraftServer server) {
        now++;
        if (PLAYERS.isEmpty()) {
            return;
        }
        ServerLevel level = server.overworld();
        if (!level.isPositionEntityTicking(CENTER)) {
            return;
        }
        for (UUID id : PLAYERS) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                player.getFoodData().setFoodLevel(20);
                if (player.getY() < CENTER.getY() - 8) {
                    sendToFloor(player, level);
                }
            }
        }
        if (phase != Phase.PLAYING) {
            if (now % 20 == 0 && phase == Phase.WAITING) {
                actionBar(level, "Round starts in " + Math.max(0, (phaseEnds - now) / 20));
            }
            if (now >= phaseEnds) {
                if (phase == Phase.ENDED) {
                    reset();
                    phase = Phase.WAITING;
                    phaseEnds = now + 100;
                    PLAYERS.stream().map(id -> server.getPlayerList().getPlayer(id)).filter(p -> p != null)
                            .forEach(p -> sendToFloor(p, level));
                } else {
                    start(level);
                }
            }
            return;
        }
        coins(level);
        pickUpRevolver(level);
        for (Actor actor : List.copyOf(ACTORS)) {
            if (actor.alive && actor.body != null && phase == Phase.PLAYING) {
                think(level, actor);
            }
        }
        boolean stalkerAlive = ACTORS.stream().anyMatch(a -> a.alive && a.role == Role.STALKER);
        boolean othersAlive = ACTORS.stream().anyMatch(a -> a.alive && a.role != Role.STALKER);
        if (!stalkerAlive) {
            end(level, true, "The Stalker has been stopped.");
        } else if (!othersAlive) {
            end(level, false, "Nobody is left.");
        } else if (now >= phaseEnds) {
            end(level, true, "Dawn breaks.");
        } else if (now % 10 == 0) {
            long alive = ACTORS.stream().filter(a -> a.alive).count();
            for (Actor actor : ACTORS) {
                ServerPlayer player = playerOf(level, actor);
                if (player != null) {
                    String role = !actor.alive ? "Spectating" : actor.role == Role.STALKER ? "§cStalker§r"
                            : actor.role == Role.WARDEN ? "§9Warden§r" : "§aGuest§r";
                    player.sendSystemMessage(Component.literal(role + "   Alive " + alive + "   Dawn in "
                            + (phaseEnds - now) / 20 + "s   Coins " + SaveData.of(actor.player).manorCoins), true);
                }
            }
        }
    }

    private static void coins(ServerLevel level) {
        if (now % 60 == 0 && COINS.size() < 10) {
            Vec3 at = roomCenter(RANDOM.nextInt(9)).add(RANDOM.nextInt(7) - 3, 0.3, RANDOM.nextInt(7) - 3);
            COINS.add(Props.block(level, at, Blocks.GOLD_BLOCK, 0f, 0.35f, 0.35f, 0.08f));
        }
        for (Entity coin : List.copyOf(COINS)) {
            for (Actor actor : ACTORS) {
                ServerPlayer player = playerOf(level, actor);
                if (player != null && actor.alive && player.position().distanceTo(coin.position()) < 1.2) {
                    SaveData.of(actor.player).manorCoins++;
                    actor.coins++;
                    sound(level, coin.position(), SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4f);
                    coin.discard();
                    COINS.remove(coin);
                    // Ten coins in one round buys a guest a revolver of their own.
                    if (actor.coins == 10 && actor.role == Role.GUEST) {
                        actor.role = Role.WARDEN;
                        GameBook.arm(player, new ItemStack(Items.CROSSBOW), "Warden's Revolver");
                        title(player, "§9You bought a revolver");
                    }
                    break;
                }
            }
        }
    }

    private static void pickUpRevolver(ServerLevel level) {
        if (droppedRevolver == null) {
            return;
        }
        for (Actor actor : ACTORS) {
            LivingEntity entity = entity(level, actor);
            if (actor.alive && actor.role == Role.GUEST && entity != null
                    && entity.position().distanceTo(droppedRevolver.position()) < 1.4) {
                actor.role = Role.WARDEN;
                droppedRevolver.discard();
                droppedRevolver = null;
                if (entity instanceof ServerPlayer player) {
                    GameBook.arm(player, new ItemStack(Items.CROSSBOW), "Warden's Revolver");
                    title(player, "§9You picked up the revolver");
                }
                return;
            }
        }
    }

    // ---- computer guests ----

    private static void think(ServerLevel level, Actor me) {
        Mannequin body = me.body;
        double speed = 0.13;
        if (me.role == Role.STALKER) {
            Actor prey = null;
            for (Actor other : ACTORS) {
                if (other != me && other.alive && (prey == null
                        || body.position().distanceTo(position(level, other))
                                < body.position().distanceTo(position(level, prey)))) {
                    prey = other;
                }
            }
            boolean hunting = prey != null && now >= me.readyAt;
            body.setItemSlot(EquipmentSlot.MAINHAND, hunting && body.position().distanceTo(position(level, prey)) < 4
                    ? new ItemStack(Items.IRON_SWORD) : ItemStack.EMPTY);
            if (hunting) {
                me.goal = position(level, prey);
                speed = 0.19;
                if (body.position().distanceTo(me.goal) < 1.8 && sees(level, body, prey)) {
                    me.readyAt = now + 240;
                    me.goal = null;
                    stab(level, me, prey);
                }
            }
        } else if (me.suspect != null && me.suspect.alive) {
            double distance = body.position().distanceTo(position(level, me.suspect));
            boolean visible = sees(level, body, me.suspect);
            if (me.role == Role.WARDEN) {
                body.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
                me.goal = position(level, me.suspect);
                if (visible && distance < 14) {
                    face(body, me.goal);
                    // A moment to aim, which is the Stalker's chance to get out of sight.
                    if (++me.aiming >= 30 && now >= me.readyAt) {
                        me.aiming = 0;
                        me.readyAt = now + 60;
                        Vec3 from = body.getEyePosition();
                        Vec3 aim = me.goal.add(RANDOM.nextGaussian() * 0.4, 1.1, RANDOM.nextGaussian() * 0.4);
                        shoot(level, me, from, aim.subtract(from).normalize());
                    }
                    return;
                }
                me.aiming = 0;
            } else if (visible && distance < 9 && (me.goal == null || body.position().distanceTo(me.goal) < 2)) {
                me.goal = roomCenter(RANDOM.nextInt(9));
                speed = 0.18;
            }
        }
        if (me.goal == null || body.position().distanceTo(me.goal) < 0.6) {
            me.goal = RANDOM.nextInt(60) == 0 || me.goal == null
                    ? roomCenter(RANDOM.nextInt(9)).add(RANDOM.nextInt(5) - 2, 0, RANDOM.nextInt(5) - 2) : me.goal;
            if (body.position().distanceTo(me.goal) < 0.6) {
                return;
            }
        }
        walk(level, body, me.goal, speed);
    }

    /** Heads for the goal, going by way of the doorways when it is in another room. */
    private static void walk(ServerLevel level, Mannequin body, Vec3 goal, double speed) {
        Vec3 at = body.position();
        int[] here = cell(at);
        int[] there = cell(goal);
        Vec3 step = goal;
        if (here[0] != there[0] || here[1] != there[1]) {
            boolean alongX = here[0] != there[0];
            int dx = alongX ? Integer.signum(there[0] - here[0]) : 0;
            int dz = alongX ? 0 : Integer.signum(there[1] - here[1]);
            Vec3 middle = new Vec3(CENTER.getX() + 0.5 + here[0] * 14, at.y, CENTER.getZ() + 0.5 + here[1] * 14);
            Vec3 door = middle.add(dx * 7, 0, dz * 7);
            double off = alongX ? Math.abs(at.z - door.z) : Math.abs(at.x - door.x);
            double short_ = alongX ? (door.x - at.x) * dx : (door.z - at.z) * dz;
            // Line up with the doorway first, then go straight through it.
            step = off > 0.8 && short_ > 1.5 ? door.add(-dx * 2, 0, -dz * 2) : door.add(dx * 2.5, 0, dz * 2.5);
        }
        Vec3 move = step.subtract(at).multiply(1, 0, 1);
        if (move.length() < 0.05) {
            return;
        }
        move = move.normalize().scale(Math.min(speed, move.length()));
        for (Vec3 option : new Vec3[] {move, new Vec3(move.x, 0, 0), new Vec3(0, 0, move.z)}) {
            Vec3 next = at.add(option);
            if (option.lengthSqr() > 1.0E-4 && level.noCollision(body, body.getBoundingBox().move(option.add(0, 0.1, 0)))) {
                body.setPos(next);
                face(body, at.add(option.scale(10)));
                return;
            }
        }
        // Stuck on furniture: choose somewhere else.
        for (Actor actor : ACTORS) {
            if (actor.body == body) {
                actor.goal = roomCenter(RANDOM.nextInt(9));
            }
        }
    }

    private static int[] cell(Vec3 at) {
        return new int[] {(int) Math.signum(Math.round((at.x - CENTER.getX() - 0.5) / 14)),
            (int) Math.signum(Math.round((at.z - CENTER.getZ() - 0.5) / 14))};
    }

    private static Vec3 roomCenter(int index) {
        return new Vec3(CENTER.getX() + 0.5 + (index % 3 - 1) * 14, CENTER.getY() + 1,
                CENTER.getZ() + 0.5 + (index / 3 - 1) * 14);
    }

    private static void face(Mannequin body, Vec3 at) {
        float yaw = (float) Math.toDegrees(Math.atan2(body.getX() - at.x, at.z - body.getZ()));
        body.setYRot(yaw);
        body.setYHeadRot(yaw);
        body.setYBodyRot(yaw);
    }

    // ---- helpers ----

    private static boolean sees(ServerLevel level, LivingEntity viewer, Actor target) {
        LivingEntity entity = entity(level, target);
        return entity != null && level.clip(new ClipContext(viewer.getEyePosition(), entity.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer)).getType()
                == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private static ServerPlayer playerOf(ServerLevel level, Actor actor) {
        return actor.player == null ? null : level.getServer().getPlayerList().getPlayer(actor.player);
    }

    private static LivingEntity entity(ServerLevel level, Actor actor) {
        return actor.body != null ? actor.body : playerOf(level, actor);
    }

    private static Vec3 position(ServerLevel level, Actor actor) {
        LivingEntity entity = entity(level, actor);
        return entity != null ? entity.position() : Vec3.atCenterOf(CENTER);
    }

    private static Actor actorOf(ServerPlayer player) {
        return ACTORS.stream().filter(a -> player.getUUID().equals(a.player)).findFirst().orElse(null);
    }

    private static void title(ServerPlayer player, String text) {
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(text)));
    }

    private static void tell(ServerLevel level, String text) {
        for (UUID id : PLAYERS) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) {
                player.sendSystemMessage(Component.literal(text));
            }
        }
    }

    private static void actionBar(ServerLevel level, String text) {
        for (UUID id : PLAYERS) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) {
                player.sendSystemMessage(Component.literal(text), true);
            }
        }
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, 1f, pitch);
    }

    private Mystery() {}
}
