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
    private static final int CHOPS = 4;
    private static final String[] LOST = {"Poppy", "Arlo", "June", "Felix"};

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
                if (x * x + z * z < 121 || forest.nextInt(5) == 0) {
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
            nights = SaveData.of(player.getUUID()).emberNight;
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
                child.bot = spawnBot(level, "§eLost " + LOST[i],
                        spot(Math.round(Math.cos(a) * (24 + i * 4)), 1, Math.round(Math.sin(a) * (24 + i * 4))));
                var size = child.bot.body.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
                if (size != null) {
                    size.setBaseValue(0.7);
                }
                children.add(child);
            }
        }
        campers.put(player.getUUID(), new Camper());
        GameBook.arm(player, new ItemStack(Items.STONE_AXE), "Camp Axe");
        sendToStart(player, level);
        chat(player, "Emberwood. Survive " + GOAL + " nights. Punch trees for wood and feed the fire. Click bushes for"
                + " berries, right click to eat. Click a lost camper and walk them home: each one makes every night count"
                + " for more. At night stay in the firelight; the Hollow fears it.");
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
        night = false;
    }

    private void bush(ServerLevel level) {
        for (int tries = 0; tries < 30; tries++) {
            int x = RANDOM.nextInt(HALF * 2 - 6) - HALF + 3;
            int z = RANDOM.nextInt(HALF * 2 - 6) - HALF + 3;
            BlockPos pos = center.offset(x, 1, z);
            if (x * x + z * z > 100 && level.isEmptyBlock(pos)) {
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
                camper.readyAt = now + 8;
                sound(level, Vec3.atCenterOf(pos), SoundEvents.WOOD_BREAK, 0.9f);
                level.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.4,
                        0.2, 0.4, 0.1);
                if (++tree.chops >= CHOPS) {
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
        return at.subtract(spot(0, 1, 0)).horizontalDistance() < light();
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
        fuel = Math.max(0, fuel - (night ? 0.045f : 0.015f));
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
            camper.hunger = Math.max(0, camper.hunger - 0.03f);
            if (camper.hunger <= 0 && now % 40 == 0) {
                hurt(level, player, 5);
            }
            if (night && !lit(player.position()) && now % 20 == 0) {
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
                Vec3 seat = spot(-3 + children.indexOf(child) * 2, 1, -3);
                child.bot.body.teleportTo(seat.x, seat.y, seat.z);
                tell("A camper is safe. Each night now counts for more.");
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
            // Firelight drives it off.
            goal = me.add(me.subtract(spot(0, 1, 0)).multiply(1, 0, 1).normalize().scale(8));
        } else if (prey != null) {
            goal = prey.position();
        } else {
            double a = now * 0.008;
            goal = spot(Math.cos(a) * (light() + 5), 1, Math.sin(a) * (light() + 5));
        }
        walk(level, hollow, goal, lit(me) ? 0.3 : 0.17 + nights * 0.0006);
        if (prey != null && prey.position().distanceTo(me) < 2.2 && now >= hollowReadyAt) {
            hollowReadyAt = now + 40;
            scaredUntil = now + 30;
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
