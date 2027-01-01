package dev.rovia.game;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Everything Rovia remembers about a world, kept in rovia.json inside the world folder. */
public final class SaveData {
    public static final class PlayerData {
        /** "arena", "sag" or null. */
        public String game;
        public String fighter = Fighter.BREAKER.name();
        /** Where /rovia leave goes back to: x, y, z, yaw, pitch. */
        public double[] back;
        public String backDimension;
        public int plot = -1;
        public long coins = 100;
        /** Egg type plus one on each nest pad; 0 is empty. */
        public int[] eggs = new int[6];
        public int[] mech = new int[dev.rovia.core.MechParts.SLOTS];
        public long mechOwned;
        public long scrap = 100;
        public int mechKills;
        public int hallsRoom = 1;
        public int hallsBest;
        public int hallsEscapes;
        public boolean seenLobby;
        public long manorCoins;
        public int manorWins;
        public int isleSurvived;
        /** Raft blocks as x, y, z, material; null before the first visit. */
        public java.util.List<int[]> boat;
        public int[] boatStock;
        public long boatCoins = 60;
        public int boatBest;
        public int boatFinishes;
        public int ricochetWins;
        public int ricochetKills;
        public int labEscapes;
        public int ironbarEscapes;
        public int ironbarArrests;
        public long ironbarMoney;
        public int lineBest;
        public int lineWins;
        public int lineKills;
        public int emberNight;
        public int emberBest;
        public int emberWins;
        /** Camp upgrades as bits, outposts built, and which campers are home as bits. */
        public int emberBuilt;
        public int emberOutposts;
        public int emberKids;
    }

    private static final class Data {
        /** The arena map was redesigned; older worlds get the new one at a new spot. */
        boolean cityBuilt;
        boolean bigFoundryBuilt;
        boolean heistBuilt;
        /** Worlds made with the mod start their players in the lobby. */
        boolean lobbyWorld;
        int lobbyVersion;
        Map<String, PlayerData> players = new HashMap<>();
    }

    private static final Logger LOG = LoggerFactory.getLogger("rovia");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Data data = new Data();
    private static Path file;
    private static final Map<UUID, PlayerData> BOOSTED = new HashMap<>();

    public static void load(MinecraftServer server) {
        file = server.getWorldPath(LevelResource.ROOT).resolve("rovia.json");
        data = new Data();
        BOOSTED.clear();
        if (!Files.exists(file)) {
            // Only a brand new world; adding the mod to an old one leaves its players where they are.
            data.lobbyWorld = server.overworld().getGameTime() < 200;
            save();
            return;
        }
        try {
            Data read = GSON.fromJson(Files.readString(file), Data.class);
            if (read != null) {
                data = read;
            }
        } catch (IOException | RuntimeException e) {
            // Keep the unreadable file for the player instead of saving over it.
            LOG.error("Could not read {}, keeping it as rovia.json.broken", file, e);
            try {
                Files.move(file, file.resolveSibling("rovia.json.broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveFailed) {
                file = null;
            }
        }
    }

    public static void save() {
        if (file == null) {
            return;
        }
        try {
            Path temp = file.resolveSibling("rovia.json.tmp");
            Files.writeString(temp, GSON.toJson(data));
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.error("Could not save {}", file, e);
        }
    }

    /** Progress as the games see it: the throwaway copy while in Eternal Mode. */
    public static PlayerData of(UUID player) {
        PlayerData boosted = BOOSTED.get(player);
        return boosted != null ? boosted : real(player);
    }

    /** What is actually kept, including which game the player is in. */
    static PlayerData real(UUID player) {
        return data.players.computeIfAbsent(player.toString(), id -> new PlayerData());
    }

    static void boost(UUID player) {
        BOOSTED.computeIfAbsent(player, id -> {
            PlayerData copy = GSON.fromJson(GSON.toJson(real(id)), PlayerData.class);
            Eternal.max(copy);
            return copy;
        });
    }

    static void unboost(UUID player) {
        BOOSTED.remove(player);
    }

    static boolean boosted(UUID player) {
        return BOOSTED.containsKey(player);
    }

    public static boolean lobbyWorld() {
        return data.lobbyWorld;
    }

    public static boolean lobbyBuilt() {
        return data.lobbyVersion >= 3;
    }

    public static void setLobbyBuilt() {
        data.lobbyVersion = 3;
        save();
    }

    public static boolean arenaBuilt() {
        return data.cityBuilt;
    }

    public static void setArenaBuilt() {
        data.cityBuilt = true;
        save();
    }

    public static boolean foundryBuilt() {
        return data.bigFoundryBuilt;
    }

    public static void setFoundryBuilt() {
        data.bigFoundryBuilt = true;
        save();
    }

    public static boolean heistBuilt() {
        return data.heistBuilt;
    }

    public static void setHeistBuilt() {
        data.heistBuilt = true;
        save();
    }

    private SaveData() {}
}
