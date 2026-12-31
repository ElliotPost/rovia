package dev.rovia.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** Which game each player is in, and moving between them. */
public final class Games {
    public static final String ARENA = "arena";
    public static final String HEIST = "sag";
    /** Both maps float high above the overworld, well away from spawn. */
    static final BlockPos ARENA_CENTER = new BlockPos(3000, 200, 3000);
    static final BlockPos HEIST_CENTER = new BlockPos(3000, 200, 3400);

    private static final List<Entity> STALE = new ArrayList<>();
    private static long ticks;

    public static boolean isPlaying(Entity entity) {
        return Battlegrounds.isFighter(entity) || EggHeist.isPlaying(entity);
    }

    /** Joins the arena, with the last used fighter when none is named. */
    public static void joinArena(ServerPlayer player, Fighter wanted) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        Fighter fighter = wanted != null ? wanted : Fighter.valueOf(data.fighter);
        if (fighter == Fighter.PANEL && !Panel.mayUse(player)) {
            player.sendSystemMessage(Component.literal("Panel is for operators only."));
            if (wanted != null) {
                return;
            }
            fighter = Fighter.BREAKER;
        }
        boolean alreadyThere = ARENA.equals(data.game);
        enter(player, data, ARENA);
        data.fighter = fighter.name();
        ServerLevel level = overworld(player);
        if (!SaveData.arenaBuilt()) {
            Arena.build(level, ARENA_CENTER);
            SaveData.setArenaBuilt();
        }
        if (!alreadyThere) {
            teleport(player, level, ARENA_CENTER.getX() + 0.5, ARENA_CENTER.getY() + 1, ARENA_CENTER.getZ() + 0.5);
        }
        Battlegrounds.join(player, fighter);
        SaveData.save();
    }

    public static void joinHeist(ServerPlayer player) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        enter(player, data, HEIST);
        ServerLevel level = overworld(player);
        if (!SaveData.heistBuilt()) {
            HeistMap.build(level, HEIST_CENTER);
            SaveData.setHeistBuilt();
        }
        EggHeist.join(player, level);
        SaveData.save();
    }

    private static void enter(ServerPlayer player, SaveData.PlayerData data, String game) {
        if (data.game == null) {
            data.back = new double[] {player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()};
            data.backDimension = player.level().dimension().identifier().toString();
        }
        if (data.game != null && !data.game.equals(game)) {
            stop(player);
        }
        data.game = game;
    }

    public static void leave(ServerPlayer player) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        stop(player);
        if (data.game != null && data.back != null) {
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, Identifier.parse(data.backDimension));
            ServerLevel level = ((ServerLevel) player.level()).getServer().getLevel(key);
            if (level != null) {
                player.teleportTo(level, data.back[0], data.back[1], data.back[2], Set.of(),
                        (float) data.back[3], (float) data.back[4], false);
            }
        }
        data.game = null;
        SaveData.save();
    }

    /** Ends the running state only; what was saved stays. */
    public static void stop(ServerPlayer player) {
        Battlegrounds.leave(player);
        EggHeist.leave(player);
    }

    /** Puts a returning player back into the game they logged out of. */
    public static void resume(ServerPlayer player) {
        String game = SaveData.of(player.getUUID()).game;
        if (ARENA.equals(game)) {
            joinArena(player, null);
        } else if (HEIST.equals(game)) {
            joinHeist(player);
        }
    }

    public static void respawn(ServerPlayer player) {
        String game = SaveData.of(player.getUUID()).game;
        ServerLevel level = overworld(player);
        if (ARENA.equals(game)) {
            teleport(player, level, ARENA_CENTER.getX() + 0.5, ARENA_CENTER.getY() + 1, ARENA_CENTER.getZ() + 0.5);
        } else if (HEIST.equals(game)) {
            EggHeist.sendHome(player, level);
        }
    }

    public static void onEntityLoad(Entity entity) {
        if (Props.isStale(entity)) {
            STALE.add(entity);
        }
    }

    public static void tick(MinecraftServer server) {
        STALE.forEach(Entity::discard);
        STALE.clear();
        Battlegrounds.tick(server);
        EggHeist.tick(server);
        if (++ticks % 100 == 0) {
            SaveData.save();
        }
    }

    /** The server is shutting down: save and take the props out of the world. */
    public static void shutdown() {
        SaveData.save();
        TrashCans.clear();
        Panel.clear();
        EggHeist.clear();
        Battlegrounds.clear();
        STALE.clear();
        Props.forgetAll();
    }

    private static ServerLevel overworld(ServerPlayer player) {
        return ((ServerLevel) player.level()).getServer().overworld();
    }

    static void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z) {
        player.teleportTo(level, x, y, z, Set.of(), player.getYRot(), 0f, false);
    }

    private Games() {}
}
