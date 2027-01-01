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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * A train across the wasteland. The train stays put and the land goes by, so riding it is
 * smooth; every stop raises a ghost town beside the track to loot.
 */
final class LastLine extends MiniGame {
    /** Half the width and length of the box of desert, and how high its sky is. */
    private static final int WIDE = 20;
    private static final int LONG = 28;
    private static final int SKY = 14;
    private static final int STOP_EVERY = 500;
    private static final int GOAL = 10_000;
    private static final int DAY = 1200;
    private static final int NIGHT = 700;

    private enum Gun {
        REVOLVER("Revolver", Items.CROSSBOW, 8, 6, 2, 0),
        RIFLE("Rifle", Items.SPYGLASS, 6, 12, 5, 80),
        MINIGUN("Minigun", Items.BREEZE_ROD, 2, 0, 2, 220);

        final String title;
        final Item item;
        final int delay;
        /** Rounds before reloading; none means it never runs dry. */
        final int clip;
        final int damage;
        final int cost;

        Gun(String title, Item item, int delay, int clip, int damage, int cost) {
            this.title = title;
            this.item = item;
            this.delay = delay;
            this.clip = clip;
            this.damage = damage;
            this.cost = cost;
        }
    }

    private static final int WALL_COST = 60;
    private static final int[] ENGINE_COST = {50, 90};

    private static final class Rider {
        float health = 100;
        int ammo = 60;
        int loaded = Gun.REVOLVER.clip;
        long readyAt;
        /** The minigun keeps firing until this, while the button is held. */
        long firingUntil;
    }

    private static final class Husk {
        Bot bot;
        int health;
        long readyAt;
    }

    private static final class Scenery {
        Entity entity;
        double z;
    }

    private static final class Crate {
        Interaction box;
        Entity model;
        int kind;
    }

    private final Map<UUID, Rider> riders = new HashMap<>();
    private final List<Husk> husks = new ArrayList<>();
    private final List<Scenery> scenery = new ArrayList<>();
    private final List<Crate> crates = new ArrayList<>();
    private Interaction boiler;
    private Interaction medic;
    private Interaction ammoStall;
    private double distance;
    private double fuel;
    private int coal;
    private int money;
    private boolean stopped;
    private int nextStop;
    private long nextHuskAt;
    private long restartAt;
    private Gun gun = Gun.REVOLVER;
    private boolean walls;
    private int engine;
    private boolean night;
    private long phaseEnds;
    private Interaction wallSign;
    private Interaction engineSign;
    private Interaction gunSign;

    LastLine() {
        super("lastline", "Last Line", new BlockPos(4600, 120, 1400));
    }

    @Override
    protected void build(ServerLevel level) {
        Builder b = new Builder(level, center);
        for (int x = -26; x <= 26; x++) {
            for (int z = -43; z <= 43; z++) {
                boolean inside = Math.abs(x) < WIDE && Math.abs(z) < LONG;
                // Anything left of an older, wider desert goes.
                if (!inside) {
                    b.fill(x, -2, z, x, SKY, z, Blocks.AIR);
                    continue;
                }
                b.set(x, -2, z, Blocks.SANDSTONE);
                b.set(x, -1, z, Math.abs(x) <= 2 ? Blocks.GRAVEL : Blocks.SAND);
                b.set(x, 0, z, Math.abs(x) == 1 ? Blocks.IRON_BLOCK : x == 0 ? Blocks.DARK_OAK_PLANKS : Blocks.AIR);
                b.fill(x, 1, z, x, SKY - 1, z, Blocks.AIR);
            }
        }
        sky(b, false);
        // The train runs north: engine at the front, two open cars behind. Its deck is at y = 1.
        b.fill(-3, 1, -14, 3, 1, 14, Blocks.SPRUCE_PLANKS);
        for (int z : new int[] {-4, 5}) {
            for (int x = -3; x <= 3; x++) {
                b.set(x, 1, z, Math.abs(x) <= 1 ? Blocks.SPRUCE_SLAB : Blocks.AIR);
            }
        }
        // Engine.
        b.fill(-2, 2, -14, 2, 4, -9, Blocks.BLACK_CONCRETE);
        b.fill(-1, 5, -13, -1, 6, -13, Blocks.POLISHED_BLACKSTONE);
        b.fill(1, 2, -15, -1, 2, -15, Blocks.IRON_BARS);
        b.set(0, 3, -14, Blocks.SEA_LANTERN);
        b.fill(-1, 2, -9, 1, 3, -9, Blocks.POLISHED_DEEPSLATE);
        b.set(0, 2, -9, Blocks.SHROOMLIGHT);
        // Rails round the cars, with gaps to step down through.
        for (int z = -8; z <= 14; z++) {
            if (z % 5 != 0 && z != -4 && z != 5) {
                b.set(-3, 2, z, Blocks.SPRUCE_FENCE);
                b.set(3, 2, z, Blocks.SPRUCE_FENCE);
            }
        }
        b.fill(-3, 2, 14, 3, 2, 14, Blocks.SPRUCE_FENCE);
        b.fill(-2, 2, 11, -2, 3, 13, Blocks.BARREL);
        // Steps down to the sand at each gap.
        for (int z : new int[] {-5, 0, 10}) {
            for (int side : new int[] {-1, 1}) {
                // Half a block at a time: 0.5, 1, 1.5, then the deck at 2.
                b.set(side * 6, 0, z, Blocks.SPRUCE_SLAB);
                b.set(side * 5, 0, z, Blocks.SPRUCE_PLANKS);
                b.set(side * 4, 0, z, Blocks.SPRUCE_PLANKS);
                b.set(side * 4, 1, z, Blocks.SPRUCE_SLAB);
            }
        }
    }

    /** The walls and lid of the box are the sky: blue with a sun, or black with stars. */
    private static void sky(Builder b, boolean night) {
        for (int x = -WIDE; x <= WIDE; x++) {
            for (int z = -LONG; z <= LONG; z++) {
                boolean side = Math.abs(x) == WIDE || Math.abs(z) == LONG;
                boolean star = Math.floorMod(x * 31 + z * 17, 37) == 0;
                boolean orb = Math.abs(x - 9) <= 2 && Math.abs(z + 15) <= 2;
                b.set(x, SKY, z, night ? orb ? Blocks.SMOOTH_QUARTZ : star ? Blocks.SEA_LANTERN : Blocks.BLACK_CONCRETE
                        : orb ? Blocks.SHROOMLIGHT : Math.floorMod(x / 3 * 7 + z / 2 * 5, 23) == 0
                                ? Blocks.WHITE_CONCRETE : Blocks.LIGHT_BLUE_CONCRETE);
                if (side) {
                    for (int y = -1; y < SKY; y++) {
                        boolean twinkle = Math.floorMod(x * 13 + z * 7 + y * 29, 41) == 0;
                        b.set(x, y, z, night
                                ? y > 3 && twinkle ? Blocks.SEA_LANTERN : y < 2 ? Blocks.BLUE_TERRACOTTA
                                        : Blocks.BLACK_CONCRETE
                                : y < 2 ? Blocks.WHITE_CONCRETE : Blocks.LIGHT_BLUE_CONCRETE);
                    }
                }
            }
        }
        // No daylight gets into a closed box, so it is lit from inside.
        BlockState glow = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, night ? 11 : 15);
        for (int x = -WIDE + 4; x < WIDE; x += 7) {
            for (int z = -LONG + 4; z < LONG; z += 7) {
                b.set(x, 7, z, glow);
            }
        }
    }

    /** Side walls round the cars: closed while moving, with the stair gaps open at a stop. */
    private void fitWalls(ServerLevel level) {
        Builder b = new Builder(level, center);
        for (int z = -8; z <= 14; z++) {
            boolean stair = z == -5 || z == 0 || z == 10;
            for (int x : new int[] {-3, 3}) {
                if (walls) {
                    boolean open = stair && stopped;
                    b.set(x, 2, z, open ? Blocks.AIR : Blocks.SPRUCE_PLANKS);
                    b.set(x, 3, z, open ? Blocks.AIR : Blocks.IRON_BARS);
                } else {
                    boolean rail = z % 5 != 0 && z != -4 && z != 5;
                    b.set(x, 2, z, rail ? Blocks.SPRUCE_FENCE : Blocks.AIR);
                    b.set(x, 3, z, Blocks.AIR);
                }
            }
        }
        for (int x = -2; x <= 2; x++) {
            b.set(x, 2, 14, walls ? Blocks.SPRUCE_PLANKS : Blocks.SPRUCE_FENCE);
            b.set(x, 3, 14, walls ? Blocks.IRON_BARS : Blocks.AIR);
        }
    }

    private void labelUpgrades() {
        wallSign.setCustomName(Component.literal(walls ? "Walls fitted" : "Walls  $" + WALL_COST));
        engineSign.setCustomName(Component.literal(engine >= ENGINE_COST.length ? "Engine maxed"
                : "Engine  $" + ENGINE_COST[engine]));
        Gun next = gun == Gun.MINIGUN ? null : Gun.values()[gun.ordinal() + 1];
        gunSign.setCustomName(Component.literal(next == null ? "Minigun fitted" : next.title + "  $" + next.cost));
    }

    private boolean spend(ServerPlayer player, int cost) {
        if (money < cost) {
            say(player, "That costs $" + cost + ". You have $" + money + ".");
            return false;
        }
        money -= cost;
        sound((ServerLevel) player.level(), player.position(), SoundEvents.ANVIL_USE, 1.4f);
        return true;
    }

    private void arm(ServerPlayer player) {
        GameBook.arm(player, new ItemStack(gun.item), gun.title + " (right click)");
        Rider rider = riders.get(player.getUUID());
        if (rider != null) {
            rider.loaded = gun.clip;
        }
    }

    private static void daylight(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, false, false, false));
    }

    // ---- players ----

    @Override
    protected void welcome(ServerPlayer player, ServerLevel level) {
        if (boiler == null) {
            newRun(level);
        }
        riders.put(player.getUUID(), new Rider());
        if (Eternal.in(player)) {
            gun = Gun.MINIGUN;
            walls = true;
            engine = ENGINE_COST.length;
            money = 999_999;
            coal = 999;
            fitWalls(level);
            labelUpgrades();
        }
        arm(player);
        sendToStart(player, level);
        if (!night) {
            daylight(player);
        }
        chat(player, "Last Line. Ride " + GOAL / 1000 + " km to safety. Click the firebox to feed it coal. Loot the"
                + " ghost towns for coal, ammo and cash, and buy walls, a faster engine and better guns at the back"
                + " of the train. The husks only come out at night. Right click to shoot.");
    }

    @Override
    void sendToStart(ServerPlayer player, ServerLevel level) {
        send(player, level, spot(0, 2, 2), 180);
    }

    @Override
    protected void left(ServerPlayer player) {
        riders.remove(player.getUUID());
        player.removeEffect(MobEffects.NIGHT_VISION);
    }

    @Override
    protected void reset() {
        riders.clear();
        husks.clear();
        scenery.clear();
        crates.clear();
        boiler = null;
        medic = null;
        restartAt = 0;
    }

    private void newRun(ServerLevel level) {
        husks.forEach(h -> removeBot(h.bot));
        husks.clear();
        clearTown(level);
        scenery.forEach(s -> remove(s.entity));
        scenery.clear();
        remove(boiler);
        boiler = button(level, spot(0, 2, -7.9), 1.2f, 1.4f, "Firebox");
        distance = 0;
        fuel = 60;
        coal = 6;
        money = 0;
        gun = Gun.REVOLVER;
        walls = false;
        engine = 0;
        night = false;
        phaseEnds = now + DAY;
        stopped = false;
        nextStop = STOP_EVERY;
        nextHuskAt = now + 200;
        Builder b = new Builder(level, center);
        sky(b, false);
        fitWalls(level);
        remove(wallSign);
        remove(engineSign);
        remove(gunSign);
        wallSign = button(level, spot(-2, 2, 7), 0.9f, 1.2f, "");
        engineSign = button(level, spot(0, 2, 8), 0.9f, 1.9f, "");
        gunSign = button(level, spot(2, 2, 7), 0.9f, 1.2f, "");
        block(level, spot(-2, 2, 7), Blocks.BRICKS, 0f, 0.6f, 0.6f, 0.4f);
        block(level, spot(0, 2, 8), Blocks.PISTON, 0f, 0.6f, 0.6f, 0.6f);
        block(level, spot(2, 2, 7), Blocks.SMITHING_TABLE, 0f, 0.6f, 0.6f, 0.6f);
        labelUpgrades();
        for (int i = 0; i < 24; i++) {
            scatter(level, -LONG + 1 + i * (LONG - 1) * 2.0 / 24);
        }
    }

    /** A rock, cactus, dead bush or telegraph pole out on the sand. */
    private void scatter(ServerLevel level, double z) {
        double x = (RANDOM.nextBoolean() ? 1 : -1) * (12.5 + RANDOM.nextDouble() * 5.5);
        int kind = RANDOM.nextInt(4);
        Block block = switch (kind) {
            case 0 -> Blocks.CACTUS;
            case 1 -> Blocks.TERRACOTTA;
            case 2 -> Blocks.DEAD_BUSH;
            default -> Blocks.STRIPPED_DARK_OAK_LOG;
        };
        float w = kind == 1 ? 1 + RANDOM.nextFloat() * 3 : kind == 3 ? 0.35f : 1;
        float h = kind == 1 ? 0.6f + RANDOM.nextFloat() * 2 : kind == 3 ? 6 : kind == 0 ? 1 + RANDOM.nextInt(3) : 1;
        Scenery s = new Scenery();
        s.z = z;
        s.entity = block(level, spot(x, 0, z), block, 0f, w, h, w);
        scenery.add(s);
    }

    // ---- towns ----

    private void town(ServerLevel level) {
        stopped = true;
        Builder b = new Builder(level, center);
        Block[] walls = {Blocks.SPRUCE_PLANKS, Blocks.OAK_PLANKS, Blocks.CUT_SANDSTONE, Blocks.TERRACOTTA};
        for (int side : new int[] {-1, 1}) {
            for (int z0 : new int[] {-16, -3, 10}) {
                Block wall = walls[RANDOM.nextInt(walls.length)];
                int near = side * 9;
                int far = side * 17;
                for (int x = Math.min(near, far); x <= Math.max(near, far); x++) {
                    for (int z = z0; z <= z0 + 8; z++) {
                        boolean edge = x == near || x == far || z == z0 || z == z0 + 8;
                        b.set(x, -1, z, Blocks.COARSE_DIRT);
                        if (edge) {
                            boolean door = x == near && Math.abs(z - z0 - 4) <= 1;
                            boolean window = (x + z) % 3 == 0;
                            for (int y = 0; y <= 3; y++) {
                                b.set(x, y, z, door && y <= 2 ? Blocks.AIR
                                        : window && y == 1 ? Blocks.AIR : wall);
                            }
                        }
                        b.set(x, 4, z, Blocks.DARK_OAK_SLAB);
                    }
                }
                for (int i = 0; i < 2; i++) {
                    if (RANDOM.nextInt(4) != 0) {
                        Crate crate = new Crate();
                        crate.kind = RANDOM.nextInt(10);
                        Vec3 at = spot(side * (11 + RANDOM.nextInt(5)), 0, z0 + 1 + i * 6);
                        crate.model = block(level, at, Blocks.BARREL, 0f, 0.8f, 0.8f, 0.8f);
                        crate.box = button(level, at, 0.9f, 0.9f, "Search");
                        crates.add(crate);
                    }
                }
            }
        }
        medic = button(level, spot(-7.5, 0, -10), 1f, 2f, "Doctor: heal $15");
        block(level, spot(-7.5, 0, -10), Blocks.WHITE_WOOL, 0f, 0.7f, 1.7f, 0.5f);
        ammoStall = button(level, spot(7.5, 0, -10), 1f, 2f, "Trader: 12 rounds $10");
        block(level, spot(7.5, 0, -10), Blocks.BROWN_WOOL, 0f, 0.7f, 1.7f, 0.5f);
        fitWalls(level);
        sound(level, spot(0, 3, -12), SoundEvents.BELL_BLOCK, 0.6f);
        tell("A ghost town. Loot it, then click the firebox to pull out.");
    }

    private void clearTown(ServerLevel level) {
        Builder b = new Builder(level, center);
        for (int x = 9; x <= 17; x++) {
            for (int z = -16; z <= 18; z++) {
                for (int side : new int[] {-1, 1}) {
                    b.set(side * x, -1, z, Blocks.SAND);
                    b.fill(side * x, 0, z, side * x, 4, z, Blocks.AIR);
                }
            }
        }
        crates.forEach(c -> {
            remove(c.box);
            remove(c.model);
        });
        crates.clear();
        remove(medic);
        remove(ammoStall);
    }

    private void husk(ServerLevel level, Vec3 at) {
        Husk husk = new Husk();
        husk.health = 4 + (int) (distance / 2000);
        husk.bot = spawnBot(level, "§2Husk", at);
        husks.add(husk);
    }

    // ---- actions ----

    @Override
    protected boolean clicked(ServerPlayer player, Entity entity, boolean attack) {
        ServerLevel level = (ServerLevel) player.level();
        Rider rider = riders.get(player.getUUID());
        if (rider == null) {
            return true;
        }
        if (entity == wallSign) {
            if (!walls && spend(player, WALL_COST)) {
                walls = true;
                fitWalls(level);
                say(player, "Walls fitted");
            }
            labelUpgrades();
            return true;
        } else if (entity == engineSign) {
            if (engine < ENGINE_COST.length && spend(player, ENGINE_COST[engine])) {
                engine++;
                say(player, "Faster engine: towns come sooner");
            }
            labelUpgrades();
            return true;
        } else if (entity == gunSign) {
            if (gun != Gun.MINIGUN && spend(player, Gun.values()[gun.ordinal() + 1].cost)) {
                gun = Gun.values()[gun.ordinal() + 1];
                online().forEach(this::arm);
                say(player, gun == Gun.MINIGUN ? "MINIGUN. Hold right click. It never runs out." : "Rifle fitted");
            }
            labelUpgrades();
            return true;
        }
        if (entity == boiler) {
            if (stopped) {
                if (fuel < 20 && coal == 0) {
                    say(player, "No coal. Search the crates.");
                } else {
                    while (fuel < 60 && coal > 0) {
                        coal--;
                        fuel += 20;
                    }
                    clearTown(level);
                    stopped = false;
                    fitWalls(level);
                    sound(level, spot(0, 3, -12), SoundEvents.NOTE_BLOCK_FLUTE.value(), 0.6f);
                    tell("All aboard.");
                }
            } else if (coal > 0) {
                coal--;
                fuel = Math.min(100, fuel + 20);
                sound(level, entity.position(), SoundEvents.FIRECHARGE_USE, 0.7f);
            } else {
                say(player, "No coal left");
            }
        } else if (entity == medic) {
            if (money >= 15 && rider.health < 100) {
                money -= 15;
                rider.health = 100;
                say(player, "Patched up");
            } else {
                say(player, rider.health >= 100 ? "You're fine" : "Not enough cash");
            }
        } else if (entity == ammoStall) {
            if (money >= 10) {
                money -= 10;
                rider.ammo += 12;
                say(player, "+12 rounds");
            } else {
                say(player, "Not enough cash");
            }
        } else {
            for (Iterator<Crate> it = crates.iterator(); it.hasNext();) {
                Crate crate = it.next();
                if (entity == crate.box) {
                    if (crate.kind < 4) {
                        coal += 2;
                        say(player, "+2 coal");
                    } else if (crate.kind < 7) {
                        rider.ammo += 8;
                        say(player, "+8 rounds");
                    } else {
                        int cash = 20 + RANDOM.nextInt(25);
                        money += cash;
                        say(player, "+$" + cash);
                    }
                    sound(level, crate.box.position(), SoundEvents.BARREL_OPEN, 1.1f);
                    remove(crate.box);
                    remove(crate.model);
                    it.remove();
                    return true;
                }
            }
            used(player);
        }
        return true;
    }

    @Override
    protected void used(ServerPlayer player) {
        Rider rider = riders.get(player.getUUID());
        if (rider == null) {
            return;
        }
        if (gun == Gun.MINIGUN) {
            // A held button only clicks a few times a second; the barrels keep turning between.
            rider.firingUntil = now + 5;
        } else {
            fire(player, rider);
        }
    }

    private void fire(ServerPlayer player, Rider rider) {
        if (now < rider.readyAt) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (gun.clip > 0 && rider.loaded == 0) {
            int take = Math.min(gun.clip, rider.ammo);
            if (take == 0) {
                say(player, "Out of ammo");
                return;
            }
            rider.ammo -= take;
            rider.loaded = take;
            rider.readyAt = now + 24;
            sound(level, player.position(), SoundEvents.CROSSBOW_LOADING_END.value(), 1f);
            say(player, "Reloading...");
            return;
        }
        if (gun.clip > 0) {
            rider.loaded--;
        }
        rider.readyAt = now + gun.delay;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(40));
        Husk hit = null;
        double best = 40;
        for (Husk husk : husks) {
            var at = husk.bot.body.getBoundingBox().inflate(0.35).clip(eye, end);
            if (at.isPresent() && eye.distanceTo(at.get()) < best) {
                best = eye.distanceTo(at.get());
                hit = husk;
            }
        }
        for (double d = 1.5; d < best; d += 1.2) {
            Vec3 at = eye.add(player.getLookAngle().scale(d));
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y - 0.15, at.z, 1, 0, 0, 0, 0);
        }
        sound(level, player.position(), SoundEvents.FIREWORK_ROCKET_BLAST,
                gun == Gun.MINIGUN ? 1.6f : gun == Gun.RIFLE ? 0.5f : 0.8f);
        if (hit != null) {
            Vec3 at = hit.bot.pos().add(0, 1, 0);
            level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 4, 0.2, 0.2, 0.2, 0.1);
            sound(level, at, SoundEvents.HUSK_HURT, 1f);
            hit.health -= gun.damage;
            if (hit.health <= 0) {
                level.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 15, 0.3, 0.5, 0.3, 0.02);
                removeBot(hit.bot);
                husks.remove(hit);
                money += 6;
                SaveData.of(player.getUUID()).lineKills++;
            }
        }
    }

    // ---- running ----

    @Override
    protected void update(ServerLevel level) {
        if (restartAt > 0) {
            if (now >= restartAt) {
                restartAt = 0;
                newRun(level);
                for (ServerPlayer player : online()) {
                    riders.put(player.getUUID(), new Rider());
                    arm(player);
                    sendToStart(player, level);
                }
            }
            return;
        }
        if (now >= phaseEnds) {
            night = !night;
            phaseEnds = now + (night ? NIGHT : DAY);
            sky(new Builder(level, center), night);
            for (ServerPlayer player : online()) {
                if (night) {
                    player.removeEffect(MobEffects.NIGHT_VISION);
                } else {
                    daylight(player);
                }
            }
            nextHuskAt = now + 100;
            if (night) {
                tell("§cNight falls. The husks are coming.");
                sound(level, spot(0, 3, 0), SoundEvents.AMBIENT_CAVE.value(), 0.7f);
            } else {
                for (Husk husk : husks) {
                    Vec3 at = husk.bot.pos().add(0, 1, 0);
                    level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 20, 0.3, 0.6, 0.3, 0.02);
                    removeBot(husk.bot);
                }
                husks.clear();
                tell("§eSunrise. The husks burn away.");
            }
        }
        if (night && now >= nextHuskAt && husks.size() < Math.min(6, 2 + (int) (distance / 1500))) {
            nextHuskAt = now + 120;
            husk(level, spot(RANDOM.nextBoolean() ? 8 : -8, 0, RANDOM.nextInt(24) - 10));
        }
        boolean moving = !stopped && fuel > 0;
        if (moving) {
            fuel = online().stream().anyMatch(Eternal::in) ? 100 : Math.max(0, fuel - 0.05);
            distance += 0.5 + engine * 0.2;
            for (Iterator<Scenery> it = scenery.iterator(); it.hasNext();) {
                Scenery s = it.next();
                s.z += 0.45 + engine * 0.18;
                if (s.z > LONG - 1) {
                    remove(s.entity);
                    it.remove();
                } else {
                    s.entity.setPos(s.entity.getX(), s.entity.getY(), center.getZ() + 0.5 + s.z);
                }
            }
            while (scenery.size() < 24) {
                scatter(level, -LONG + 1 + RANDOM.nextDouble() * 2);
            }
            if (now % 4 == 0) {
                Vec3 stack = spot(-1, 7, -13);
                level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, stack.x, stack.y, stack.z, 0, 0, 0.6, 2, 0.1);
            }
            if (now % 16 == 0) {
                sound(level, spot(0, 1, -10), SoundEvents.MINECART_RIDING, 0.6f);
            }
            if (distance >= nextStop) {
                nextStop += STOP_EVERY;
                if (distance >= GOAL) {
                    finish(true);
                    return;
                }
                town(level);
            }
        } else if (!stopped && now % 60 == 0) {
            tell("The train is out of steam! Feed the firebox.");
            if (coal == 0) {
                // A stalled train with nothing to burn is the end of the line, unless a town turns up.
                town(level);
                coal = 1;
            }
        }
        List<ServerPlayer> here = online().stream().filter(p -> !p.isSpectator()).toList();
        for (ServerPlayer player : here) {
            Rider rider = riders.get(player.getUUID());
            if (rider == null) {
                continue;
            }
            // The box has no real sun, so daylight is lent to the riders' eyes.
            if (!night && now % 100 == 0) {
                daylight(player);
            }
            if (gun == Gun.MINIGUN && now <= rider.firingUntil) {
                fire(player, rider);
            }
            // Wounds close slowly if you can stay out of reach.
            if (now % 20 == 0) {
                rider.health = Math.min(100, rider.health + 1.5f);
            }
        }
        for (Husk husk : husks) {
            ServerPlayer prey = null;
            for (ServerPlayer player : here) {
                if (prey == null || player.distanceToSqr(husk.bot.pos()) < prey.distanceToSqr(husk.bot.pos())) {
                    prey = player;
                }
            }
            if (prey == null) {
                continue;
            }
            Vec3 goal = prey.position();
            Vec3 me = husk.bot.pos();
            // From the sand they head for a step first, then climb aboard.
            if (me.y < center.getY() + 1.9 && goal.y > center.getY() + 1.9) {
                double step = center.getZ() + 0.5 + (me.z < center.getZ() - 2 ? -5 : me.z < center.getZ() + 5 ? 0 : 10);
                double side = me.x > center.getX() + 0.5 ? 1 : -1;
                double middle = center.getX() + 0.5;
                // Round to the foot of the nearest stair, then straight up it.
                goal = Math.abs(me.z - step) < 0.4 ? new Vec3(middle + side * 2, goal.y, step)
                        : new Vec3(middle + side * 7, me.y, step);
            }
            // A wall between them stops a swipe.
            boolean close = me.distanceTo(prey.position()) < 1.6 && level.clip(new ClipContext(me.add(0, 1.2, 0),
                    prey.position().add(0, 1.2, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    husk.bot.body)).getType() == HitResult.Type.MISS;
            walk(level, husk.bot, close ? null : goal, 0.095 + distance / 200000);
            face(husk.bot, prey.position());
            if (close && now >= husk.readyAt) {
                husk.readyAt = now + 40;
                husk.bot.body.swing(InteractionHand.MAIN_HAND, true);
                hurt(level, prey, 7);
                if (restartAt > 0) {
                    return;
                }
            }
        }
        if (now % 5 == 0) {
            for (ServerPlayer player : here) {
                Rider rider = riders.get(player.getUUID());
                if (rider != null) {
                    say(player, String.format("%s  %.1f/%d km   Fuel %d%%   Coal %d   HP %d   Ammo %s   $%d",
                            night ? "Night" : "Day", distance / 1000, GOAL / 1000, (int) fuel, coal,
                            (int) rider.health, gun.clip == 0 ? "∞" : rider.loaded + "+" + rider.ammo, money));
                }
            }
        }
    }

    private void hurt(ServerLevel level, ServerPlayer player, float amount) {
        if (Eternal.in(player)) {
            return;
        }
        Rider rider = riders.get(player.getUUID());
        if (rider == null) {
            return;
        }
        rider.health -= amount;
        sound(level, player.position(), SoundEvents.PLAYER_HURT, 1f);
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(player));
        if (rider.health <= 0) {
            finish(false);
        }
    }

    private void finish(boolean won) {
        for (ServerPlayer player : online()) {
            SaveData.PlayerData data = SaveData.of(player.getUUID());
            data.lineBest = Math.max(data.lineBest, (int) distance);
            if (won) {
                data.lineWins++;
            }
            title(player, won ? "§aEND OF THE LINE" : "§cTHE LINE IS LOST",
                    String.format("%.1f km   Best %.1f km", distance / 1000, data.lineBest / 1000.0));
        }
        SaveData.save();
        restartAt = now + 120;
    }
}
