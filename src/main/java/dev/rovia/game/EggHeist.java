package dev.rovia.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Egg Heist: buy eggs, earn coins from your nest and raid other nests. A stolen egg only
 * changes owner when it reaches the thief's nest, so quitting mid-raid can't lose or copy it.
 */
public final class EggHeist {
    private static final int SHIELD_TICKS = 600;
    private static final int SHIELD_COOLDOWN = 1200;
    private static final int RESTOCK_TICKS = 600;

    /** An egg standing in the world. */
    private static final class Egg {
        final List<Entity> parts = new ArrayList<>();
        Interaction box;
        EggType type;

        Egg(ServerLevel level, Vec3 pos, EggType type, String label) {
            this.type = type;
            parts.add(Props.block(level, pos, type.shell, 0f, 0.6f, 0.2f, 0.6f));
            parts.add(Props.block(level, pos, type.shell, 0.2f, 0.8f, 0.5f, 0.8f));
            parts.add(Props.block(level, pos, type.shell, 0.7f, 0.55f, 0.3f, 0.55f));
            box = Props.clickBox(level, pos, 0.9f, 1.1f);
            box.setCustomName(Component.literal(label));
            box.setCustomNameVisible(true);
        }

        void move(Vec3 pos) {
            parts.forEach(part -> part.setPos(pos));
            box.setPos(pos.add(0, 1.2, 0));
        }

        void remove() {
            parts.forEach(Entity::discard);
            box.discard();
        }
    }

    private static final class Raid {
        int fromPlot;
        int pad;
        Egg egg;
        /** Chases thieves who rob a sentry nest. */
        Entity sentry;
        Vec3 sentryPos;
        /** The sentry takes a moment to wake, giving the thief a head start. */
        long sentryWakes;
    }

    private static final Map<UUID, Integer> PLAYING = new HashMap<>();
    private static final Map<UUID, Raid> RAIDS = new HashMap<>();
    private static final Map<UUID, Long> SHIELD_FROM = new HashMap<>();
    private static final Map<UUID, Long> LAST_CLICK = new HashMap<>();
    private static final Egg[][] NESTS = new Egg[HeistMap.PLOTS][HeistMap.PADS];
    private static final Egg[] MARKET = new Egg[3];
    private static final int[][] SENTRY_EGGS = new int[HeistMap.PLOTS - HeistMap.PLAYER_PLOTS][HeistMap.PADS];
    private static final Random RANDOM = new Random();
    private static long now;
    private static long restockAt;

    public static boolean isPlaying(Entity entity) {
        return PLAYING.containsKey(entity.getUUID());
    }

    static void join(ServerPlayer player, ServerLevel level) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        if (!PLAYING.containsKey(player.getUUID())) {
            int plot = freePlot(data.plot);
            if (plot < 0) {
                player.sendSystemMessage(Component.literal("All four nests are taken. Try again later."));
                SaveData.real(player.getUUID()).game = null;
                return;
            }
            data.plot = plot;
            PLAYING.put(player.getUUID(), plot);
        }
        sendHome(player, level);
        player.sendSystemMessage(Component.literal("Egg Heist! Click a market egg to buy it. Click another nest's egg"
                + " to steal it, then run home. Punch thieves. Stand on the lantern to shield your nest."
                + " Sneak-click your own egg to sell it."));
    }

    static void sendHome(ServerPlayer player, ServerLevel level) {
        Integer plot = PLAYING.get(player.getUUID());
        if (plot != null) {
            BlockPos home = HeistMap.plot(plot);
            Games.teleport(player, level, home.getX() + 0.5, home.getY() + 1, home.getZ() + 0.5);
        }
    }

    private static int freePlot(int preferred) {
        if (preferred >= 0 && !PLAYING.containsValue(preferred)) {
            return preferred;
        }
        for (int plot = 0; plot < HeistMap.PLAYER_PLOTS; plot++) {
            if (!PLAYING.containsValue(plot)) {
                return plot;
            }
        }
        return -1;
    }

    static void leave(ServerPlayer player) {
        cancelRaid(player.getUUID());
        Integer plot = PLAYING.remove(player.getUUID());
        if (plot == null) {
            return;
        }
        // Nobody can keep raiding a nest whose owner has gone.
        for (UUID thief : List.copyOf(RAIDS.keySet())) {
            if (RAIDS.get(thief).fromPlot == plot) {
                cancelRaid(thief);
            }
        }
        for (int pad = 0; pad < HeistMap.PADS; pad++) {
            setEgg(null, plot, pad, null);
        }
        SHIELD_FROM.remove(player.getUUID());
    }

    static void clear() {
        PLAYING.clear();
        RAIDS.clear();
        SHIELD_FROM.clear();
        LAST_CLICK.clear();
        for (Egg[] nest : NESTS) {
            java.util.Arrays.fill(nest, null);
        }
        java.util.Arrays.fill(MARKET, null);
        for (int[] eggs : SENTRY_EGGS) {
            java.util.Arrays.fill(eggs, 0);
        }
        restockAt = 0;
    }

    private static UUID ownerOf(int plot) {
        for (Map.Entry<UUID, Integer> entry : PLAYING.entrySet()) {
            if (entry.getValue() == plot) {
                return entry.getKey();
            }
        }
        return null;
    }

    /** The saved egg numbers of a nest, or null if nobody owns it. */
    private static int[] stock(int plot) {
        if (plot >= HeistMap.PLAYER_PLOTS) {
            return SENTRY_EGGS[plot - HeistMap.PLAYER_PLOTS];
        }
        UUID owner = ownerOf(plot);
        return owner == null ? null : SaveData.of(owner).eggs;
    }

    private static boolean shielded(int plot) {
        UUID owner = ownerOf(plot);
        Long from = owner == null ? null : SHIELD_FROM.get(owner);
        // An eternal nest is never unguarded.
        return owner != null && SaveData.boosted(owner) || from != null && now - from < SHIELD_TICKS;
    }

    private static void setEgg(ServerLevel level, int plot, int pad, EggType type) {
        Egg egg = NESTS[plot][pad];
        if (egg != null && egg.type != type) {
            egg.remove();
            NESTS[plot][pad] = null;
        }
        if (type != null && NESTS[plot][pad] == null) {
            Vec3 pos = Vec3.atBottomCenterOf(HeistMap.pad(plot, pad));
            NESTS[plot][pad] = new Egg(level, pos, type, type.title + " +" + type.income + "/s");
        }
    }

    /** Makes the eggs standing in the world match who owns what. */
    private static void refresh(ServerLevel level) {
        for (int plot = 0; plot < HeistMap.PLOTS; plot++) {
            int[] stock = stock(plot);
            for (int pad = 0; pad < HeistMap.PADS; pad++) {
                boolean taken = false;
                for (Raid raid : RAIDS.values()) {
                    taken |= raid.fromPlot == plot && raid.pad == pad;
                }
                int egg = stock == null || taken ? 0 : stock[pad];
                setEgg(level, plot, pad, egg == 0 ? null : EggType.values()[egg - 1]);
            }
        }
        for (int stall = 0; stall < MARKET.length; stall++) {
            if (MARKET[stall] == null) {
                stockStall(level, stall);
            }
        }
    }

    private static void stockStall(ServerLevel level, int stall) {
        if (MARKET[stall] != null) {
            MARKET[stall].remove();
        }
        // The first stall always sells something a new player can afford.
        EggType type = stall == 0 ? EggType.PEBBLE : EggType.roll(RANDOM.nextDouble());
        MARKET[stall] = new Egg(level, Vec3.atBottomCenterOf(HeistMap.pedestal(stall)), type,
                type.title + ": " + type.cost + " coins, +" + type.income + "/s");
    }

    private static void restock(ServerLevel level) {
        for (int[] eggs : SENTRY_EGGS) {
            for (int pad = 0; pad < eggs.length; pad++) {
                if (eggs[pad] == 0 && RANDOM.nextInt(2) == 0) {
                    eggs[pad] = EggType.roll(RANDOM.nextDouble()).ordinal() + 1;
                }
            }
        }
        for (int stall = 1; stall < MARKET.length; stall++) {
            stockStall(level, stall);
        }
    }

    /** Handles a click on an egg. */
    public static boolean click(ServerPlayer player, Entity clicked, boolean sneaking) {
        Integer home = PLAYING.get(player.getUUID());
        if (home == null || player.distanceTo(clicked) > 6) {
            return false;
        }
        if (now - LAST_CLICK.getOrDefault(player.getUUID(), -10L) < 5 || RAIDS.containsKey(player.getUUID())) {
            return true;
        }
        LAST_CLICK.put(player.getUUID(), now);
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        ServerLevel level = (ServerLevel) player.level();

        for (int stall = 0; stall < MARKET.length; stall++) {
            if (MARKET[stall] != null && MARKET[stall].box == clicked) {
                buy(player, level, data, stall);
                return true;
            }
        }
        for (int plot = 0; plot < HeistMap.PLOTS; plot++) {
            for (int pad = 0; pad < HeistMap.PADS; pad++) {
                Egg egg = NESTS[plot][pad];
                if (egg == null || egg.box != clicked) {
                    continue;
                }
                if (plot == home) {
                    if (sneaking) {
                        data.coins += egg.type.cost / 2;
                        data.eggs[pad] = 0;
                        say(player, "Sold for " + egg.type.cost / 2 + " coins");
                        refresh(level);
                        SaveData.save();
                    } else {
                        say(player, "Sneak-click to sell for " + egg.type.cost / 2);
                    }
                } else if (shielded(plot)) {
                    say(player, "That nest is shielded");
                } else {
                    startRaid(player, level, plot, pad, egg.type);
                }
                return true;
            }
        }
        return false;
    }

    private static int freePad(int[] eggs) {
        for (int pad = 0; pad < eggs.length; pad++) {
            if (eggs[pad] == 0) {
                return pad;
            }
        }
        return -1;
    }

    private static void buy(ServerPlayer player, ServerLevel level, SaveData.PlayerData data, int stall) {
        EggType type = MARKET[stall].type;
        int pad = freePad(data.eggs);
        if (pad < 0) {
            say(player, "Your nest is full");
        } else if (data.coins < type.cost) {
            say(player, "You need " + (type.cost - data.coins) + " more coins");
        } else {
            data.coins -= type.cost;
            data.eggs[pad] = type.ordinal() + 1;
            stockStall(level, stall);
            refresh(level);
            SaveData.save();
            chime(player);
        }
    }

    private static void startRaid(ServerPlayer player, ServerLevel level, int plot, int pad, EggType type) {
        Raid raid = new Raid();
        raid.fromPlot = plot;
        raid.pad = pad;
        raid.egg = new Egg(level, player.position().add(0, 2.1, 0), type, "Stolen " + type.title);
        if (plot >= HeistMap.PLAYER_PLOTS) {
            raid.sentryPos = Vec3.atBottomCenterOf(HeistMap.plot(plot).above(3));
            raid.sentryWakes = now + 30;
            raid.sentry = Props.block(level, raid.sentryPos, Blocks.REDSTONE_LAMP, 0f, 0.8f, 0.8f, 0.8f);
        }
        RAIDS.put(player.getUUID(), raid);
        refresh(level);
        UUID owner = ownerOf(plot);
        ServerPlayer victim = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
        if (victim != null) {
            victim.sendSystemMessage(Component.literal(player.getScoreboardName() + " is stealing your "
                    + type.title + "! Punch them!"));
        }
    }

    private static void cancelRaid(UUID thief) {
        Raid raid = RAIDS.remove(thief);
        if (raid != null) {
            raid.egg.remove();
            if (raid.sentry != null) {
                raid.sentry.discard();
            }
        }
    }

    /** A punch in Egg Heist never hurts; it only makes a thief drop the egg. */
    public static boolean punch(ServerPlayer player, Entity target) {
        if (!isPlaying(player)) {
            return false;
        }
        if (target instanceof ServerPlayer thief && RAIDS.containsKey(thief.getUUID())
                && player.distanceTo(thief) < 5) {
            cancelRaid(thief.getUUID());
            thief.setDeltaMovement(player.getLookAngle().multiply(1, 0, 1).normalize().scale(1.2).add(0, 0.4, 0));
            thief.hurtMarked = true;
            say(thief, "You dropped the egg!");
            say(player, "Egg saved");
        }
        return true;
    }

    private static void tickRaids(MinecraftServer server) {
        for (UUID id : List.copyOf(RAIDS.keySet())) {
            Raid raid = RAIDS.get(id);
            ServerPlayer thief = server.getPlayerList().getPlayer(id);
            if (thief == null || !thief.isAlive()) {
                cancelRaid(id);
                continue;
            }
            raid.egg.move(thief.position().add(0, 2.1, 0));
            if (raid.sentry != null && now >= raid.sentryWakes) {
                Vec3 to = thief.position().add(0, 0.6, 0).subtract(raid.sentryPos);
                if (to.length() < 1.2) {
                    cancelRaid(id);
                    say(thief, "The sentry took the egg back!");
                    continue;
                }
                raid.sentryPos = raid.sentryPos.add(to.normalize().scale(0.2));
                raid.sentry.setPos(raid.sentryPos);
            }
            int home = PLAYING.get(id);
            if (HeistMap.inPlot(home, thief.getX(), thief.getY(), thief.getZ())) {
                deliver(thief, raid);
            }
        }
    }

    private static void deliver(ServerPlayer thief, Raid raid) {
        int[] mine = SaveData.of(thief.getUUID()).eggs;
        int[] theirs = stock(raid.fromPlot);
        int pad = freePad(mine);
        if (pad < 0) {
            say(thief, "Your nest is full: sell an egg first");
            return;
        }
        if (theirs != null && theirs[raid.pad] != 0) {
            mine[pad] = theirs[raid.pad];
            theirs[raid.pad] = 0;
            say(thief, "Heist complete!");
            chime(thief);
            SaveData.save();
        }
        cancelRaid(thief.getUUID());
    }

    static void tick(MinecraftServer server) {
        now++;
        if (PLAYING.isEmpty()) {
            return;
        }
        ServerLevel level = server.overworld();
        // Wait for the map to be loaded before putting eggs on it.
        if (!level.isPositionEntityTicking(Games.HEIST_CENTER)) {
            return;
        }
        if (now >= restockAt) {
            restockAt = now + RESTOCK_TICKS;
            restock(level);
        }
        tickRaids(server);
        if (now % 5 == 0) {
            refresh(level);
        }
        for (Map.Entry<UUID, Integer> entry : PLAYING.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                tickPlayer(player, entry.getValue());
            }
        }
    }

    private static void tickPlayer(ServerPlayer player, int plot) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        Long from = SHIELD_FROM.get(player.getUUID());
        boolean ready = from == null || now - from >= SHIELD_COOLDOWN;
        if (ready && player.getOnPos().equals(HeistMap.shieldButton(plot))) {
            SHIELD_FROM.put(player.getUUID(), now);
            from = now;
            ready = false;
            chime(player);
        }
        if (now % 10 == 0 && shielded(plot)) {
            // A ring of light shows where the shield stands.
            BlockPos c = HeistMap.plot(plot);
            for (int i = -7; i <= 7; i += 2) {
                for (int[] side : new int[][] {{i, -7}, {i, 7}, {-7, i}, {7, i}}) {
                    ((ServerLevel) player.level()).sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                            c.getX() + 0.5 + side[0], c.getY() + 1.4, c.getZ() + 0.5 + side[1], 1, 0, 0.4, 0, 0);
                }
            }
        }
        if (now % 20 != 0) {
            return;
        }
        long income = 0;
        int used = 0;
        for (int egg : data.eggs) {
            if (egg != 0) {
                income += EggType.values()[egg - 1].income;
                used++;
            }
        }
        data.coins += income;
        String shield = ready ? "ready" : now - from < SHIELD_TICKS
                ? "up " + (SHIELD_TICKS - (now - from)) / 20 + "s"
                : "recharging " + (SHIELD_COOLDOWN - (now - from)) / 20 + "s";
        say(player, "Coins " + data.coins + "  +" + income + "/s  Nest " + used + "/6  Shield " + shield);
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
    }

    private static void chime(ServerPlayer player) {
        ((ServerLevel) player.level()).sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                player.getX(), player.getY() + 1.2, player.getZ(), 20, 0.6, 0.6, 0.6, 0);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.4f);
    }

    private EggHeist() {}
}
