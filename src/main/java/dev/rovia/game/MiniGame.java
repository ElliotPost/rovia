package dev.rovia.game;

import dev.rovia.mixin.MannequinInvoker;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/**
 * What the newer games share: who is playing, computer characters that can find their way
 * around, props that are cleared away with the game, and the clicks a player makes.
 */
abstract class MiniGame {
    protected static final Random RANDOM = new Random();

    final String id;
    final String title;
    final BlockPos center;

    protected final Set<UUID> players = new LinkedHashSet<>();
    private final List<Entity> props = new ArrayList<>();
    protected final List<Bot> bots = new ArrayList<>();
    protected long now;
    protected MinecraftServer server;
    private boolean built;

    /** A computer character. */
    static final class Bot {
        final Mannequin body;
        private final List<Vec3> path = new ArrayList<>();
        private long plannedAt = -100;

        private Bot(Mannequin body) {
            this.body = body;
        }

        Vec3 pos() {
            return body.position();
        }
    }

    MiniGame(String id, String title, BlockPos center) {
        this.id = id;
        this.title = title;
        this.center = center;
    }

    // ---- what a game fills in ----

    /** Builds the map. Called when the first player arrives. */
    protected abstract void build(ServerLevel level);

    /** A player has arrived: put them somewhere and tell them the rules. */
    protected abstract void welcome(ServerPlayer player, ServerLevel level);

    /** Where a player who died or fell out is put back. */
    abstract void sendToStart(ServerPlayer player, ServerLevel level);

    protected abstract void update(ServerLevel level);

    /** Forget the running round. Props and bots are cleared separately. */
    protected void reset() {}

    /** A left or right click on one of the game's entities. */
    protected boolean clicked(ServerPlayer player, Entity entity, boolean attack) {
        return false;
    }

    /** A right click with the game's tool in hand, not aimed at an entity. */
    protected void used(ServerPlayer player) {}

    protected void left(ServerPlayer player) {}

    /** A left click on a block of the map. */
    protected void hit(ServerPlayer player, BlockPos pos) {}

    // ---- players ----

    final boolean isPlaying(Entity entity) {
        return players.contains(entity.getUUID());
    }

    final boolean isBot(Entity entity) {
        return bots.stream().anyMatch(b -> b.body == entity);
    }

    final void join(ServerPlayer player, ServerLevel level) {
        server = level.getServer();
        if (players.isEmpty()) {
            clearEntities();
            reset();
            built = false;
        }
        players.add(player.getUUID());
        // Anything spawned before its chunk has loaded is saved straight out again and comes
        // back as a copy the game knows nothing about, so the whole map is loaded first.
        hold(level, true);
        if (!built) {
            built = true;
            build(level);
        }
        GameBook.stow(player);
        welcome(player, level);
    }

    final void leave(ServerPlayer player) {
        if (!players.remove(player.getUUID())) {
            return;
        }
        GameBook.disarm(player);
        player.removeAllEffects();
        left(player);
        if (players.isEmpty()) {
            clear();
        }
    }

    final void clear() {
        players.clear();
        clearEntities();
        reset();
        if (built && server != null) {
            hold(server.overworld(), false);
        }
        built = false;
    }

    private void hold(ServerLevel level, boolean on) {
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                int cx = (center.getX() >> 4) + x;
                int cz = (center.getZ() >> 4) + z;
                level.setChunkForced(cx, cz, on);
                if (on) {
                    level.getChunk(cx, cz);
                }
            }
        }
    }

    final void tick(MinecraftServer server) {
        now++;
        this.server = server;
        if (players.isEmpty()) {
            return;
        }
        ServerLevel level = server.overworld();
        List<ServerPlayer> here = online();
        if (here.isEmpty() || !level.isPositionEntityTicking(here.get(0).blockPosition())) {
            return;
        }
        for (ServerPlayer player : here) {
            player.getFoodData().setFoodLevel(20);
            if (player.getY() < center.getY() - 14) {
                sendToStart(player, level);
            }
        }
        update(level);
    }

    final List<ServerPlayer> online() {
        List<ServerPlayer> list = new ArrayList<>();
        for (UUID uuid : players) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null && player.isAlive()) {
                list.add(player);
            }
        }
        return list;
    }

    // ---- telling players things ----

    static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
    }

    static void chat(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    final void tell(String text) {
        online().forEach(p -> chat(p, text));
    }

    static void title(ServerPlayer player, String big, String small) {
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(small)));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(big)));
    }

    static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, 1f, pitch);
    }

    // ---- places and things ----

    /** A spot relative to the map's centre; y = 1 stands on the floor. */
    final Vec3 spot(double x, double y, double z) {
        return new Vec3(center.getX() + 0.5 + x, center.getY() + y, center.getZ() + 0.5 + z);
    }

    final void send(ServerPlayer player, ServerLevel level, Vec3 to, float yaw) {
        player.teleportTo(level, to.x, to.y, to.z, Set.of(), yaw, 0f, false);
    }

    final <T extends Entity> T track(T entity) {
        props.add(entity);
        return entity;
    }

    final Entity block(ServerLevel level, Vec3 at, Block block, float up, float w, float h, float d) {
        return track(Props.block(level, at, block, up, w, h, d));
    }

    /** A box to click, with a name floating over it. */
    final Interaction button(ServerLevel level, Vec3 at, float width, float height, String name) {
        Interaction box = track(Props.clickBox(level, at, width, height));
        if (name != null) {
            box.setCustomName(Component.literal(name));
            box.setCustomNameVisible(true);
        }
        return box;
    }

    final void remove(Entity entity) {
        if (entity != null) {
            props.remove(entity);
            Props.discard(entity);
        }
    }

    // ---- computer characters ----

    final Bot spawnBot(ServerLevel level, String name, Vec3 at) {
        Mannequin body = EntityType.MANNEQUIN.create(level, EntitySpawnReason.TRIGGERED);
        ((MannequinInvoker) body).rovia$setHideDescription(true);
        body.setCustomName(Component.literal(name));
        body.setCustomNameVisible(true);
        body.setPos(at);
        Skins.wear(body, name);
        Props.adopt(level, body);
        Bot bot = new Bot(body);
        bots.add(bot);
        return bot;
    }

    final void removeBot(Bot bot) {
        bots.remove(bot);
        Props.discard(bot.body);
    }

    private void clearEntities() {
        props.forEach(Props::discard);
        props.clear();
        List.copyOf(bots).forEach(this::removeBot);
    }

    static void face(Bot bot, Vec3 to) {
        Vec3 d = to.subtract(bot.pos());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        bot.body.setYRot(yaw);
        bot.body.setYHeadRot(yaw);
        bot.body.setYBodyRot(yaw);
    }

    /** One tick of movement towards a goal, going round walls. Call every tick, even to stand. */
    final void walk(ServerLevel level, Bot bot, Vec3 goal, double speed) {
        Vec3 step = Vec3.ZERO;
        if (goal != null && bot.pos().subtract(goal).horizontalDistance() > 0.4) {
            // The floor plan is one storey; a climb is walked straight at.
            if (Math.abs(goal.y - bot.pos().y) > 0.8) {
                bot.path.clear();
            } else if (now - bot.plannedAt >= 10) {
                bot.plannedAt = now;
                plan(level, bot, goal);
            }
            while (bot.path.size() > 1 && bot.path.get(0).subtract(bot.pos()).horizontalDistance() < 0.5) {
                bot.path.remove(0);
            }
            Vec3 next = bot.path.isEmpty() ? goal : bot.path.get(0);
            Vec3 to = next.subtract(bot.pos()).multiply(1, 0, 1);
            if (to.lengthSqr() > 0.01) {
                step = to.normalize().scale(Math.min(speed, to.length()));
                face(bot, next);
            }
        }
        double vy = bot.body.onGround() && bot.body.horizontalCollision ? 0.42
                : bot.body.getDeltaMovement().y - 0.08;
        Vec3 move = new Vec3(step.x, vy, step.z);
        bot.body.setDeltaMovement(move);
        bot.body.move(MoverType.SELF, move);
    }

    /** Breadth first over the floor, on a grid of whole blocks, stopping at the goal. */
    private void plan(ServerLevel level, Bot bot, Vec3 goal) {
        bot.path.clear();
        int y = (int) Math.floor(bot.pos().y + 0.2);
        BlockPos from = BlockPos.containing(bot.pos().x, y, bot.pos().z);
        BlockPos to = BlockPos.containing(goal.x, y, goal.z);
        Map<BlockPos, BlockPos> came = new HashMap<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        came.put(from, from);
        next.add(from);
        BlockPos best = from;
        while (!next.isEmpty() && came.size() < 3000) {
            BlockPos cell = next.poll();
            if (cell.distSqr(to) < best.distSqr(to)) {
                best = cell;
            }
            if (cell.equals(to)) {
                break;
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos there = cell.relative(side);
                if (!came.containsKey(there) && passable(level, there) && passable(level, there.above())
                        && !level.getBlockState(there.below()).getCollisionShape(level, there.below()).isEmpty()) {
                    came.put(there, cell);
                    next.add(there);
                }
            }
        }
        for (BlockPos cell = best; !cell.equals(from); cell = came.get(cell)) {
            bot.path.add(Vec3.atBottomCenterOf(cell));
        }
        Collections.reverse(bot.path);
    }

    private static boolean passable(ServerLevel level, BlockPos pos) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        // Carpets and the like don't stop anyone.
        return shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.2;
    }
}
