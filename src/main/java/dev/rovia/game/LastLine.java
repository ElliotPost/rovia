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
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * A train across the wasteland. The train stays put and the land goes by, so riding it is
 * smooth; every stop raises a ghost town beside the track to loot.
 */
final class LastLine extends MiniGame {
    private static final int LENGTH = 70;
    private static final int STOP_EVERY = 500;
    private static final int GOAL = 5000;
    private static final int CLIP = 6;

    private static final class Rider {
        float health = 100;
        int ammo = 36;
        int loaded = CLIP;
        long readyAt;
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

    LastLine() {
        super("lastline", "Last Line", new BlockPos(4600, 120, 1400));
    }

    @Override
    protected void build(ServerLevel level) {
        Builder b = new Builder(level, center);
        for (int x = -26; x <= 26; x++) {
            for (int z = -LENGTH / 2 - 8; z <= LENGTH / 2 + 8; z++) {
                boolean edge = Math.abs(x) == 26 || Math.abs(z) == LENGTH / 2 + 8;
                b.set(x, -2, z, Blocks.SANDSTONE);
                b.set(x, -1, z, Math.abs(x) <= 2 ? Blocks.GRAVEL : Blocks.SAND);
                if (Math.abs(x) == 1) {
                    b.set(x, 0, z, Blocks.IRON_BLOCK);
                } else if (x == 0) {
                    b.set(x, 0, z, Blocks.DARK_OAK_PLANKS);
                } else {
                    b.set(x, 0, z, Blocks.AIR);
                }
                for (int y = 1; y <= 10; y++) {
                    b.set(x, y, z, edge ? Blocks.BARRIER : Blocks.AIR);
                }
            }
        }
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

    // ---- players ----

    @Override
    protected void welcome(ServerPlayer player, ServerLevel level) {
        if (boiler == null) {
            newRun(level);
        }
        riders.put(player.getUUID(), new Rider());
        GameBook.arm(player, new ItemStack(Items.CROSSBOW), "Revolver (right click)");
        sendToStart(player, level);
        chat(player, "Last Line. Ride " + GOAL / 1000 + " km to safety. Click the firebox to feed it coal, or the train"
                + " stops. At each ghost town, loot the crates for coal, ammo and cash, then click the firebox to pull"
                + " out. Right click to shoot.");
    }

    @Override
    void sendToStart(ServerPlayer player, ServerLevel level) {
        send(player, level, spot(0, 2, 2), 180);
    }

    @Override
    protected void left(ServerPlayer player) {
        riders.remove(player.getUUID());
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
        coal = 4;
        money = 0;
        stopped = false;
        nextStop = STOP_EVERY;
        nextHuskAt = now + 200;
        for (int i = 0; i < 36; i++) {
            scatter(level, -LENGTH / 2.0 + i * LENGTH / 36.0);
        }
    }

    /** A rock, cactus, dead bush or telegraph pole out on the sand. */
    private void scatter(ServerLevel level, double z) {
        double x = (RANDOM.nextBoolean() ? 1 : -1) * (13 + RANDOM.nextDouble() * 11);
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
        for (int i = 0; i < 3 + (int) (distance / 800); i++) {
            husk(level, spot((RANDOM.nextBoolean() ? 1 : -1) * (13 + RANDOM.nextInt(8)), 0, RANDOM.nextInt(44) - 22));
        }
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
        husk.health = 3 + (int) (distance / 1500);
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
                        int cash = 10 + RANDOM.nextInt(20);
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
        if (rider == null || now < rider.readyAt) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (rider.loaded == 0) {
            int take = Math.min(CLIP, rider.ammo);
            if (take == 0) {
                say(player, "Out of ammo");
                return;
            }
            rider.ammo -= take;
            rider.loaded = take;
            rider.readyAt = now + 30;
            sound(level, player.position(), SoundEvents.CROSSBOW_LOADING_END.value(), 1f);
            say(player, "Reloading...");
            return;
        }
        rider.loaded--;
        rider.readyAt = now + 8;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(40));
        Husk hit = null;
        double best = 40;
        for (Husk husk : husks) {
            var at = husk.bot.body.getBoundingBox().inflate(0.25).clip(eye, end);
            if (at.isPresent() && eye.distanceTo(at.get()) < best) {
                best = eye.distanceTo(at.get());
                hit = husk;
            }
        }
        for (double d = 1.5; d < best; d += 0.9) {
            Vec3 at = eye.add(player.getLookAngle().scale(d));
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y - 0.15, at.z, 1, 0, 0, 0, 0);
        }
        sound(level, player.position(), SoundEvents.FIREWORK_ROCKET_BLAST, 0.7f);
        if (hit != null) {
            Vec3 at = hit.bot.pos().add(0, 1, 0);
            level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0.1);
            sound(level, at, SoundEvents.HUSK_HURT, 1f);
            if (--hit.health <= 0) {
                level.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 15, 0.3, 0.5, 0.3, 0.02);
                removeBot(hit.bot);
                husks.remove(hit);
                money += 3;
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
                    sendToStart(player, level);
                }
            }
            return;
        }
        boolean moving = !stopped && fuel > 0;
        if (moving) {
            fuel = Math.max(0, fuel - 0.06);
            distance += 0.5;
            for (Iterator<Scenery> it = scenery.iterator(); it.hasNext();) {
                Scenery s = it.next();
                s.z += 0.45;
                if (s.z > LENGTH / 2.0) {
                    remove(s.entity);
                    it.remove();
                } else {
                    s.entity.setPos(s.entity.getX(), s.entity.getY(), center.getZ() + 0.5 + s.z);
                }
            }
            while (scenery.size() < 36) {
                scatter(level, -LENGTH / 2.0 + RANDOM.nextDouble() * 2);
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
            } else if (now >= nextHuskAt && husks.size() < 3 + distance / 1200) {
                // Out on the open line they come running from the sides.
                nextHuskAt = now + Math.max(70, 200 - (long) distance / 30);
                husk(level, spot(RANDOM.nextBoolean() ? 8 : -8, 0, RANDOM.nextInt(24) - 10));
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
            boolean close = me.distanceTo(prey.position()) < 1.7;
            walk(level, husk.bot, close ? null : goal, 0.13 + distance / 100000);
            face(husk.bot, prey.position());
            if (close && now >= husk.readyAt) {
                husk.readyAt = now + 30;
                husk.bot.body.swing(InteractionHand.MAIN_HAND, true);
                hurt(level, prey, 12);
                if (restartAt > 0) {
                    return;
                }
            }
        }
        if (now % 5 == 0) {
            for (ServerPlayer player : here) {
                Rider rider = riders.get(player.getUUID());
                if (rider != null) {
                    say(player, String.format("%.1f/%d km   Fuel %d%%   Coal %d   HP %d   Ammo %d+%d   $%d",
                            distance / 1000, GOAL / 1000, (int) fuel, coal, (int) rider.health, rider.loaded,
                            rider.ammo, money));
                }
            }
        }
    }

    private void hurt(ServerLevel level, ServerPlayer player, float amount) {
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
