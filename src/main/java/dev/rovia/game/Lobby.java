package dev.rovia.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The plaza in the sky where a new world starts: an archway for every game. */
public final class Lobby {
    static final BlockPos CENTER = new BlockPos(3000, 180, 2600);
    private static final int RADIUS = 30;

    private record Gate(String game, String title, Block frame, Block glass, int x, int z, boolean facesX) {}

    /** Arches around the plaza, each named for where it leads. */
    private static final Gate[] GATES = {
        new Gate(Games.ARENA, "Battlegrounds", Blocks.RED_CONCRETE, Blocks.RED_STAINED_GLASS, -9, -16, false),
        new Gate(Games.HEIST, "Egg Heist", Blocks.YELLOW_CONCRETE, Blocks.YELLOW_STAINED_GLASS, 0, -18, false),
        new Gate(Games.MECH, "Mech Battles", Blocks.LIGHT_BLUE_CONCRETE, Blocks.LIGHT_BLUE_STAINED_GLASS, 9, -16, false),
        new Gate(Games.HALLS, "Lantern Halls", Blocks.BROWN_CONCRETE, Blocks.ORANGE_STAINED_GLASS, -18, -5, true),
        new Gate(Games.BOAT, "Driftworks", Blocks.CYAN_CONCRETE, Blocks.CYAN_STAINED_GLASS, -18, 5, true),
        new Gate(Games.MANOR, "Midnight Manor", Blocks.PURPLE_CONCRETE, Blocks.PURPLE_STAINED_GLASS, 18, -5, true),
        new Gate(Games.ISLE, "Calamity Isle", Blocks.GREEN_CONCRETE, Blocks.LIME_STAINED_GLASS, 18, 5, true),
        new Gate("ricochet", "Ricochet", Blocks.MAGENTA_CONCRETE, Blocks.MAGENTA_STAINED_GLASS, -23, 14, true),
        new Gate("blackout", "Blackout Lab", Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_STAINED_GLASS, 23, 14, true),
        new Gate("ironbar", "Ironbar Yard", Blocks.ORANGE_CONCRETE, Blocks.ORANGE_STAINED_GLASS, -23, -13, true),
        new Gate("lastline", "Last Line", Blocks.TERRACOTTA, Blocks.BROWN_STAINED_GLASS, 23, -13, true),
        new Gate("emberwood", "Emberwood", Blocks.GREEN_TERRACOTTA, Blocks.GREEN_STAINED_GLASS, -12, 23, false),
    };

    private static final Set<UUID> PLAYERS = new java.util.HashSet<>();
    private static final Map<UUID, Long> ARRIVED = new HashMap<>();
    private static final List<Entity> LABELS = new ArrayList<>();
    private static long now;

    public static boolean isPlaying(Entity entity) {
        return PLAYERS.contains(entity.getUUID());
    }

    static void join(ServerPlayer player, ServerLevel level) {
        if (!SaveData.lobbyBuilt()) {
            build(new Builder(level, CENTER));
            SaveData.setLobbyBuilt();
        }
        PLAYERS.add(player.getUUID());
        ARRIVED.put(player.getUUID(), now);
        sendToSpawn(player, level);
        player.sendSystemMessage(Component.literal("Welcome to Project: Rovia. Walk through an arch to play,"
                + " or right click your book. /rovia leave returns to the world."));
    }

    static void sendToSpawn(ServerPlayer player, ServerLevel level) {
        player.teleportTo(level, CENTER.getX() + 0.5, CENTER.getY() + 1, CENTER.getZ() + 19.5,
                Set.of(), 180f, 0f, false);
    }

    static void leave(ServerPlayer player) {
        PLAYERS.remove(player.getUUID());
    }

    static void clear() {
        PLAYERS.clear();
        ARRIVED.clear();
        LABELS.forEach(Entity::discard);
        LABELS.clear();
    }

    private static void build(Builder b) {
        // Clear an older layout of the plaza first.
        for (int x = -RADIUS + 2; x <= RADIUS - 2; x++) {
            for (int z = -RADIUS + 2; z <= RADIUS - 2; z++) {
                if (x * x + z * z <= (RADIUS - 2) * (RADIUS - 2)) {
                    b.fill(x, 1, z, x, 15, z, Blocks.AIR);
                }
            }
        }
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                double r = Math.sqrt(x * x + z * z);
                if (r > RADIUS + 0.5) {
                    continue;
                }
                int ring = (int) r;
                Block floor = ring == 8 || ring == 27 ? Blocks.PURPLE_CONCRETE
                        : ring == 9 || ring == 26 ? Blocks.SEA_LANTERN
                        : (x == 0 || z == 0 || Math.abs(x) == Math.abs(z)) && r > 9 ? Blocks.PURPUR_BLOCK
                        : (x + z & 1) == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.QUARTZ_BRICKS;
                b.set(x, 0, z, floor);
                // The island tapers away underneath.
                int depth = (int) ((RADIUS - r) * 0.55) + 1;
                for (int y = 1; y <= depth; y++) {
                    b.set(x, -y, z, y < 3 ? Blocks.STONE_BRICKS
                            : (x * 7 + z * 13 + y) % 11 == 0 ? Blocks.AMETHYST_BLOCK : Blocks.DEEPSLATE);
                }
                if (r > RADIUS - 1) {
                    b.set(x, 1, z, Blocks.QUARTZ_PILLAR);
                    for (int y = 2; y <= 6; y++) {
                        b.set(x, y, z, Blocks.BARRIER);
                    }
                    if ((x + z) % 5 == 0) {
                        b.set(x, 2, z, Blocks.LANTERN);
                    }
                }
            }
        }
        // Fountain: a ring basin with water around a lit plinth.
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                double r = Math.sqrt(x * x + z * z);
                if (r <= 5.3 && r > 4.2) {
                    b.set(x, 1, z, Blocks.QUARTZ_BLOCK);
                } else if (r <= 4.2 && r > 1.6) {
                    b.set(x, 0, z, Blocks.PRISMARINE_BRICKS);
                    b.set(x, 1, z, Blocks.WATER);
                } else if (r <= 1.6) {
                    b.set(x, 1, z, Blocks.QUARTZ_BRICKS);
                }
            }
        }
        b.fill(0, 2, 0, 0, 4, 0, Blocks.QUARTZ_PILLAR);
        b.set(0, 5, 0, Blocks.SEA_LANTERN);
        // The hollow black cube of the logo, floating over it.
        int low = 8;
        int high = 13;
        // Turned a quarter way, so from any arch it reads as a cube and not a flat frame.
        int r = 4;
        for (int i = 0; i <= r; i++) {
            for (int y : new int[] {low, high}) {
                for (int sx = -1; sx <= 1; sx += 2) {
                    for (int sz = -1; sz <= 1; sz += 2) {
                        b.set(sx * i, y, sz * (r - i), Blocks.BLACK_CONCRETE);
                    }
                }
            }
        }
        for (int y = low; y <= high; y++) {
            for (int sign = -1; sign <= 1; sign += 2) {
                b.set(sign * r, y, 0, Blocks.BLACK_CONCRETE);
                b.set(0, y, sign * r, Blocks.BLACK_CONCRETE);
            }
        }
        for (Gate gate : GATES) {
            for (int side = -3; side <= 3; side++) {
                for (int y = 1; y <= 6; y++) {
                    int x = gate.x + (gate.facesX ? 0 : side);
                    int z = gate.z + (gate.facesX ? side : 0);
                    boolean frame = Math.abs(side) == 3 || y >= 5;
                    boolean corner = Math.abs(side) == 3 && y == 6;
                    b.set(x, y, z, corner ? Blocks.AIR : frame ? gate.frame : Blocks.AIR);
                    // A coloured veil one block behind shows which way is in.
                    int bx = x + (gate.facesX ? Integer.signum(gate.x) : 0);
                    int bz = z + (gate.facesX ? 0 : Integer.signum(gate.z));
                    if (!frame) {
                        b.set(bx, y, bz, gate.glass);
                    }
                }
            }
            int lx = gate.x + (gate.facesX ? 0 : 3);
            int lz = gate.z + (gate.facesX ? 3 : 0);
            b.set(lx, 6, lz, Blocks.LANTERN);
        }
        for (int[] tree : new int[][] {{-12, 14}, {14, 14}, {-13, -12}, {17, -13}, {-8, 18}, {8, 19}}) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    b.set(tree[0] + x, 1, tree[1] + z, x == 0 && z == 0 ? Blocks.GRASS_BLOCK : Blocks.STONE_BRICK_SLAB);
                }
            }
            b.fill(tree[0], 2, tree[1], tree[0], 4, tree[1], Blocks.CHERRY_LOG);
            for (int x = -3; x <= 3; x++) {
                for (int y = 4; y <= 7; y++) {
                    for (int z = -3; z <= 3; z++) {
                        if (x * x + z * z + (y - 5) * (y - 5) * 2 <= 9 && !(x == 0 && z == 0 && y == 4)) {
                            b.set(tree[0] + x, y, tree[1] + z, Blocks.CHERRY_LEAVES);
                        }
                    }
                }
            }
        }
    }

    static void tick(MinecraftServer server) {
        now++;
        if (PLAYERS.isEmpty()) {
            return;
        }
        ServerLevel level = server.overworld();
        if (!level.isPositionEntityTicking(CENTER)) {
            return;
        }
        if (LABELS.stream().noneMatch(Entity::isAlive)) {
            LABELS.forEach(Props::discard);
            LABELS.clear();
            // The box is tall because the game only draws small things' names from close by.
            for (Gate gate : GATES) {
                Interaction label = Props.clickBox(level,
                        Vec3.atBottomCenterOf(CENTER.offset(gate.x, 5, gate.z)), 0.1f, 2.2f);
                label.setCustomName(Component.literal(gate.title));
                label.setCustomNameVisible(true);
                LABELS.add(label);
            }
        }
        for (UUID id : List.copyOf(PLAYERS)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                continue;
            }
            player.getFoodData().setFoodLevel(20);
            if (player.getY() < CENTER.getY() - 12) {
                sendToSpawn(player, level);
            }
            if (now - ARRIVED.getOrDefault(id, 0L) < 40) {
                continue;
            }
            for (Gate gate : GATES) {
                double dx = player.getX() - (CENTER.getX() + gate.x + 0.5);
                double dz = player.getZ() - (CENTER.getZ() + gate.z + 0.5);
                double through = gate.facesX ? dx : dz;
                double across = gate.facesX ? dz : dx;
                if (Math.abs(through) < 0.7 && Math.abs(across) < 2.5 && player.getY() < CENTER.getY() + 4) {
                    Games.join(player, gate.game, -1);
                    break;
                }
            }
        }
        if (now % 5 == 0) {
            double angle = now * 0.07;
            level.sendParticles(ParticleTypes.END_ROD, CENTER.getX() + 0.5 + Math.cos(angle) * 3,
                    CENTER.getY() + 4 + Math.sin(angle * 2), CENTER.getZ() + 0.5 + Math.sin(angle) * 3, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.CHERRY_LEAVES, CENTER.getX() + 0.5, CENTER.getY() + 8,
                    CENTER.getZ() + 0.5, 3, 12, 2, 12, 0);
        }
    }

    private Lobby() {}
}
