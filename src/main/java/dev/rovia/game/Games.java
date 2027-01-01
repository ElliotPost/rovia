package dev.rovia.game;

import dev.rovia.net.EternalPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
import net.minecraft.world.phys.Vec3;

/** Which game each player is in, and moving between them. */
public final class Games {
    public static final String ARENA = "arena";
    public static final String HEIST = "sag";
    public static final String MECH = "mech";
    public static final String HALLS = "halls";
    public static final String MANOR = "manor";
    public static final String ISLE = "isle";
    public static final String LOBBY = "lobby";
    public static final String BOAT = "boat";
    static final BlockPos HALLS_START = new BlockPos(3000, 120, 5000);
    /** The maps float high above the overworld, well away from spawn. */
    static final BlockPos ARENA_CENTER = new BlockPos(3000, 200, 4200);
    static final BlockPos HEIST_CENTER = new BlockPos(3000, 200, 3400);
    static final BlockPos MECH_CENTER = new BlockPos(2600, 200, 3800);

    /** The games built on MiniGame. */
    static final List<MiniGame> MINIS = List.of(new Ricochet(), new BlackoutLab(), new IronbarYard(), new LastLine(), new Emberwood());

    private static MiniGame mini(String id) {
        return MINIS.stream().filter(m -> m.id.equals(id)).findFirst().orElse(null);
    }

    private static MiniGame miniOf(Entity entity) {
        return MINIS.stream().filter(m -> m.isPlaying(entity)).findFirst().orElse(null);
    }

    /** A computer character from one of those games. */
    public static boolean isMiniBot(Entity entity) {
        return MINIS.stream().anyMatch(m -> m.isBot(entity));
    }

    public static boolean isMiniPlayer(Entity entity) {
        return miniOf(entity) != null;
    }

    public static boolean miniClick(ServerPlayer player, Entity entity, boolean attack) {
        MiniGame game = miniOf(player);
        return game != null && game.clicked(player, entity, attack);
    }

    public static void miniHit(ServerPlayer player, BlockPos pos) {
        MiniGame game = miniOf(player);
        if (game != null) {
            game.hit(player, pos);
        }
    }

    public static void miniUse(ServerPlayer player) {
        MiniGame game = miniOf(player);
        if (game != null) {
            game.used(player);
        }
    }

    public static void joinMini(ServerPlayer player, String id) {
        enter(player, SaveData.real(player.getUUID()), id);
        mini(id).join(player, overworld(player));
        SaveData.save();
    }

    private static final List<Entity> STALE = new ArrayList<>();
    private static long ticks;

    public static boolean isPlaying(Entity entity) {
        return Battlegrounds.isFighter(entity) || EggHeist.isPlaying(entity) || MechBattles.isPilot(entity)
                || LanternHalls.isPlaying(entity)
                || Mystery.isPlaying(entity) || Disasters.isPlaying(entity) || Lobby.isPlaying(entity)
                || Driftworks.isPlaying(entity) || isMiniPlayer(entity);
    }

    /** Joins the arena, with the last used fighter when none is named. */
    public static void joinArena(ServerPlayer player, Fighter wanted) {
        SaveData.PlayerData data = SaveData.real(player.getUUID());
        boolean eternal = Eternal.chosen(player);
        Fighter fighter = eternal ? Fighter.PANEL : wanted != null ? wanted : Fighter.valueOf(data.fighter);
        if (fighter == Fighter.PANEL && !Panel.mayUse(player)) {
            player.sendSystemMessage(Component.literal("Panel is for operators only."));
            if (wanted != null) {
                return;
            }
            fighter = Fighter.BREAKER;
        }
        // Someone saved on the old map is moved to the new one.
        boolean alreadyThere = ARENA.equals(data.game) && player.distanceToSqr(Vec3.atCenterOf(ARENA_CENTER)) < 120 * 120;
        enter(player, data, ARENA);
        if (!eternal) {
            data.fighter = fighter.name();
        }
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
        SaveData.PlayerData data = SaveData.real(player.getUUID());
        enter(player, data, HEIST);
        ServerLevel level = overworld(player);
        if (!SaveData.heistBuilt()) {
            HeistMap.build(level, HEIST_CENTER);
            SaveData.setHeistBuilt();
        }
        EggHeist.join(player, level);
        SaveData.save();
    }

    public static void joinMech(ServerPlayer player) {
        SaveData.PlayerData data = SaveData.real(player.getUUID());
        // Someone saved on the old, smaller map is moved to the new one.
        boolean alreadyThere = MECH.equals(data.game) && player.distanceToSqr(Vec3.atCenterOf(MECH_CENTER)) < 100 * 100;
        enter(player, data, MECH);
        ServerLevel level = overworld(player);
        if (!SaveData.foundryBuilt()) {
            FoundryMap.build(level, MECH_CENTER);
            SaveData.setFoundryBuilt();
        }
        if (!alreadyThere) {
            teleport(player, level, MECH_CENTER.getX() + 0.5, MECH_CENTER.getY() + 1, MECH_CENTER.getZ() - 13.5);
        }
        MechBattles.join(player);
        SaveData.save();
    }

    public static void joinHalls(ServerPlayer player) {
        SaveData.PlayerData data = SaveData.real(player.getUUID());
        enter(player, data, HALLS);
        LanternHalls.join(player, overworld(player));
        SaveData.save();
    }

    public static void joinLobby(ServerPlayer player) {
        SaveData.PlayerData data = SaveData.real(player.getUUID());
        enter(player, data, LOBBY);
        data.seenLobby = true;
        Lobby.join(player, overworld(player));
        SaveData.save();
    }

    public static void joinMystery(ServerPlayer player) {
        enter(player, SaveData.real(player.getUUID()), MANOR);
        Mystery.join(player, overworld(player));
        SaveData.save();
    }

    public static void joinDisasters(ServerPlayer player) {
        enter(player, SaveData.real(player.getUUID()), ISLE);
        Disasters.join(player, overworld(player));
        SaveData.save();
    }

    public static void joinBoat(ServerPlayer player) {
        enter(player, SaveData.real(player.getUUID()), BOAT);
        Driftworks.join(player, overworld(player));
        SaveData.save();
    }

    /** A game picked from the book or the hub. */
    public static void join(ServerPlayer player, String game, int fighter) {
        switch (game) {
            case "eternal" -> {
                Eternal.toggle(player);
                sendEternal(player);
            }
            case ARENA -> joinArena(player, fighter >= 0 && fighter < Fighter.values().length
                    ? Fighter.values()[fighter] : null);
            case HEIST -> joinHeist(player);
            case MECH -> joinMech(player);
            case HALLS -> joinHalls(player);
            case MANOR -> joinMystery(player);
            case ISLE -> joinDisasters(player);
            case LOBBY -> joinLobby(player);
            case BOAT -> joinBoat(player);
            default -> {
                if (mini(game) != null) {
                    joinMini(player, game);
                }
            }
        }
    }

    private static void sendEternal(ServerPlayer player) {
        if (ServerPlayNetworking.canSend(player, EternalPayload.TYPE)) {
            ServerPlayNetworking.send(player, new EternalPayload(Eternal.isOn(player)));
        }
    }

    private static void enter(ServerPlayer player, SaveData.PlayerData data, String game) {
        GameBook.stow(player);
        if (data.game == null) {
            data.back = new double[] {player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()};
            data.backDimension = player.level().dimension().identifier().toString();
        }
        boolean eternal = Eternal.chosen(player);
        // Changing games, or into or out of Eternal Mode, starts afresh.
        if (data.game != null && (!data.game.equals(game) || eternal != SaveData.boosted(player.getUUID()))) {
            stop(player);
        }
        data.game = game;
        if (eternal) {
            SaveData.boost(player.getUUID());
        }
    }

    public static void leave(ServerPlayer player) {
        SaveData.PlayerData data = SaveData.real(player.getUUID());
        // In a world that starts in the lobby, leaving a game goes back there; leaving the lobby
        // goes out into the world.
        if (SaveData.lobbyWorld() && data.game != null && !data.game.equals(LOBBY)) {
            joinLobby(player);
            return;
        }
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
        MechBattles.leave(player);
        LanternHalls.leave(player);
        Mystery.leave(player);
        Disasters.leave(player);
        Lobby.leave(player);
        Driftworks.leave(player);
        MINIS.forEach(m -> m.leave(player));
        SaveData.unboost(player.getUUID());
    }

    /** Puts a returning player back into the game they logged out of. */
    public static void resume(ServerPlayer player) {
        String game = SaveData.real(player.getUUID()).game;
        // Anything a mech left on a player who logged out is taken off first.
        sendEternal(player);
        MechBattles.strip(player);
        GameBook.disarm(player);
        if (game == null) {
            if (SaveData.lobbyWorld() && !SaveData.real(player.getUUID()).seenLobby) {
                joinLobby(player);
            }
        } else if (BOAT.equals(game)) {
            joinBoat(player);
        } else if (LOBBY.equals(game)) {
            joinLobby(player);
        } else if (MANOR.equals(game)) {
            joinMystery(player);
        } else if (ISLE.equals(game)) {
            joinDisasters(player);
        } else if (HALLS.equals(game)) {
            joinHalls(player);
        } else if (MECH.equals(game)) {
            joinMech(player);
        } else if (ARENA.equals(game)) {
            joinArena(player, null);
        } else if (HEIST.equals(game)) {
            joinHeist(player);
        } else if (mini(game) != null) {
            joinMini(player, game);
        }
    }

    public static void respawn(ServerPlayer player) {
        String game = SaveData.real(player.getUUID()).game;
        ServerLevel level = overworld(player);
        if (ARENA.equals(game)) {
            teleport(player, level, ARENA_CENTER.getX() + 0.5, ARENA_CENTER.getY() + 1, ARENA_CENTER.getZ() + 0.5);
        } else if (HEIST.equals(game)) {
            EggHeist.sendHome(player, level);
        } else if (MECH.equals(game)) {
            teleport(player, level, MECH_CENTER.getX() + 0.5, MECH_CENTER.getY() + 1, MECH_CENTER.getZ() - 13.5);
            MechBattles.join(player);
        } else if (HALLS.equals(game)) {
            LanternHalls.sendToRoom(player, level);
        } else if (BOAT.equals(game)) {
            Driftworks.sendToDock(player, level);
        } else if (LOBBY.equals(game)) {
            Lobby.sendToSpawn(player, level);
        } else if (MANOR.equals(game)) {
            Mystery.sendToFloor(player, level);
        } else if (ISLE.equals(game)) {
            Disasters.sendToShore(player, level);
        } else if (mini(game) != null) {
            mini(game).sendToStart(player, level);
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
        MechBattles.tick(server);
        LanternHalls.tick(server);
        Mystery.tick(server);
        Disasters.tick(server);
        Lobby.tick(server);
        Driftworks.tick(server);
        MINIS.forEach(m -> m.tick(server));
        server.getPlayerList().getPlayers().forEach(GameBook::keep);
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
        MechBattles.clear();
        LanternHalls.clear();
        Mystery.clear();
        Disasters.clear();
        Lobby.clear();
        Driftworks.clear();
        MINIS.forEach(MiniGame::clear);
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
