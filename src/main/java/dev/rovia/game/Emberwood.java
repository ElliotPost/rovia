package dev.rovia.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Ninety nine nights in the forest. Feed the fire, keep fed, bring home the lost campers
 * and stay in the light when the Hollow is out.
 */
final class Emberwood extends MiniGame {
    private static final int HALF = 44;
    private static final int DAY = 1200;
    private static final int NIGHT = 900;
    private static final int GOAL = 99;
    private static final String[] LOST = {"Poppy", "Arlo", "June", "Felix"};
    private static final int CHOPS = 4;
    private static final int WALL = 10;

    static final int OUTPOSTS = 4;
    private static final int[][] OUTPOST_AT = {{28, 0}, {-28, 0}, {0, -28}, {0, 28}};
    private static final double OUTPOST_LIGHT = 6;
    private static final int[][] TENT_AT = {{-7, -7}, {7, -7}, {-7, 7}, {7, 7}};
    private static final Block[] TENT_COLOURS = {Blocks.RED_WOOL, Blocks.BLUE_WOOL, Blocks.YELLOW_WOOL,
        Blocks.GREEN_WOOL};
    private static final int[][] GATES = {{0, WALL}, {WALL, 0}, {-WALL, 0}};
    static final int ALL_KIDS = (1 << LOST.length) - 1;

    private enum Upgrade {
        WALLS("Walls", 40),
        OUTPOST("Outpost", 30),
        FARMER("Wood farmer", 50),
        IRON_AXE("Iron axe", 20),
        FLASHLIGHT("Flashlight", 25);

        final String title;
        final int cost;

        Upgrade(String title, int cost) {
            this.title = title;
            this.cost = cost;
        }

        int bit() {
            return 1 << ordinal();
        }
    }

    static final int EVERYTHING = (1 << 5) - 1;

    private static final class Camper {
        float health = 100;
        float hunger = 100;
        int berries = 2;
        long readyAt;
    }

    private static final class Tree {
        int x;
        int z;
        int chops;
        boolean standing = true;
    }

    private static final class Child {
        Bot bot;
        UUID follows;
        boolean safe;
    }

    private static final class Cultist {
        Bot bot;
        int health = 4;
        long readyAt;
    }

    private static final class Bush {
        Interaction box;
        boolean ripe = true;
        BlockPos pos;
    }

    private final Map<UUID, Camper> campers = new HashMap<>();
    private final List<Tree> trees = new ArrayList<>();
    private final List<Child> children = new ArrayList<>();
    private final List<Cultist> cultists = new ArrayList<>();
    private final List<Bush> bushes = new ArrayList<>();
    private Interaction fire;
    private Bot hollow;
    private long hollowReadyAt;
    private long scaredUntil;
    private boolean night;
    private long phaseEnds;
    private int nights;
    private int wood;
    private float fuel;
    private int campLevel;
    /** Bits of the Upgrade values that are in place. */
    private int built;
    private int outposts;
    private final Interaction[] signs = new Interaction[Upgrade.values().length];
    private final boolean[] gateOpen = new boolean[GATES.length];
    private Vec3 scaredFrom = Vec3.ZERO;
    /** The world's clock before the forest borrowed it. */
    private long clockBefore = -1;

    Emberwood() {
        super("emberwood", "Emberwood", new BlockPos(5000, 160, 1400));
    }

    // ---- map ----

    @Override
    protected void build(ServerLevel level) {
        Builder b = new Builder(level, center);
        trees.clear();
        // The same forest every time, so the ground doesn't shift between visits.
        java.util.Random forest = new java.util.Random(99);
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                double r = Math.sqrt(x * x + z * z);
                boolean edge = Math.abs(x) == HALF || Math.abs(z) == HALF;
                b.set(x, -1, z, Blocks.DIRT);
                b.set(x, 0, z, r < 7 ? Blocks.COARSE_DIRT : forest.nextInt(6) == 0 ? Blocks.PODZOL : Blocks.GRASS_BLOCK);
                for (int y = 1; y <= 12; y++) {
                    b.set(x, y, z, edge ? (y <= 4 ? Blocks.DARK_OAK_LOG : Blocks.BARRIER) : Blocks.AIR);
                }
            }
        }
        for (int gx = -HALF + 4; gx <= HALF - 4; gx += 6) {
            for (int gz = -HALF + 4; gz <= HALF - 4; gz += 6) {
                int x = gx + forest.nextInt(3) - 1;
                int z = gz + forest.nextInt(3) - 1;
                int cx = x;
                int cz = z;
                boolean camp = Math.max(Math.abs(x), Math.abs(z)) <= WALL + 3;
                boolean clearing = java.util.Arrays.stream(OUTPOST_AT)
                        .anyMatch(o -> Math.abs(cx - o[0]) <= 5 && Math.abs(cz - o[1]) <= 5);
                if (camp || clearing || forest.nextInt(5) == 0) {
                    continue;
                }
                Tree tree = new Tree();
                tree.x = x;
                tree.z = z;
                trees.add(tree);
                grow(b, tree);
            }
        }
        // The campfire and the log seats round it.
        b.set(0, 0, 0, Blocks.HAY_BLOCK);
        b.set(0, 1, 0, Blocks.CAMPFIRE);
        for (int side = -1; side <= 1; side += 2) {
            b.fill(-1, 1, side * 4, 1, 1, side * 4, Blocks.STRIPPED_SPRUCE_LOG);
            b.fill(side * 4, 1, -1, side * 4, 1, 1, Blocks.STRIPPED_SPRUCE_LOG);
        }
    }

    private static void grow(Builder b, Tree tree) {
        b.fill(tree.x, 1, tree.z, tree.x, 5, tree.z, Blocks.SPRUCE_LOG);
        for (int y = 4; y <= 8; y++) {
            int r = y < 6 ? 2 : y < 8 ? 1 : 0;
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    if ((x != 0 || z != 0 || y > 5) && Math.abs(x) + Math.abs(z) <= r + 1) {
                        b.set(tree.x + x, y, tree.z + z, Blocks.SPRUCE_LEAVES);
                    }
                }
            }
        }
        tree.chops = 0;
        tree.standing = true;
    }

    // ---- players ----

    @Override
    protected void welcome(ServerPlayer player, ServerLevel level) {
        if (fire == null) {
            // Carry on from the best camp you have saved.
            SaveData.PlayerData saved = SaveData.of(player.getUUID());
            nights = saved.emberNight;
            built = saved.emberBuilt;
            outposts = saved.emberOutposts;
            fire = button(level, spot(0, 1, 0), 1.4f, 1.4f, "Campfire");
            wood = 0;
            fuel = 70;
            campLevel = 1;
            night = false;
            phaseEnds = now + DAY;
            clockBefore = level.getDayTime();
            level.setDayTime(1000);
            for (int i = 0; i < 14; i++) {
                bush(level);
            }
            for (int i = 0; i < LOST.length; i++) {
                double a = i * Math.PI / 2 + RANDOM.nextDouble();
                Child child = new Child();
                child.safe = (saved.emberKids & 1 << i) != 0;
                child.bot = spawnBot(level, child.safe ? "§a" + LOST[i] : "§eLost " + LOST[i],
                        child.safe ? seat(i) : spot(Math.round(Math.cos(a) * (24 + i * 4)), 1,
                                Math.round(Math.sin(a) * (24 + i * 4))));
                var size = child.bot.body.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
                if (size != null) {
                    size.setBaseValue(0.7);
                }
                children.add(child);
                if (child.safe) {
                    face(child.bot, spot(0, 1, 0));
                    tent(level, i);
                }
            }
            if (saved.emberKids == ALL_KIDS) {
                bigTent(level);
            }
            camp(level);
            if (Eternal.in(player)) {
                wood = 9999;
                fuel = 100;
                campLevel = 4;
            }
        }
        Camper fresh = new Camper();
        if (Eternal.in(player)) {
            fresh.berries = 99;
        }
        campers.put(player.getUUID(), fresh);
        kit(player);
        sendToStart(player, level);
        chat(player, "Emberwood. Survive " + GOAL + " nights. Punch trees for wood and feed the fire. Click bushes for"
                + " berries, right click to eat. Click a lost camper and walk them home: each one makes every night count"
                + " for more. At night stay in the firelight; the Hollow fears it. Spend wood on the signs by the"
                + " south gate to upgrade the camp.");
    }

    @Override
    void sendToStart(ServerPlayer player, ServerLevel level) {
        send(player, level, spot(0, 1, 2.5), 180);
    }

    @Override
    protected void left(ServerPlayer player) {
        campers.remove(player.getUUID());
        if (players.isEmpty() && clockBefore >= 0) {
            server.overworld().setDayTime(clockBefore);
            clockBefore = -1;
        }
        children.stream().filter(c -> player.getUUID().equals(c.follows)).forEach(c -> c.follows = null);
    }

    @Override
    protected void reset() {
        campers.clear();
        children.clear();
        cultists.clear();
        bushes.clear();
        fire = null;
        hollow = null;
        java.util.Arrays.fill(gateOpen, false);
        night = false;
    }

    // ---- the camp ----

    private boolean has(Upgrade upgrade) {
        return (built & upgrade.bit()) != 0;
    }

    private void kit(ServerPlayer player) {
        boolean iron = has(Upgrade.IRON_AXE);
        GameBook.arm(player, new ItemStack(iron ? Items.IRON_AXE : Items.STONE_AXE), iron ? "Iron Axe" : "Camp Axe");
        if (has(Upgrade.FLASHLIGHT)) {
            GameBook.put(player, 1, new ItemStack(Items.SPYGLASS), "Flashlight (hold it)");
        }
    }

    /** Builds whatever has been paid for, and puts up the signs for the rest. */
    private void camp(ServerLevel level) {
        Builder b = new Builder(level, center);
        if (has(Upgrade.WALLS)) {
            for (int i = -WALL; i <= WALL; i++) {
                for (int[] at : new int[][] {{i, -WALL}, {i, WALL}, {-WALL, i}, {WALL, i}}) {
                    boolean gate = java.util.Arrays.stream(GATES).anyMatch(
                            g -> Math.abs(at[0] - g[0]) <= 1 && Math.abs(at[1] - g[1]) <= 1);
                    if (!gate) {
                        b.fill(at[0], 1, at[1], at[0], 2, at[1], Blocks.SPRUCE_LOG);
                        b.set(at[0], 3, at[1], i % 4 == 0 ? Blocks.LANTERN : Blocks.SPRUCE_FENCE);
                    }
                }
            }
            java.util.Arrays.fill(gateOpen, true);
            gates(level);
        }
        for (int i = 0; i < outposts; i++) {
            outpost(b, OUTPOST_AT[i][0], OUTPOST_AT[i][1]);
        }
        if (has(Upgrade.FARMER)) {
            b.set(7, 1, -2, Blocks.BLAST_FURNACE);
            b.set(7, 2, -2, Blocks.STONECUTTER);
            b.set(7, 1, -3, Blocks.SPRUCE_LOG);
            b.set(7, 1, -1, Blocks.BARREL);
        }
        for (Upgrade upgrade : Upgrade.values()) {
            int i = upgrade.ordinal();
            remove(signs[i]);
            signs[i] = button(level, spot(-4 + i * 2, 1, 7), 0.8f, i % 2 == 0 ? 0.8f : 1.7f, label(upgrade));
        }
    }

    private static void outpost(Builder b, int x, int z) {
        b.fill(x - 2, 0, z - 2, x + 2, 0, z + 2, Blocks.SPRUCE_PLANKS);
        for (int dx = -2; dx <= 2; dx += 4) {
            for (int dz = -2; dz <= 2; dz += 4) {
                b.fill(x + dx, 1, z + dz, x + dx, 3, z + dz, Blocks.SPRUCE_FENCE);
            }
        }
        b.fill(x - 2, 4, z - 2, x + 2, 4, z + 2, Blocks.SPRUCE_SLAB);
        b.set(x, 4, z, Blocks.SEA_LANTERN);
        b.fill(x - 1, 5, z - 1, x + 1, 5, z + 1, Blocks.SPRUCE_FENCE);
        b.set(x, 5, z, Blocks.LANTERN);
    }

    private String label(Upgrade upgrade) {
        if (upgrade == Upgrade.OUTPOST) {
            return outposts >= OUTPOSTS ? "All outposts built"
                    : "Outpost " + upgrade.cost + " wood (" + outposts + "/" + OUTPOSTS + ")";
        }
        return has(upgrade) ? upgrade.title + " (done)" : upgrade.title + " " + upgrade.cost + " wood";
    }

    private void buy(ServerPlayer player, ServerLevel level, Upgrade upgrade) {
        if (upgrade == Upgrade.OUTPOST ? outposts >= OUTPOSTS : has(upgrade)) {
            say(player, "Already built");
            return;
        }
        if (wood < upgrade.cost) {
            say(player, upgrade.title + " needs " + upgrade.cost + " wood. You have " + wood + ".");
            return;
        }
        wood -= upgrade.cost;
        if (upgrade == Upgrade.OUTPOST) {
            outposts++;
            tell("An outpost is lit " + (outposts == 1 ? "east" : outposts == 2 ? "west" : outposts == 3 ? "north"
                    : "south") + " of camp.");
        } else {
            built |= upgrade.bit();
            tell(upgrade.title + " built.");
        }
        sound(level, player.position(), SoundEvents.ANVIL_USE, 1.2f);
        camp(level);
        for (ServerPlayer each : online()) {
            kit(each);
            SaveData.PlayerData data = SaveData.of(each.getUUID());
            data.emberBuilt = built;
            data.emberOutposts = outposts;
        }
        SaveData.save();
    }

    /** Gates open for players and the campers following them, and shut behind them. */
    private void gates(ServerLevel level) {
        Builder b = new Builder(level, center);
        // A camper being walked home may trail far behind, so the gates stay open for the whole trip.
        boolean escorting = children.stream().anyMatch(c -> !c.safe && c.follows != null);
        for (int i = 0; i < GATES.length; i++) {
            int x = GATES[i][0];
            int z = GATES[i][1];
            Vec3 at = spot(x, 1, z);
            boolean open = escorting || online().stream().anyMatch(p -> p.position().distanceTo(at) < 3.5);
            if (open != gateOpen[i]) {
                gateOpen[i] = open;
                int ax = z == 0 ? 0 : 1;
                int az = 1 - ax;
                for (int side = -1; side <= 1; side++) {
                    for (int y = 1; y <= 2; y++) {
                        b.set(x + side * ax, y, z + side * az, open ? Blocks.AIR : Blocks.IRON_BARS);
                    }
                }
                sound(level, at, open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE, 0.8f);
            }
        }
    }

    private Vec3 seat(int child) {
        int[] tent = TENT_AT[child];
        return spot(tent[0], 1, tent[1] - Integer.signum(tent[1]) * 2.4);
    }

    /** A little A-frame, its mouth towards the fire. */
    private void tent(ServerLevel level, int child) {
        Builder b = new Builder(level, center);
        int x = TENT_AT[child][0];
        int z = TENT_AT[child][1];
        Block wool = TENT_COLOURS[child];
        for (int dz = -1; dz <= 1; dz++) {
            b.set(x - 1, 1, z + dz, wool);
            b.set(x + 1, 1, z + dz, wool);
            b.set(x, 2, z + dz, wool);
        }
        b.set(x, 1, z + Integer.signum(z), wool);
        b.set(x, 1, z, Blocks.WHITE_CARPET);
    }

    /** Yours, once everyone is home. */
    private void bigTent(ServerLevel level) {
        Builder b = new Builder(level, center);
        for (int z = -9; z <= -6; z++) {
            for (int x = -3; x <= 3; x++) {
                int roof = 4 - Math.abs(x);
                b.set(x, roof, z, x % 2 == 0 ? Blocks.ORANGE_WOOL : Blocks.WHITE_WOOL);
                if (z == -9) {
                    b.fill(x, 1, z, x, roof, z, Blocks.WHITE_WOOL);
                } else if (roof > 1) {
                    b.set(x, 1, z, Blocks.RED_CARPET);
                }
            }
        }
        b.set(0, 3, -8, Blocks.LANTERN);
        b.set(-1, 1, -8, Blocks.BARREL);
        b.set(1, 1, -8, Blocks.CRAFTING_TABLE);
    }

    private void bush(ServerLevel level) {
        for (int tries = 0; tries < 30; tries++) {
            int x = RANDOM.nextInt(HALF * 2 - 6) - HALF + 3;
            int z = RANDOM.nextInt(HALF * 2 - 6) - HALF + 3;
            BlockPos pos = center.offset(x, 1, z);
            if (Math.max(Math.abs(x), Math.abs(z)) > WALL + 2 && level.isEmptyBlock(pos)) {
                Bush bush = new Bush();
                bush.pos = pos;
                level.setBlock(pos, Blocks.FLOWERING_AZALEA.defaultBlockState(), Block.UPDATE_CLIENTS);
                bush.box = button(level, spot(x, 1, z), 1.15f, 1.15f, null);
                bushes.add(bush);
                return;
            }
        }
    }

    // ---- actions ----

    @Override
    protected void hit(ServerPlayer player, BlockPos pos) {
        Camper camper = campers.get(player.getUUID());
        if (camper == null || now < camper.readyAt) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        for (Tree tree : trees) {
            int y = pos.getY() - center.getY();
            if (tree.standing && pos.getX() == center.getX() + tree.x && pos.getZ() == center.getZ() + tree.z
                    && y >= 1 && y <= 5) {
                boolean iron = has(Upgrade.IRON_AXE);
                camper.readyAt = now + (iron ? 5 : 8);
                sound(level, Vec3.atCenterOf(pos), SoundEvents.WOOD_BREAK, 0.9f);
                level.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.4,
                        0.2, 0.4, 0.1);
                if (++tree.chops >= (iron ? CHOPS / 2 : CHOPS)) {
                    fell(level, tree);
                    wood += 3;
                    say(player, "+3 wood");
                }
                return;
            }
        }
    }

    private void fell(ServerLevel level, Tree tree) {
        tree.standing = false;
        Builder b = new Builder(level, center);
        for (int y = 2; y <= 8; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    b.set(tree.x + x, y, tree.z + z, Blocks.AIR);
                }
            }
        }
        b.set(tree.x, 1, tree.z, Blocks.AIR);
        sound(level, spot(tree.x, 1, tree.z), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 0.7f);
    }

    @Override
    protected boolean clicked(ServerPlayer player, Entity entity, boolean attack) {
        ServerLevel level = (ServerLevel) player.level();
        Camper camper = campers.get(player.getUUID());
        if (camper == null) {
            return true;
        }
        for (Upgrade upgrade : Upgrade.values()) {
            if (entity == signs[upgrade.ordinal()]) {
                buy(player, level, upgrade);
                return true;
            }
        }
        if (entity == fire) {
            if (wood == 0) {
                say(player, "You have no wood. Punch a tree.");
            } else {
                int used = Math.min(wood, 3);
                wood -= used;
                fuel = Math.min(100, fuel + used * 8);
                sound(level, entity.position(), SoundEvents.FIRECHARGE_USE, 0.8f);
                // Every so much wood fed in, the camp grows and the light reaches further.
                if (fuel >= 100 && wood >= 12 && campLevel < 4) {
                    wood -= 12;
                    campLevel++;
                    tell("The fire grows. Camp level " + campLevel + ".");
                }
            }
            return true;
        }
        for (Bush bush : bushes) {
            if (entity == bush.box) {
                if (bush.ripe) {
                    bush.ripe = false;
                    camper.berries += 2;
                    level.setBlock(bush.pos, Blocks.DEAD_BUSH.defaultBlockState(), Block.UPDATE_CLIENTS);
                    sound(level, entity.position(), SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, 1f);
                    say(player, "+2 berries");
                } else {
                    say(player, "Picked clean. It will grow back.");
                }
                return true;
            }
        }
        for (Child child : children) {
            if (child.bot.body == entity && !child.safe) {
                child.follows = player.getUUID();
                chat(player, "\"You found me! I'll follow you back.\"");
                return true;
            }
        }
        for (Iterator<Cultist> it = cultists.iterator(); it.hasNext();) {
            Cultist cultist = it.next();
            if (cultist.bot.body == entity && now >= camper.readyAt) {
                camper.readyAt = now + 10;
                sound(level, cultist.bot.pos(), SoundEvents.PLAYER_ATTACK_STRONG, 1f);
                Vec3 at = cultist.bot.pos().add(0, 1, 0);
                level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 5, 0.2, 0.2, 0.2, 0.1);
                cultist.bot.body.setDeltaMovement(cultist.bot.pos().subtract(player.position()).normalize().scale(0.6));
                if (--cultist.health <= 0) {
                    removeBot(cultist.bot);
                    it.remove();
                    camper.berries += 2;
                    say(player, "They drop some berries. +2");
                }
                return true;
            }
        }
        if (!attack) {
            used(player);
        }
        return true;
    }

    @Override
    protected void used(ServerPlayer player) {
        Camper camper = campers.get(player.getUUID());
        if (camper != null && camper.berries > 0 && (camper.hunger < 95 || camper.health < 100)) {
            camper.berries--;
            camper.hunger = Math.min(100, camper.hunger + 22);
            camper.health = Math.min(100, camper.health + 8);
            sound((ServerLevel) player.level(), player.position(), SoundEvents.GENERIC_EAT.value(), 1f);
        }
    }

    // ---- running ----

    /** How far the firelight reaches. It shrinks as the fire runs low. */
    private double light() {
        return fuel <= 0 ? 0 : 5 + campLevel * 2.5 * Math.min(1, 0.4 + fuel / 100);
    }

    private boolean lit(Vec3 at) {
        if (at.subtract(spot(0, 1, 0)).horizontalDistance() < light()) {
            return true;
        }
        for (int i = 0; i < outposts; i++) {
            if (at.subtract(spot(OUTPOST_AT[i][0], 1, OUTPOST_AT[i][1])).horizontalDistance() < OUTPOST_LIGHT) {
                return true;
            }
        }
        return false;
    }

    /** The beam while the flashlight is in hand. It drives the Hollow off. */
    private void shine(ServerLevel level, ServerPlayer player) {
        if (!has(Upgrade.FLASHLIGHT) || !player.getMainHandItem().is(Items.SPYGLASS)) {
            return;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        if (now % 2 == 0) {
            for (double d = 2; d < 12; d += 2) {
                Vec3 at = eye.add(look.scale(d));
                level.sendParticles(ParticleTypes.END_ROD, at.x, at.y - 0.3, at.z, 1, d * 0.03, d * 0.03, d * 0.03, 0);
            }
        }
        if (hollow == null) {
            return;
        }
        Vec3 to = hollow.pos().add(0, 1.4, 0).subtract(eye);
        if (to.length() < 18 && to.normalize().dot(look) > 0.93 && player.hasLineOfSight(hollow.body)) {
            if (now >= scaredUntil) {
                sound(level, hollow.pos(), SoundEvents.PHANTOM_HURT, 0.5f);
            }
            scaredUntil = now + 60;
            scaredFrom = player.position();
        }
    }

    private void dawn(ServerLevel level) {
        night = false;
        phaseEnds = now + DAY;
        level.setDayTime(1000);
        long safe = children.stream().filter(c -> c.safe).count();
        nights = Math.min(GOAL, nights + 1 + (int) safe);
        cultists.forEach(c -> removeBot(c.bot));
        cultists.clear();
        if (hollow != null) {
            removeBot(hollow);
            hollow = null;
        }
        // Morning brings fruit back and new growth.
        Builder b = new Builder(level, center);
        bushes.forEach(bush -> {
            bush.ripe = true;
            level.setBlock(bush.pos, Blocks.FLOWERING_AZALEA.defaultBlockState(), Block.UPDATE_CLIENTS);
        });
        trees.stream().filter(t -> !t.standing && RANDOM.nextInt(3) == 0).forEach(t -> grow(b, t));
        for (ServerPlayer player : online()) {
            SaveData.PlayerData data = SaveData.of(player.getUUID());
            data.emberNight = nights;
            data.emberBest = Math.max(data.emberBest, nights);
            title(player, "§6Night " + nights + " of " + GOAL, "You saw the dawn");
        }
        SaveData.save();
        if (nights >= GOAL) {
            for (ServerPlayer player : online()) {
                title(player, "§aYOU MADE IT", GOAL + " nights in Emberwood");
                SaveData.PlayerData data = SaveData.of(player.getUUID());
                data.emberWins++;
                data.emberNight = 0;
                data.emberBuilt = 0;
                data.emberOutposts = 0;
                data.emberKids = 0;
            }
            nights = 0;
        }
    }

    private void dusk(ServerLevel level) {
        night = true;
        phaseEnds = now + NIGHT;
        level.setDayTime(18000);
        hollow = spawnBot(level, "§4The Hollow", spot(RANDOM.nextBoolean() ? 38 : -38, 1, RANDOM.nextInt(60) - 30));
        hollow.body.setShiftKeyDown(false);
        var scale = hollow.body.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
        if (scale != null) {
            scale.setBaseValue(1.5);
        }
        // Raiders from the third night on, more as the weeks pass.
        for (int i = 0; i < Math.min(4, nights / 3); i++) {
            Cultist cultist = new Cultist();
            cultist.bot = spawnBot(level, "§5Cultist", spot(RANDOM.nextInt(70) - 35, 1, i % 2 == 0 ? 36 : -36));
            cultists.add(cultist);
        }
        sound(level, spot(0, 3, 0), SoundEvents.AMBIENT_CAVE.value(), 0.7f);
        tell("§cNight falls. Get to the fire.");
    }

    @Override
    protected void update(ServerLevel level) {
        if (now >= phaseEnds) {
            if (night) {
                dawn(level);
            } else {
                dusk(level);
            }
        }
        // A dark forest would otherwise fill with ordinary monsters.
        if (now % 10 == 0) {
            level.getEntitiesOfClass(Monster.class, new AABB(center).inflate(HALF + 4, 20, HALF + 4))
                    .forEach(Entity::discard);
        }
        boolean eternal = online().stream().anyMatch(Eternal::in);
        fuel = eternal ? 100 : Math.max(0, fuel - (night ? 0.045f : 0.015f));
        if (has(Upgrade.WALLS) && now % 5 == 0) {
            gates(level);
        }
        if (has(Upgrade.FARMER) && now % 20 == 0) {
            wood++;
            Vec3 saw = spot(7, 2.8, -2);
            level.sendParticles(ParticleTypes.CRIT, saw.x, saw.y, saw.z, 6, 0.2, 0.1, 0.2, 0.1);
            if (now % 40 == 0) {
                sound(level, saw, SoundEvents.UI_STONECUTTER_TAKE_RESULT, 0.9f);
            }
        }
        boolean burning = fuel > 0;
        if (now % 10 == 0) {
            var state = level.getBlockState(center.above());
            if (state.is(Blocks.CAMPFIRE)) {
                var wanted = state.setValue(net.minecraft.world.level.block.CampfireBlock.LIT, burning);
                if (wanted != state) {
                    level.setBlock(center.above(), wanted, Block.UPDATE_CLIENTS);
                }
            }
            // The edge of the light, marked in sparks.
            for (int i = 0; i < outposts * 8; i++) {
                double a = i % 8 * Math.PI / 4 + now * 0.003;
                Vec3 at = spot(OUTPOST_AT[i / 8][0] + Math.cos(a) * OUTPOST_LIGHT, 1.1,
                        OUTPOST_AT[i / 8][1] + Math.sin(a) * OUTPOST_LIGHT);
                level.sendParticles(ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
            for (int i = 0; burning && i < 24; i++) {
                double a = i * Math.PI / 12 + now * 0.003;
                Vec3 at = spot(Math.cos(a) * light(), 1.1, Math.sin(a) * light());
                level.sendParticles(ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
        }
        List<ServerPlayer> here = online().stream().filter(p -> !p.isSpectator()).toList();
        for (ServerPlayer player : here) {
            Camper camper = campers.get(player.getUUID());
            if (camper == null) {
                continue;
            }
            camper.hunger = Eternal.in(player) ? 100 : Math.max(0, camper.hunger - 0.03f);
            shine(level, player);
            if (camper.hunger <= 0 && now % 40 == 0) {
                hurt(level, player, 5);
            }
            if (night && !lit(player.position()) && now % 20 == 0 && !Eternal.in(player)
                    && !(has(Upgrade.FLASHLIGHT) && player.getMainHandItem().is(Items.SPYGLASS))) {
                player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 45, 0, false, false, false));
            }
            if (now % 5 == 0) {
                Vec3 home = spot(0, 1, 0).subtract(player.position());
                say(player, (night ? "Night " : "Day ") + "(" + nights + "/" + GOAL + ") " + (phaseEnds - now) / 20
                        + "s   HP " + (int) camper.health + "  Food " + (int) camper.hunger + "   Wood " + wood
                        + "  Berries " + camper.berries + "  Fire " + (int) fuel + "%   Camp "
                        + (int) home.horizontalDistance() + "m");
            }
        }
        campersFollow(level);
        if (night) {
            stalk(level, here);
            raid(level, here);
        }
    }

    private void campersFollow(ServerLevel level) {
        for (Child child : children) {
            if (child.safe) {
                continue;
            }
            ServerPlayer leader = child.follows == null ? null : server.getPlayerList().getPlayer(child.follows);
            if (leader != null && child.bot.pos().distanceTo(spot(0, 1, 0)) < 6) {
                child.safe = true;
                child.bot.body.setCustomName(Component.literal("§a" + child.bot.body.getCustomName().getString()
                        .replace("§eLost ", "")));
                int index = children.indexOf(child);
                Vec3 seat = seat(index);
                child.bot.body.teleportTo(seat.x, seat.y, seat.z);
                face(child.bot, spot(0, 1, 0));
                tent(level, index);
                tell("A camper is safe, with a tent of their own. Each night now counts for more.");
                int home = 0;
                for (int i = 0; i < children.size(); i++) {
                    home |= children.get(i).safe ? 1 << i : 0;
                }
                for (ServerPlayer player : online()) {
                    SaveData.of(player.getUUID()).emberKids = home;
                }
                if (home == ALL_KIDS) {
                    bigTent(level);
                    online().forEach(p -> title(p, "§6Everyone is home", "The big tent is yours"));
                }
                SaveData.save();
                continue;
            }
            walk(level, child.bot, leader != null && leader.position().distanceTo(child.bot.pos()) > 2.5
                    ? leader.position() : null, 0.22);
        }
    }

    private void stalk(ServerLevel level, List<ServerPlayer> here) {
        if (hollow == null) {
            return;
        }
        Vec3 me = hollow.pos();
        ServerPlayer prey = null;
        for (ServerPlayer player : here) {
            if (!lit(player.position()) && (prey == null || player.distanceToSqr(me) < prey.distanceToSqr(me))) {
                prey = player;
            }
        }
        Vec3 goal;
        if (lit(me) || now < scaredUntil) {
            // Firelight, and the flashlight, drive it off.
            Vec3 from = now < scaredUntil ? scaredFrom : spot(0, 1, 0);
            goal = me.add(me.subtract(from).multiply(1, 0, 1).normalize().scale(8));
        } else if (prey != null) {
            goal = prey.position();
        } else {
            double a = now * 0.008;
            goal = spot(Math.cos(a) * (light() + 5), 1, Math.sin(a) * (light() + 5));
        }
        walk(level, hollow, goal, lit(me) || now < scaredUntil ? 0.3 : 0.17 + nights * 0.0006);
        if (prey != null && now >= scaredUntil && prey.position().distanceTo(me) < 2.2 && now >= hollowReadyAt) {
            hollowReadyAt = now + 40;
            scaredUntil = now + 30;
            scaredFrom = prey.position();
            hollow.body.swing(InteractionHand.MAIN_HAND, true);
            sound(level, me, SoundEvents.WARDEN_ATTACK_IMPACT, 0.8f);
            hurt(level, prey, 35);
        }
        if (now % 40 == 0 && hollow != null) {
            sound(level, me, SoundEvents.WARDEN_AMBIENT, 0.6f);
        }
        if (hollow != null) {
            level.sendParticles(ParticleTypes.SMOKE, me.x, me.y + 1.5, me.z, 4, 0.3, 0.8, 0.3, 0);
        }
    }

    private void raid(ServerLevel level, List<ServerPlayer> here) {
        for (Cultist cultist : cultists) {
            ServerPlayer prey = null;
            for (ServerPlayer player : here) {
                if (prey == null || player.distanceToSqr(cultist.bot.pos()) < prey.distanceToSqr(cultist.bot.pos())) {
                    prey = player;
                }
            }
            if (prey == null) {
                return;
            }
            boolean close = cultist.bot.pos().distanceTo(prey.position()) < 1.8;
            walk(level, cultist.bot, close ? null : prey.position(), 0.14);
            if (close && now >= cultist.readyAt) {
                cultist.readyAt = now + 30;
                cultist.bot.body.swing(InteractionHand.MAIN_HAND, true);
                hurt(level, prey, 10);
                if (!night) {
                    return;
                }
            }
        }
    }

    private void hurt(ServerLevel level, ServerPlayer player, float amount) {
        if (Eternal.in(player)) {
            return;
        }
        Camper camper = campers.get(player.getUUID());
        camper.health -= amount;
        sound(level, player.position(), SoundEvents.PLAYER_HURT, 1f);
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(player));
        if (camper.health > 0) {
            return;
        }
        // Falling costs the night's progress and the woodpile, but the camp stands.
        camper.health = 100;
        camper.hunger = 100;
        camper.berries = 1;
        wood = 0;
        nights = Math.max(0, nights - 3);
        SaveData.of(player.getUUID()).emberNight = nights;
        children.stream().filter(c -> player.getUUID().equals(c.follows)).forEach(c -> c.follows = null);
        title(player, "§cYOU FELL", "Back at camp. Three nights lost.");
        sendToStart(player, level);
    }
}
