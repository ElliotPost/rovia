package dev.rovia.game;

import java.util.ArrayList;
import java.util.HashMap;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * A prison with a daily timetable. Prisoners gather what they need and cut their way out;
 * guards watch for anyone where they shouldn't be.
 */
final class IronbarYard extends MiniGame {
    private static final int BLOCK_TIME = 500;
    private static final String[] TIMETABLE = {"Breakfast", "Yard time", "Work shift", "Lights out"};
    private static final String[] PRISONERS = {"Dutch", "Marlow", "Pim", "Ruiz", "Gage", "Hollis"};
    private static final String[] GUARDS = {"Officer Bram", "Officer Lise", "Officer Kato"};
    /** Where prisoners gather in each part of the day: x and z of the middle of the room. */
    private static final int[][] GATHER = {{14, -12}, {0, 14}, {14, 4}, {-16, -12}};
    private static final int[][] PATROL = {{0, 2}, {-16, -4}, {14, -4}, {0, 20}, {-20, 18}, {18, 16}, {0, -12}};

    private static final class Inmate {
        UUID player;
        Bot bot;
        String name;
        boolean guard;
        boolean keycard;
        boolean cutters;
        /** Ticks for which a guard will arrest them on sight. */
        int wanted;
        int patrol;
        boolean breaking;
        long busyUntil;
    }

    private final List<Inmate> inmates = new ArrayList<>();
    private Interaction locker;
    private Interaction weakFence;
    private Interaction asPrisoner;
    private Interaction asGuard;
    private Interaction shop;
    private int period;
    private long periodEnds;
    private long fenceMendsAt;
    private int escapesAllowed;
    private final Map<UUID, Integer> arrests = new HashMap<>();

    IronbarYard() {
        super("ironbar", "Ironbar Yard", new BlockPos(4200, 160, 1400));
    }

    // ---- map ----

    private static void room(Builder b, int x1, int z1, int x2, int z2, Block walls, Block floor) {
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                b.set(x, 0, z, floor);
                if (x == x1 || x == x2 || z == z1 || z == z2) {
                    b.fill(x, 1, z, x, 4, z, walls);
                }
            }
        }
    }

    @Override
    protected void build(ServerLevel level) {
        Builder b = new Builder(level, center);
        for (int x = -34; x <= 34; x++) {
            for (int z = -30; z <= 34; z++) {
                boolean wall = Math.abs(x) == 28 && z >= -24 && z <= 28 || (z == -24 || z == 28) && Math.abs(x) <= 28;
                boolean outside = Math.abs(x) > 28 || z < -24 || z > 28;
                b.set(x, -1, z, Blocks.STONE);
                b.set(x, 0, z, outside ? Blocks.COARSE_DIRT : Blocks.SMOOTH_STONE);
                for (int y = 1; y <= 8; y++) {
                    boolean edge = Math.abs(x) == 34 || z == -30 || z == 34;
                    b.set(x, y, z, edge ? Blocks.BARRIER
                            : wall ? (y <= 4 ? Blocks.STONE_BRICKS : y == 5 ? Blocks.IRON_BARS : Blocks.AIR)
                            : Blocks.AIR);
                }
                if (wall) {
                    b.set(x, 6, z, Blocks.BARRIER);
                    b.set(x, 7, z, Blocks.BARRIER);
                }
            }
        }
        // Cell block, west. Four cells along its back wall.
        room(b, -25, -21, -7, -7, Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE);
        for (int i = 0; i < 4; i++) {
            int x = -23 + i * 4;
            b.fill(x - 1, 1, -20, x - 1, 3, -17, Blocks.IRON_BARS);
            b.fill(x + 2, 1, -20, x + 2, 3, -17, Blocks.IRON_BARS);
            b.fill(x - 1, 1, -17, x + 2, 3, -17, Blocks.IRON_BARS);
            b.fill(x, 1, -17, x + 1, 2, -17, Blocks.AIR);
            b.set(x, 1, -20, Blocks.LIGHT_GRAY_WOOL);
            b.set(x + 1, 1, -20, Blocks.WHITE_WOOL);
        }
        b.fill(-17, 1, -7, -15, 3, -7, Blocks.AIR);
        // Canteen, east.
        room(b, 7, -21, 23, -7, Blocks.BRICKS, Blocks.SPRUCE_PLANKS);
        for (int x = 10; x <= 20; x += 5) {
            b.fill(x, 1, -17, x + 1, 1, -15, Blocks.SPRUCE_SLAB);
        }
        b.fill(9, 1, -20, 21, 1, -20, Blocks.SMOKER);
        b.fill(13, 1, -7, 15, 3, -7, Blocks.AIR);
        // Workshop, middle east.
        room(b, 8, -1, 22, 9, Blocks.COBBLESTONE, Blocks.STONE);
        for (int x = 10; x <= 20; x += 3) {
            b.set(x, 1, 7, Blocks.CRAFTING_TABLE);
            b.set(x, 1, 1, Blocks.ANVIL);
        }
        b.fill(8, 1, 3, 8, 3, 5, Blocks.AIR);
        // Guard room, middle west: iron walls, and the locker the cutters are kept in.
        room(b, -23, -1, -9, 9, Blocks.IRON_BLOCK, Blocks.POLISHED_DEEPSLATE);
        b.fill(-9, 1, 3, -9, 3, 5, Blocks.AIR);
        b.fill(-22, 1, 0, -22, 2, 2, Blocks.BARREL);
        b.set(-14, 1, 1, Blocks.LECTERN);
        // The yard, fenced, with one stretch that has rusted through.
        for (int x = -24; x <= 24; x++) {
            b.fill(x, 1, 24, x, 3, 24, Blocks.IRON_BARS);
        }
        for (int x = -24; x <= 24; x += 48) {
            b.fill(x, 1, 12, x, 3, 24, Blocks.IRON_BARS);
        }
        for (int x = -3; x <= 3; x++) {
            b.set(x, 0, 14, Blocks.COARSE_DIRT);
        }
        b.fill(14, 1, 18, 18, 1, 18, Blocks.DARK_OAK_SLAB);
        b.set(-14, 1, 18, Blocks.IRON_BLOCK);
        b.set(-14, 2, 18, Blocks.IRON_BARS);
        // The gate out through the wall behind the yard.
        b.fill(-2, 1, 28, 2, 4, 28, Blocks.AIR);
        for (int x : new int[] {-28, 28}) {
            for (int z : new int[] {-24, 28}) {
                b.fill(x - 1, 1, z - 1, x + 1, 7, z + 1, Blocks.STONE_BRICKS);
                b.set(x, 8, z, Blocks.SEA_LANTERN);
            }
        }
        for (int[] lamp : new int[][] {{-16, -12}, {15, -12}, {15, 4}, {-16, 4}}) {
            b.set(lamp[0], 5, lamp[1], Blocks.SEA_LANTERN);
        }
    }

    private void fence(ServerLevel level, boolean cut) {
        for (int x = -1; x <= 1; x++) {
            for (int y = 1; y <= 3; y++) {
                level.setBlock(center.offset(x, y, 24), (cut && x == 0 ? Blocks.AIR : Blocks.IRON_BARS)
                        .defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    // ---- players ----

    @Override
    protected void welcome(ServerPlayer player, ServerLevel level) {
        if (asPrisoner == null) {
            asPrisoner = button(level, spot(-2.5, 1, -2), 1.2f, 2f, "§6Be a PRISONER");
            block(level, spot(-2.5, 1, -2), Blocks.ORANGE_WOOL, 0f, 0.7f, 1.6f, 0.4f);
            asGuard = button(level, spot(2.5, 1, -2), 1.2f, 2f, "§9Be a GUARD");
            block(level, spot(2.5, 1, -2), Blocks.BLUE_WOOL, 0f, 0.7f, 1.6f, 0.4f);
            locker = button(level, spot(-21, 1, 1), 1f, 2f, "Tool locker");
            weakFence = button(level, spot(0, 1, 23.3), 1f, 2f, "Rusted bars");
            shop = button(level, spot(10, 1, 4), 0.9f, 1.4f, "Workbench: trade");
            block(level, spot(10, 1, 4), Blocks.SMITHING_TABLE, 0f, 0.9f, 0.9f, 0.9f);
            fence(level, false);
            period = 0;
            periodEnds = now + BLOCK_TIME;
            escapesAllowed = 3;
            for (int i = 0; i < PRISONERS.length; i++) {
                Inmate inmate = new Inmate();
                inmate.name = PRISONERS[i];
                inmate.bot = spawnBot(level, "§6" + inmate.name, spot(-21 + i * 2.5, 1, -12));
                inmates.add(inmate);
            }
            for (int i = 0; i < GUARDS.length; i++) {
                Inmate inmate = new Inmate();
                inmate.name = GUARDS[i];
                inmate.guard = true;
                inmate.patrol = i * 2;
                inmate.bot = spawnBot(level, "§9" + inmate.name, spot(PATROL[i * 2][0], 1, PATROL[i * 2][1]));
                inmates.add(inmate);
            }
        }
        Inmate me = new Inmate();
        me.player = player.getUUID();
        me.name = player.getScoreboardName();
        me.keycard = me.cutters = Eternal.in(player);
        inmates.add(me);
        sendToStart(player, level);
        chat(player, "Ironbar Yard. Prisoners: pickpocket a keycard from behind a guard, take cutters from the locker"
                + " in the guard room, cut the rusted bars in the yard and run out of the gate. Guards: click a prisoner"
                + " who is breaking the rules to arrest them. Pick a side by clicking a sign here.");
    }

    @Override
    void sendToStart(ServerPlayer player, ServerLevel level) {
        send(player, level, spot(0, 1, 2), 180);
    }

    private Inmate inmate(Entity entity) {
        return inmates.stream().filter(i -> i.bot != null ? i.bot.body == entity
                : entity.getUUID().equals(i.player)).findFirst().orElse(null);
    }

    @Override
    protected void left(ServerPlayer player) {
        inmates.removeIf(i -> player.getUUID().equals(i.player));
    }

    @Override
    protected void reset() {
        inmates.clear();
        arrests.clear();
        asPrisoner = null;
    }

    private static int inside(Vec3 at, Vec3 centre, int x1, int z1, int x2, int z2) {
        double x = at.x - centre.x;
        double z = at.z - centre.z;
        return x > x1 && x < x2 && z > z1 && z < z2 ? 1 : 0;
    }

    /** Somewhere a prisoner has no business being. */
    private boolean restricted(Vec3 at) {
        Vec3 c = spot(0, 1, 0);
        boolean guardRoom = inside(at, c, -23, -1, -9, 9) == 1;
        boolean beyondFence = at.z - c.z > 24.3;
        boolean afterDark = period == 3 && inside(at, c, -25, -21, -7, -7) == 0;
        return guardRoom || beyondFence || afterDark;
    }

    private static boolean sneaksUp(Entity from, Inmate guard) {
        Vec3 facing = guard.bot.body.getLookAngle().multiply(1, 0, 1).normalize();
        return facing.dot(from.position().subtract(guard.bot.pos()).multiply(1, 0, 1).normalize()) < -0.2;
    }

    @Override
    protected boolean clicked(ServerPlayer player, Entity entity, boolean attack) {
        Inmate me = inmate(player);
        if (me == null) {
            return true;
        }
        ServerLevel level = (ServerLevel) player.level();
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        if (entity == asPrisoner || entity == asGuard) {
            me.guard = entity == asGuard;
            me.keycard = me.cutters = Eternal.in(player);
            me.wanted = 0;
            send(player, level, me.guard ? spot(-14, 1, 4) : spot(-16, 1, -12), me.guard ? -90 : 0);
            title(player, me.guard ? "§9GUARD" : "§6PRISONER", me.guard ? "Keep them in" : "Get out");
            return true;
        }
        Inmate other = inmate(entity);
        if (me.guard) {
            if (other != null && !other.guard) {
                if (other.wanted > 0 || restricted(entity.position())) {
                    arrest(level, other);
                    arrests.merge(player.getUUID(), 1, Integer::sum);
                    data.ironbarArrests++;
                    data.ironbarMoney += 20;
                    say(player, "Arrested " + other.name + "  +$20");
                } else {
                    data.ironbarMoney = Math.max(0, data.ironbarMoney - (Eternal.in(player) ? 0 : 10));
                    say(player, other.name + " wasn't doing anything wrong  -$10");
                }
            }
            return true;
        }
        if (entity == locker) {
            if (!me.keycard) {
                say(player, "Locked. It needs a guard's keycard.");
            } else if (!me.cutters) {
                me.cutters = true;
                sound(level, entity.position(), SoundEvents.BARREL_OPEN, 1f);
                say(player, "You took the wire cutters. Don't get caught with them.");
            }
        } else if (entity == weakFence) {
            if (!me.cutters) {
                say(player, "Rusted, but you need something to cut with.");
            } else {
                fence(level, true);
                fenceMendsAt = now + 300;
                me.wanted = 400;
                sound(level, entity.position(), SoundEvents.CHAIN_BREAK, 0.8f);
                tell("§cAlarm! The yard fence has been cut.");
            }
        } else if (entity == shop) {
            if (data.ironbarMoney >= 60 && !me.keycard) {
                data.ironbarMoney -= 60;
                me.keycard = true;
                say(player, "Bought a copied keycard for $60");
            } else {
                say(player, me.keycard ? "You already have a card" : "A copied keycard costs $60. You have $"
                        + data.ironbarMoney + ". Work shifts pay.");
            }
        } else if (other != null && other.guard) {
            if (attack) {
                me.wanted = 300;
                say(player, "§cYou hit a guard!");
            } else if (me.keycard) {
                say(player, "You already have a card");
            } else if (sneaksUp(player, other)) {
                me.keycard = true;
                sound(level, entity.position(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), 1.4f);
                say(player, "You lifted the keycard");
            } else {
                me.wanted = 300;
                say(player, "§cThey saw you!");
            }
        } else if (other != null && attack) {
            me.wanted = 200;
        }
        return true;
    }

    private void arrest(ServerLevel level, Inmate prisoner) {
        if (prisoner.player != null && SaveData.boosted(prisoner.player)) {
            return;
        }
        prisoner.wanted = 0;
        prisoner.cutters = false;
        prisoner.keycard = false;
        prisoner.breaking = false;
        Vec3 cell = spot(-22.5 + RANDOM.nextInt(4) * 4, 1, -19);
        sound(level, cell, SoundEvents.IRON_DOOR_CLOSE, 0.8f);
        if (prisoner.bot != null) {
            prisoner.bot.body.teleportTo(cell.x, cell.y, cell.z);
        } else {
            ServerPlayer player = server.getPlayerList().getPlayer(prisoner.player);
            if (player != null) {
                send(player, level, cell, 0);
                title(player, "§cARRESTED", "Your things were taken");
            }
        }
    }

    private void escaped(ServerLevel level, Inmate prisoner) {
        tell("§6" + prisoner.name + " got out!");
        if (prisoner.player != null) {
            ServerPlayer player = server.getPlayerList().getPlayer(prisoner.player);
            SaveData.PlayerData data = SaveData.of(prisoner.player);
            data.ironbarEscapes++;
            data.ironbarMoney += 150;
            title(player, "§aFREE!", "+$150   Escapes: " + data.ironbarEscapes);
            sendToStart(player, level);
            SaveData.save();
        } else {
            Vec3 cell = spot(-22.5 + RANDOM.nextInt(4) * 4, 1, -12);
            prisoner.bot.body.teleportTo(cell.x, cell.y, cell.z);
            // Too many getaways and the guards on duty have failed.
            if (--escapesAllowed <= 0) {
                for (Inmate i : inmates) {
                    if (i.player != null && i.guard) {
                        arrests.remove(i.player);
                        ServerPlayer player = server.getPlayerList().getPlayer(i.player);
                        if (player != null) {
                            title(player, "§cSHIFT FAILED", "Three prisoners escaped");
                        }
                    }
                }
                escapesAllowed = 3;
            }
        }
        prisoner.wanted = 0;
        prisoner.cutters = prisoner.keycard = prisoner.player != null && SaveData.boosted(prisoner.player);
        prisoner.breaking = false;
    }

    @Override
    protected void update(ServerLevel level) {
        if (now >= periodEnds) {
            period = (period + 1) % TIMETABLE.length;
            periodEnds = now + BLOCK_TIME;
            tell("It's " + TIMETABLE[period].toLowerCase() + ".");
            sound(level, spot(0, 3, 0), SoundEvents.NOTE_BLOCK_BELL.value(), 1f);
            // Every so often one of the others tries to make a run for it.
            if (period != 3 && RANDOM.nextBoolean()) {
                List<Inmate> calm = inmates.stream().filter(i -> i.bot != null && !i.guard).toList();
                calm.get(RANDOM.nextInt(calm.size())).breaking = true;
            }
        }
        if (fenceMendsAt > 0 && now >= fenceMendsAt) {
            fenceMendsAt = 0;
            fence(level, false);
        }
        for (Inmate inmate : inmates) {
            if (inmate.wanted > 0) {
                inmate.wanted--;
            }
            if (inmate.player != null) {
                playerTick(level, inmate);
            } else if (inmate.guard) {
                guard(level, inmate);
            } else {
                prisoner(level, inmate);
            }
        }
    }

    private void playerTick(ServerLevel level, Inmate me) {
        ServerPlayer player = server.getPlayerList().getPlayer(me.player);
        if (player == null || player.isSpectator()) {
            return;
        }
        Vec3 at = player.position();
        SaveData.PlayerData data = SaveData.of(me.player);
        if (!me.guard) {
            if (at.z - center.getZ() > 31) {
                escaped(level, me);
                return;
            }
            // Working the shift pays.
            if (period == 2 && now % 40 == 0 && inside(at, spot(0, 1, 0), 8, -1, 22, 9) == 1) {
                data.ironbarMoney += 5;
            }
        }
        if (now % 10 == 0) {
            say(player, TIMETABLE[period] + " " + (periodEnds - now) / 20 + "s   $" + data.ironbarMoney + "   "
                    + (me.guard ? "Arrests " + arrests.getOrDefault(me.player, 0) + "   Escapes left " + escapesAllowed
                    : (me.keycard ? "[Keycard] " : "") + (me.cutters ? "[Cutters] " : "")
                    + (me.wanted > 0 ? "§cWANTED" : restricted(at) ? "§eRestricted area" : "")));
        }
    }

    private void guard(ServerLevel level, Inmate guard) {
        Vec3 me = guard.bot.pos();
        Inmate suspect = null;
        for (Inmate i : inmates) {
            if (!i.guard) {
                Vec3 at = i.bot != null ? i.bot.pos() : server.getPlayerList().getPlayer(i.player) == null ? null
                        : server.getPlayerList().getPlayer(i.player).position();
                if (at != null && at.distanceTo(me) < 13 && (i.wanted > 0 || restricted(at) && i.player != null)
                        && !(i.player != null && SaveData.boosted(i.player))
                        && (suspect == null || at.distanceTo(me) < 8)) {
                    suspect = i;
                }
            }
        }
        if (suspect != null && now >= guard.busyUntil) {
            Vec3 at = suspect.bot != null ? suspect.bot.pos() : server.getPlayerList().getPlayer(suspect.player).position();
            walk(level, guard.bot, at, 0.2);
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, me.x, me.y + 2.2, me.z, now % 10 == 0 ? 1 : 0, 0, 0, 0, 0);
            if (at.distanceTo(me) < 1.8) {
                guard.bot.body.swing(InteractionHand.MAIN_HAND, true);
                arrest(level, suspect);
                guard.busyUntil = now + 60;
            }
            return;
        }
        int[] to = PATROL[guard.patrol % PATROL.length];
        Vec3 goal = spot(to[0], 1, to[1]);
        if (me.distanceTo(goal) < 2 || now % 400 == guard.patrol) {
            guard.patrol++;
        }
        walk(level, guard.bot, goal, 0.11);
    }

    private void prisoner(ServerLevel level, Inmate inmate) {
        int[] room = GATHER[period];
        int seat = inmates.indexOf(inmate);
        Vec3 goal = spot(room[0] + (seat % 3 - 1) * 2, 1, room[1] + (seat / 3 % 2) * 2 - 1);
        if (inmate.breaking) {
            inmate.wanted = Math.max(inmate.wanted, inmate.bot.pos().z - center.getZ() > 20 ? 2 : 0);
            goal = spot(0, 1, 32);
            if (inmate.bot.pos().distanceTo(spot(0, 1, 23)) < 1.6) {
                fence(level, true);
                fenceMendsAt = now + 100;
                inmate.wanted = 400;
                tell("§cAlarm! " + inmate.name + " is cutting the fence!");
            }
            if (inmate.bot.pos().z - center.getZ() > 31) {
                escaped(level, inmate);
                return;
            }
        }
        walk(level, inmate.bot, goal, inmate.breaking ? 0.17 : 0.1);
    }
}
