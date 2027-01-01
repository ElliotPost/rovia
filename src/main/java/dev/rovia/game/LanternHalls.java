package dev.rovia.game;

import java.util.ArrayList;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Collections;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.Vec3;

/**
 * Lantern Halls: fifty doors in the dark, played together, ending at a dead elevator. Your
 * lantern is your only light and it burns oil; sneaking shutters it.
 */
public final class LanternHalls {
    static final int LAST_ROOM = 50;
    private static final int NERVE = 3;
    private static final int FINALE_NERVE = 5;
    private static final int FUSES = 3;
    private static final int LEVERS = 4;

    private enum Kind { OIL, KEY, DRAWER, FUSE_BOX, LEVER, CRANK }

    /** Something to click. */
    private static final class Spot {
        final Kind kind;
        final int index;
        final List<Entity> parts = new ArrayList<>();
        Interaction box;
        /** For drawers: what is inside. */
        Loot loot = Loot.NOTHING;

        Spot(Kind kind, int index) {
            this.kind = kind;
            this.index = index;
        }

        void remove() {
            parts.forEach(Entity::discard);
            box.discard();
        }
    }

    private enum Loot { NOTHING, OIL, KEY, FUSE, BITER }

    private static final Map<UUID, Float> OIL = new HashMap<>();
    private static final Map<UUID, BlockPos> LIGHTS = new HashMap<>();
    private static final List<Spot> SPOTS = new ArrayList<>();
    private static final List<Entity> DECOR = new ArrayList<>();
    private static final Random RANDOM = new Random();

    private static HallsRooms.Room current;
    private static int room;
    private static int nerve = NERVE;
    /** The x of the current room's first and last walls. */
    private static int startX;
    private static int endX;
    private static boolean locked;
    private static boolean haveKey;
    private static boolean built;
    private static HallsThreats threat;
    private static HallsThreats.Type lastThreat;
    private static long nextThreatAt;
    private static final List<Entity> STATUE = new ArrayList<>();
    private static Vec3 statue;
    private static HallsRooms.Kind lastKind;

    // The finale.
    private static int fusesHeld;
    private static int fusesPlaced;
    private static final boolean[] LEVER = new boolean[LEVERS];
    private static final boolean[] WANTED = new boolean[LEVERS];
    private static float charge;
    private static boolean powered;
    private static boolean finaleWoken;
    private static long now;

    private static MinecraftServer server0;

    public static boolean isPlaying(Entity entity) {
        return OIL.containsKey(entity.getUUID());
    }

    static void join(ServerPlayer player, ServerLevel level) {
        boolean first = OIL.isEmpty();
        OIL.put(player.getUUID(), 100f);
        if (first) {
            // Carry on from the saved door.
            room = Math.max(1, SaveData.of(player.getUUID()).hallsRoom);
            nerve = room >= LAST_ROOM ? FINALE_NERVE : NERVE;
            built = false;
        }
        if (!built) {
            buildRoom(level, room, Games.HALLS_START.getX());
        }
        sendToRoom(player, level);
        player.sendSystemMessage(Component.literal("Lantern Halls. " + LAST_ROOM + " doors, then the elevator."
                + " Sneak to shutter your lantern. Click drawers to search them for keys and oil. When something"
                + " is coming the lamps stutter and you are told what to do. And keep your light on porcelain."));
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
    }

    private static void removeContents() {
        SPOTS.forEach(Spot::remove);
        SPOTS.clear();
        DECOR.forEach(Entity::discard);
        DECOR.clear();
        STATUE.forEach(Entity::discard);
        STATUE.clear();
        statue = null;
        if (threat != null && current != null) {
            threat.discard(server0.overworld());
        }
        threat = null;
    }

    private static BlockPos at(int x, int y, int z) {
        return HallsRooms.at(x, y, z);
    }

    private static void set(ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static HallsRooms.Kind pickKind(int number) {
        if (number >= LAST_ROOM) {
            return HallsRooms.Kind.ELEVATOR;
        }
        if (number == 1) {
            return HallsRooms.Kind.CORRIDOR;
        }
        HallsRooms.Kind[] kinds = HallsRooms.Kind.values();
        HallsRooms.Kind kind;
        do {
            kind = kinds[RANDOM.nextInt(kinds.length - 1)];
        } while (kind == lastKind);
        return kind;
    }

    /**
     * Builds one room starting at x. The halls sit in their own stretch of sky, and each run
     * writes over the last one there.
     */
    private static void buildRoom(ServerLevel level, int number, int x0) {
        server0 = level.getServer();
        removeContents();
        current = HallsRooms.build(level, RANDOM, pickKind(number), x0);
        lastKind = current.kind;
        startX = current.x0;
        endX = current.x1;
        boolean finale = current.kind == HallsRooms.Kind.ELEVATOR;

        List<BlockPos> free = new ArrayList<>(current.drawerSpots);
        Collections.shuffle(free, RANDOM);
        List<Spot> drawers = new ArrayList<>();
        // More drawers the deeper you are, so there is more to search through.
        int count = finale ? free.size() : Math.min(free.size(), 3 + number / 8 + RANDOM.nextInt(3));
        for (int i = 0; i < count; i++) {
            drawers.add(drawer(level, free.get(i)));
        }
        locked = !finale && number > 2 && number % 3 == 0 && !drawers.isEmpty();
        haveKey = false;
        int next = 0;
        if (locked) {
            drawers.get(next++).loot = Loot.KEY;
        }
        if (finale) {
            for (int i = 0; i < FUSES && next < drawers.size(); i++) {
                drawers.get(next++).loot = Loot.FUSE;
            }
        }
        for (; next < drawers.size(); next++) {
            int roll = RANDOM.nextInt(100);
            drawers.get(next).loot = roll < (finale ? 20 : 25) ? Loot.OIL
                    : number > 10 && roll > 93 ? Loot.BITER : Loot.NOTHING;
        }

        if (finale) {
            setUpMachines(level);
        } else {
            Interaction sign = Props.clickBox(level, Vec3.atBottomCenterOf(at(endX - 1, 3, 0)), 0.1f, 0.3f);
            sign.setCustomName(Component.literal("Door " + (number + 1) + (locked ? " (locked)" : "")));
            sign.setCustomNameVisible(true);
            DECOR.add(sign);
        }
        if (number > 6 && (number % 7 == 0 || finale)) {
            placeStatue(level);
        }
        nextThreatAt = now + (finale ? 160 : 120);
        built = true;
    }

    private static void placeStatue(ServerLevel level) {
        statue = new Vec3(endX - 2.5, Games.HALLS_START.getY() + 1, Games.HALLS_START.getZ() + 1.5);
        STATUE.add(Props.block(level, statue, Blocks.QUARTZ_PILLAR, 0f, 0.5f, 0.9f, 0.35f));
        STATUE.add(Props.block(level, statue, Blocks.CALCITE, 0.9f, 0.7f, 0.55f, 0.45f));
        STATUE.add(Props.block(level, statue, Blocks.SMOOTH_QUARTZ, 1.45f, 0.45f, 0.45f, 0.45f));
    }

    private static Spot spot(ServerLevel level, Kind kind, int index, Vec3 at, float width, float height, String name) {
        Spot spot = new Spot(kind, index);
        spot.box = Props.clickBox(level, at, width, height);
        if (name != null) {
            spot.box.setCustomName(Component.literal(name));
            spot.box.setCustomNameVisible(false);
        }
        SPOTS.add(spot);
        return spot;
    }

    /** A small chest of drawers that fills its block. Its click box wraps it, so the click lands. */
    private static Spot drawer(ServerLevel level, BlockPos pos) {
        set(level, pos, Blocks.AIR);
        Vec3 base = Vec3.atBottomCenterOf(pos);
        Spot spot = spot(level, Kind.DRAWER, 0, base, 0.95f, 1.05f, "Search");
        spot.parts.add(Props.block(level, base, Blocks.STRIPPED_SPRUCE_WOOD, 0f, 0.85f, 0.9f, 0.85f));
        spot.parts.add(Props.block(level, base, Blocks.DARK_OAK_PLANKS, 0.9f, 0.95f, 0.08f, 0.95f));
        spot.parts.add(Props.block(level, base, Blocks.GOLD_BLOCK, 0.6f, 0.9f, 0.08f, 0.2f));
        spot.parts.add(Props.block(level, base, Blocks.GOLD_BLOCK, 0.6f, 0.2f, 0.08f, 0.9f));
        return spot;
    }

    /** A pickup sits on top of the drawer it came out of. */
    private static void reveal(ServerLevel level, Kind kind, Vec3 drawer) {
        Vec3 top = drawer.add(0, 1.1, 0);
        Spot spot = spot(level, kind, 0, top, 0.7f, 0.5f, kind == Kind.KEY ? "Brass key" : "Lamp oil");
        spot.box.setCustomNameVisible(true);
        if (kind == Kind.KEY) {
            spot.parts.add(Props.block(level, top, Blocks.GOLD_BLOCK, 0f, 0.5f, 0.1f, 0.12f));
            spot.parts.add(Props.block(level, top.add(0.25, 0, 0), Blocks.GOLD_BLOCK, 0f, 0.22f, 0.1f, 0.3f));
        } else {
            spot.parts.add(Props.block(level, top, Blocks.HONEY_BLOCK, 0f, 0.3f, 0.35f, 0.3f));
            spot.parts.add(Props.block(level, top, Blocks.IRON_BLOCK, 0.35f, 0.14f, 0.14f, 0.14f));
        }
    }

    private static void setUpMachines(ServerLevel level) {
        fusesHeld = 0;
        fusesPlaced = 0;
        charge = 0;
        powered = false;
        finaleWoken = false;
        for (int i = 0; i < LEVERS; i++) {
            LEVER[i] = false;
            WANTED[i] = RANDOM.nextBoolean();
        }
        WANTED[RANDOM.nextInt(LEVERS)] = true;

        Vec3 box = Vec3.atBottomCenterOf(at(startX + 11, 1, -7));
        Spot fuses = spot(level, Kind.FUSE_BOX, 0, box, 1.4f, 2f, "Fuse box (0/" + FUSES + ")");
        fuses.box.setCustomNameVisible(true);
        fuses.parts.add(Props.block(level, box, Blocks.IRON_BLOCK, 0f, 1.2f, 1.8f, 0.6f));
        fuses.parts.add(Props.block(level, box, Blocks.REDSTONE_BLOCK, 1.3f, 0.9f, 0.3f, 0.7f));

        // Lamps over the levers show the pattern to copy.
        for (int i = 0; i < LEVERS; i++) {
            BlockPos base = at(startX + 7 + i * 2, 1, 7);
            level.setBlock(base.above(2), Blocks.REDSTONE_LAMP.defaultBlockState()
                    .setValue(RedstoneLampBlock.LIT, WANTED[i]), Block.UPDATE_CLIENTS);
            lever(level, i, Vec3.atBottomCenterOf(base));
        }

        Vec3 crank = Vec3.atBottomCenterOf(at(endX - 3, 1, -4));
        Spot generator = spot(level, Kind.CRANK, 0, crank, 1.6f, 1.6f, "Generator: click to crank");
        generator.box.setCustomNameVisible(true);
        generator.parts.add(Props.block(level, crank, Blocks.BLAST_FURNACE, 0f, 1.3f, 1.1f, 1.3f));
        generator.parts.add(Props.block(level, crank, Blocks.LIGHTNING_ROD, 1.1f, 0.8f, 0.8f, 0.8f));
    }

    private static void lever(ServerLevel level, int index, Vec3 at) {
        Spot spot = spot(level, Kind.LEVER, index, at, 0.9f, 1.4f, "Breaker " + (index + 1));
        spot.parts.add(Props.block(level, at, Blocks.POLISHED_ANDESITE, 0f, 0.6f, 1f, 0.6f));
        spot.parts.add(Props.block(level, at, LEVER[index] ? Blocks.EMERALD_BLOCK : Blocks.REDSTONE_BLOCK,
                LEVER[index] ? 1f : 0.45f, 0.75f, 0.3f, 0.75f));
    }

    private static boolean breakersRight() {
        return Arrays.equals(LEVER, WANTED);
    }

    private static boolean tasksDone() {
        return fusesPlaced >= FUSES && breakersRight() && charge >= 100;
    }

    public static boolean click(ServerPlayer player, Entity clicked) {
        if (!isPlaying(player) || player.distanceTo(clicked) > 5) {
            return false;
        }
        ServerLevel level = (ServerLevel) player.level();
        for (Spot spot : SPOTS) {
            if (spot.box == clicked) {
                use(level, player, spot);
                return true;
            }
        }
        return false;
    }

    private static void use(ServerLevel level, ServerPlayer player, Spot spot) {
        Vec3 where = spot.box.position();
        switch (spot.kind) {
            case KEY -> {
                haveKey = true;
                everyone(level, p -> say(p, player.getScoreboardName() + " picked up the key"));
                sound(level, where, SoundEvents.CHAIN_PLACE, 1.2f);
                spot.remove();
                SPOTS.remove(spot);
            }
            case OIL -> {
                OIL.put(player.getUUID(), Math.min(100, OIL.get(player.getUUID()) + 40));
                say(player, "Lantern refilled");
                sound(level, where, SoundEvents.BOTTLE_FILL, 0.9f);
                spot.remove();
                SPOTS.remove(spot);
            }
            case DRAWER -> {
                Loot loot = spot.loot;
                spot.loot = Loot.NOTHING;
                sound(level, where, SoundEvents.BARREL_OPEN, 0.8f + RANDOM.nextFloat() * 0.4f);
                // The drawer stays, but it's searched: its click box goes so it can't be searched twice.
                spot.box.discard();
                SPOTS.remove(spot);
                DECOR.addAll(spot.parts);
                spot.parts.get(1).setPos(where.add(0, -0.45, 0.3));
                switch (loot) {
                    case KEY -> {
                        say(player, "A key was in there!");
                        reveal(level, Kind.KEY, where);
                    }
                    case OIL -> reveal(level, Kind.OIL, where);
                    case FUSE -> {
                        fusesHeld++;
                        everyone(level, p -> say(p, player.getScoreboardName() + " found a fuse"));
                        sound(level, where, SoundEvents.COPPER_BULB_TURN_ON, 1.3f);
                    }
                    case BITER -> {
                        OIL.put(player.getUUID(), Math.max(0, OIL.get(player.getUUID()) - 25));
                        say(player, "Something in the drawer drank your oil!");
                        sound(level, where, SoundEvents.FOX_BITE, 0.5f);
                        level.sendParticles(ParticleTypes.SQUID_INK, where.x, where.y + 1, where.z, 12, 0.2, 0.2, 0.2, 0.05);
                    }
                    case NOTHING -> say(player, "Nothing but dust");
                }
            }
            case FUSE_BOX -> {
                if (fusesHeld == 0) {
                    say(player, fusesPlaced >= FUSES ? "All fuses are in" : "You need fuses. Search the drawers.");
                    return;
                }
                fusesPlaced += fusesHeld;
                fusesHeld = 0;
                spot.box.setCustomName(Component.literal("Fuse box (" + fusesPlaced + "/" + FUSES + ")"));
                sound(level, where, SoundEvents.COPPER_BULB_TURN_ON, 0.8f);
            }
            case LEVER -> {
                LEVER[spot.index] = !LEVER[spot.index];
                spot.remove();
                SPOTS.remove(spot);
                lever(level, spot.index, where);
                sound(level, where, SoundEvents.LEVER_CLICK, LEVER[spot.index] ? 0.9f : 0.6f);
                if (breakersRight()) {
                    everyone(level, p -> say(p, "The breakers match!"));
                }
            }
            case CRANK -> {
                if (charge >= 100) {
                    say(player, "The generator is running");
                    return;
                }
                charge = Math.min(100, charge + 4);
                sound(level, where, SoundEvents.GRINDSTONE_USE, 0.6f + charge / 150);
                say(player, "Generator " + Math.round(charge) + "%");
            }
        }
        wake(level);
    }

    /** The first touch of anything in the elevator hall brings everything down on you. */
    private static void wake(ServerLevel level) {
        if (current.kind != HallsRooms.Kind.ELEVATOR || finaleWoken) {
            return;
        }
        finaleWoken = true;
        nextThreatAt = now + 60;
        everyone(level, p -> p.sendSystemMessage(Component.literal("THE HALLS KNOW. Power the elevator:"
                + " find " + FUSES + " fuses for the fuse box, set the breakers to match the lamps,"
                + " and crank the generator full.")));
        sound(level, Vec3.atCenterOf(at(endX - 3, 3, 0)), SoundEvents.WARDEN_ROAR, 0.7f);
    }

    /** Opens the way on if the clicked block is this room's door. */
    public static boolean useDoor(ServerPlayer player, BlockPos pos) {
        if (!isPlaying(player) || pos.getX() != endX || pos.getZ() != Games.HALLS_START.getZ()
                || !player.level().getBlockState(pos).is(Blocks.DARK_OAK_DOOR)) {
            return false;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (locked && !haveKey && !Eternal.in(player)) {
            say(player, "Locked. The key is in one of the drawers.");
            sound(level, player.position(), SoundEvents.CHEST_LOCKED, 1f);
            return true;
        }
        room++;
        sound(level, player.position(), SoundEvents.WOODEN_DOOR_OPEN, 0.8f);
        if (room >= LAST_ROOM) {
            nerve = FINALE_NERVE;
        }
        buildRoom(level, room, endX);
        everyone(level, p -> {
            SaveData.PlayerData data = SaveData.of(p.getUUID());
            data.hallsRoom = room;
            data.hallsBest = Math.max(data.hallsBest, room);
            if (room >= LAST_ROOM) {
                OIL.put(p.getUUID(), 100f);
            }
            // Stragglers are brought through with whoever opened the door.
            if (p.getX() < startX + 1) {
                sendToRoom(p, level);
            }
            p.sendSystemMessage(Component.literal("Door " + room + ": " + current.kind.title), false);
        });
        // The doorway the group just came through is left open behind them.
        set(level, at(startX, 1, 0), Blocks.AIR);
        set(level, at(startX, 2, 0), Blocks.AIR);
        SaveData.save();
        return true;
    }

    private static void escape(ServerLevel level) {
        everyone(level, p -> {
            SaveData.PlayerData data = SaveData.of(p.getUUID());
            data.hallsEscapes++;
            data.hallsBest = LAST_ROOM;
            data.hallsRoom = 1;
            p.sendSystemMessage(Component.literal("The elevator rises. You escaped the Lantern Halls! Escapes: "
                    + data.hallsEscapes));
        });
        sound(level, Vec3.atCenterOf(at(endX + 2, 2, 0)), SoundEvents.PLAYER_LEVELUP, 0.8f);
        restart(level);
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
        if (Eternal.in(player)) {
            return;
        }
        nerve--;
        sound(level, player.position(), SoundEvents.PLAYER_HURT, 0.7f);
        player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 60, 0, false, false, false));
        if (nerve > 0) {
            player.sendSystemMessage(Component.literal(reason + " Nerve left: " + nerve));
            return;
        }
        if (room >= LAST_ROOM) {
            everyone(level, p -> p.sendSystemMessage(Component.literal(reason + " Your nerve broke. Try the elevator again.")));
            nerve = FINALE_NERVE;
            buildRoom(level, room, startX);
            everyone(level, p -> {
                OIL.put(p.getUUID(), 100f);
                sendToRoom(p, level);
            });
            return;
        }
        everyone(level, p -> {
            SaveData.of(p.getUUID()).hallsRoom = 1;
            p.sendSystemMessage(Component.literal(reason + " Your nerve broke at door " + room + ". Back to the start."));
        });
        restart(level);
    }

    static boolean lit(ServerPlayer player) {
        return !player.isShiftKeyDown() && OIL.getOrDefault(player.getUUID(), 0f) > 0;
    }

    /** The lantern is an invisible light block that follows its carrier. */
    private static void carryLight(ServerLevel level, ServerPlayer player) {
        BlockPos head = player.blockPosition().above();
        BlockPos old = LIGHTS.get(player.getUUID());
        if (player.isShiftKeyDown()) {
            douse(level, player.getUUID());
            return;
        }
        // An empty lantern still has an ember: enough to find the way, not to hold anything off.
        BlockState glow = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, lit(player) ? 15 : 7);
        if (head.equals(old) ? level.getBlockState(head) != glow : level.isEmptyBlock(head)) {
            douse(level, player.getUUID());
            level.setBlock(head, glow, Block.UPDATE_CLIENTS);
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
        if (current == null || !level.isPositionEntityTicking(at(startX + 2, 1, 0))) {
            return;
        }
        boolean finale = current.kind == HallsRooms.Kind.ELEVATOR;
        if (finale && finaleWoken && !powered && charge < 100) {
            charge = Math.max(0, charge - 0.06f);
        }
        everyone(level, p -> {
            carryLight(level, p);
            if (lit(p)) {
                OIL.merge(p.getUUID(), -0.035f, Float::sum);
            }
            if (now % 20 == 0 && !p.hasEffect(MobEffects.NAUSEA)) {
                if (!p.isShiftKeyDown()) {
                    p.removeEffect(MobEffects.DARKNESS);
                } else {
                    p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false, false));
                }
            }
            if (now % 10 == 0 && threat == null) {
                String oil = "   Oil " + Math.max(0, Math.round(OIL.get(p.getUUID()))) + "%   Nerve " + nerve;
                say(p, !finale ? "Door " + room + "/" + LAST_ROOM + oil + (haveKey ? "   KEY" : "")
                        : powered ? "GET IN THE ELEVATOR" + oil
                        : "Fuses " + fusesPlaced + "/" + FUSES + (fusesHeld > 0 ? " (+" + fusesHeld + ")" : "")
                        + "   Breakers " + (breakersRight() ? "OK" : "--") + "   Power " + Math.round(charge) + "%" + oil);
            }
        });
        // Now and then the house creaks.
        if (RANDOM.nextInt(260) == 0) {
            sound(level, Vec3.atCenterOf(at(startX + RANDOM.nextInt(endX - startX), 3, RANDOM.nextInt(9) - 4)),
                    RANDOM.nextBoolean() ? SoundEvents.WOODEN_TRAPDOOR_CLOSE : SoundEvents.CHAIN_STEP, 0.5f);
        }
        if (finale && !powered && tasksDone()) {
            powered = true;
            for (int z = -1; z <= 1; z++) {
                for (int y = 1; y <= 3; y++) {
                    set(level, at(endX, y, z), Blocks.AIR);
                }
            }
            set(level, at(endX + 3, 3, 0), Blocks.LIGHT);
            sound(level, Vec3.atCenterOf(at(endX, 2, 0)), SoundEvents.IRON_DOOR_OPEN, 0.5f);
            everyone(level, p -> p.sendSystemMessage(Component.literal("POWER RESTORED. Run for the elevator!")));
        }
        if (powered) {
            List<ServerPlayer> inside = new ArrayList<>();
            everyone(level, p -> {
                if (p.getX() > endX + 1.3) {
                    inside.add(p);
                }
            });
            if (!inside.isEmpty()) {
                escape(level);
                return;
            }
        }
        if (now % 20 == 0) {
            keepKey();
        }
        tickThreat(level);
        tickStatue(level);
    }

    /** A locked door with no key left anywhere would end the run, so one is put back. */
    private static void keepKey() {
        if (!locked || haveKey
                || SPOTS.stream().anyMatch(s -> (s.kind == Kind.KEY || s.loot == Loot.KEY) && !s.box.isRemoved())) {
            return;
        }
        List<Spot> left = SPOTS.stream().filter(s -> s.kind == Kind.DRAWER && !s.box.isRemoved()).toList();
        if (left.isEmpty()) {
            locked = false;
        } else {
            left.get(RANDOM.nextInt(left.size())).loot = Loot.KEY;
        }
    }

    private static void tickThreat(ServerLevel level) {
        boolean finale = current.kind == HallsRooms.Kind.ELEVATOR;
        List<ServerPlayer> players = new ArrayList<>();
        everyone(level, players::add);
        if (players.isEmpty()) {
            return;
        }
        if (threat == null) {
            if (finale ? !finaleWoken : room < 3) {
                return;
            }
            if (now >= nextThreatAt) {
                nextThreatAt = now + 100;
                // In the finale they never stop; elsewhere the odds grow as you go deeper.
                if (finale || RANDOM.nextInt(100) < 35 + room / 2) {
                    List<HallsThreats.Type> awake = new ArrayList<>();
                    for (HallsThreats.Type type : HallsThreats.Type.values()) {
                        if (room >= type.fromRoom && type != lastThreat) {
                            awake.add(type);
                        }
                    }
                    if (!awake.isEmpty()) {
                        lastThreat = awake.get(RANDOM.nextInt(awake.size()));
                        int warning = finale ? 70 : Math.max(70, 110 - room);
                        threat = new HallsThreats(level, current, lastThreat, now, warning, players);
                    }
                }
            }
            return;
        }
        List<ServerPlayer> caught = new ArrayList<>();
        HallsThreats striking = threat;
        if (striking.tick(level, now, players, caught)) {
            threat = null;
            nextThreatAt = now + (finale ? 50 : 160);
        }
        HallsRooms.Room before = current;
        for (ServerPlayer player : caught) {
            // Breaking the group's nerve rebuilds the room; nobody is struck twice after that.
            if (current == before) {
                frighten(level, player, striking.type().caught);
            }
        }
    }

    private static void tickStatue(ServerLevel level) {
        if (statue == null || current.kind == HallsRooms.Kind.ELEVATOR && !finaleWoken) {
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
            HallsRooms.Room before = current;
            frighten(level, target, "Cold porcelain closed on your arm.");
            // It never gives up on the elevator: another one stands up where the first did.
            if (current == before && current.kind == HallsRooms.Kind.ELEVATOR) {
                placeStatue(level);
            }
            return;
        }
        // Slower in the elevator hall, where your eyes are needed elsewhere.
        statue = statue.add(step.normalize().scale(current.kind == HallsRooms.Kind.ELEVATOR ? 0.05 : 0.13));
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

    static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.AMBIENT, 1.2f, pitch);
    }

    private LanternHalls() {}
}
