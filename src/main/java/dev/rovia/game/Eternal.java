package dev.rovia.game;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Eternal Mode, for operators: whatever game is joined next starts with the best of everything and
 * nothing can put the player out of it. The session plays on a throwaway copy of their progress.
 */
public final class Eternal {
    private static final Set<UUID> CHOSEN = new HashSet<>();

    /** Whether the player has it switched on; checked again each join so losing operator ends it. */
    static boolean chosen(ServerPlayer player) {
        return CHOSEN.contains(player.getUUID()) && Panel.mayUse(player);
    }

    /** Whether this player is in a game with it. */
    public static boolean in(Entity entity) {
        return SaveData.boosted(entity.getUUID());
    }

    /** Switches it, and returns whether it is now on. */
    public static boolean toggle(ServerPlayer player) {
        if (!Panel.mayUse(player)) {
            player.sendSystemMessage(Component.literal("Eternal Mode is for operators only."));
            return false;
        }
        boolean on = CHOSEN.add(player.getUUID());
        if (!on) {
            CHOSEN.remove(player.getUUID());
        }
        player.sendSystemMessage(Component.literal(on
                ? "Eternal Mode on. Join a game to start with the best of everything."
                : "Eternal Mode off. It ends when you next join a game."));
        return on;
    }

    public static boolean isOn(ServerPlayer player) {
        return CHOSEN.contains(player.getUUID());
    }

    static void max(SaveData.PlayerData data) {
        data.coins = 1_000_000_000L;
        Arrays.fill(data.eggs, EggType.STAR.ordinal() + 1);
        data.mech = new int[] {2, 2, 2, 1, 1, 2, 4};
        data.mechOwned = -1L;
        data.scrap = 999_999;
        data.manorCoins = 999_999;
        data.boatCoins = 999_999;
        data.ironbarMoney = 999_999;
        data.emberBuilt = Emberwood.EVERYTHING;
        data.emberOutposts = Emberwood.OUTPOSTS;
        data.emberKids = Emberwood.ALL_KIDS;
    }

    private Eternal() {}
}
