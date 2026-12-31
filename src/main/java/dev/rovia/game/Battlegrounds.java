package dev.rovia.game;

import dev.rovia.net.ActionPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Server side rules of Rovia Battlegrounds. */
public final class Battlegrounds {
    private static final Map<UUID, FighterState> FIGHTERS = new HashMap<>();
    private static final int ARENA_RADIUS = 24;
    private static ServerLevel arenaLevel;
    private static BlockPos arenaCenter;
    private static long now;

    public static boolean isFighter(Entity entity) {
        return FIGHTERS.containsKey(entity.getUUID());
    }

    public static void clear() {
        FIGHTERS.clear();
        arenaLevel = null;
        arenaCenter = null;
    }

    public static void join(ServerPlayer player, Fighter fighter) {
        FIGHTERS.put(player.getUUID(), new FighterState(fighter));
        sendToArena(player);
        player.sendSystemMessage(Component.literal("You are now " + fighter.title
                + ". Punch to combo, Z X C V for moves, G ultimate, R dash, hold F to block."));
    }

    public static void leave(ServerPlayer player) {
        FIGHTERS.remove(player.getUUID());
    }

    public static void sendToArena(ServerPlayer player) {
        if (arenaCenter != null && player.level() == arenaLevel) {
            player.teleportTo(arenaCenter.getX() + 0.5, arenaCenter.getY() + 1, arenaCenter.getZ() + 0.5);
        }
    }

    /** Builds a floating stone arena with a low wall, only into air. */
    public static void buildArena(ServerLevel level, BlockPos center) {
        for (int x = -ARENA_RADIUS; x <= ARENA_RADIUS; x++) {
            for (int z = -ARENA_RADIUS; z <= ARENA_RADIUS; z++) {
                BlockPos floor = center.offset(x, 0, z);
                boolean edge = Math.abs(x) == ARENA_RADIUS || Math.abs(z) == ARENA_RADIUS;
                boolean line = x % 8 == 0 || z % 8 == 0;
                placeInAir(level, floor, line ? Blocks.POLISHED_DEEPSLATE : Blocks.SMOOTH_STONE);
                if (edge) {
                    placeInAir(level, floor.above(), Blocks.DEEPSLATE_BRICK_WALL);
                }
            }
        }
        arenaLevel = level;
        arenaCenter = center;
    }

    private static void placeInAir(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.Block block) {
        if (level.isEmptyBlock(pos)) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }
    }

    public static void punch(ServerPlayer player, LivingEntity target) {
        FighterState state = FIGHTERS.get(player.getUUID());
        if (state == null || player.distanceTo(target) > 5) {
            return;
        }
        int step = state.punch(now);
        if (step == 0) {
            return;
        }
        boolean finisher = step == 4;
        hit(player, state, target, finisher ? 4f : 2f, finisher ? 1.6 : 0.15, finisher ? 0.5 : 0.1);
    }

    public static void act(ServerPlayer player, int action) {
        FighterState state = FIGHTERS.get(player.getUUID());
        if (state == null || !player.isAlive()) {
            return;
        }
        if (action == ActionPayload.BLOCK_ON || action == ActionPayload.BLOCK_OFF) {
            state.blocking = action == ActionPayload.BLOCK_ON;
        } else if (action == ActionPayload.DASH) {
            if (state.useDash(now)) {
                launch(player, look(player).scale(1.6).add(0, 0.15, 0));
            }
        } else {
            Move move = action == ActionPayload.ULTIMATE ? state.useUltimate() : state.useMove(action, now);
            if (move != null) {
                perform(player, state, move, action == ActionPayload.ULTIMATE);
            }
        }
    }

    private static void perform(ServerPlayer player, FighterState state, Move move, boolean ultimate) {
        ServerLevel level = (ServerLevel) player.level();
        Vec3 look = look(player);
        ParticleOptions particle = state.fighter == Fighter.ARC ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.CLOUD;

        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(move.range()), e -> e != player && e.isAlive())) {
            Vec3 offset = target.position().subtract(player.position());
            boolean inRange = offset.length() <= move.range();
            boolean inFront = offset.multiply(1, 0, 1).normalize().dot(look) > 0.6;
            if (inRange && (move.shape() == Move.Shape.BURST || inFront)) {
                hit(player, state, target, move.damage(), move.knockback(), move.lift());
            }
        }

        if (move.dash() > 0) {
            launch(player, look.scale(move.dash()).add(0, 0.2, 0));
        }
        Vec3 at = move.shape() == Move.Shape.BURST ? player.position() : player.position().add(look.scale(2));
        double spread = move.shape() == Move.Shape.BURST ? move.range() / 2 : 0.8;
        level.sendParticles(particle, at.x, at.y + 1, at.z, ultimate ? 300 : 40, spread, 0.6, spread, 0.1);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                ultimate ? SoundEvents.LIGHTNING_BOLT_THUNDER : SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 1f, ultimate ? 0.8f : 1f);
        player.sendSystemMessage(Component.literal(move.name()), true);
    }

    private static void hit(ServerPlayer attacker, FighterState state, LivingEntity target,
                            float damage, double knockback, double lift) {
        FighterState defender = FIGHTERS.get(target.getUUID());
        Vec3 away = target.position().subtract(attacker.position()).multiply(1, 0, 1).normalize();
        // A block only works against attacks from the front.
        if (defender != null && defender.blocking && look((ServerPlayer) target).dot(away) < -0.3) {
            damage *= 0.2f;
            knockback *= 0.2;
            lift = 0;
        }
        ServerLevel level = (ServerLevel) attacker.level();
        target.invulnerableTime = 0;
        if (!target.hurtServer(level, level.damageSources().playerAttack(attacker), damage)) {
            return;
        }
        launch(target, away.scale(knockback).add(0, lift, 0));
        level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 1, target.getZ(), 10, 0.3, 0.3, 0.3, 0.1);
        state.charge(damage);
        if (defender != null) {
            defender.charge(damage / 2);
        }
    }

    private static void launch(LivingEntity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        entity.hurtMarked = true;
    }

    private static Vec3 look(ServerPlayer player) {
        return player.getLookAngle().multiply(1, 0, 1).normalize();
    }

    public static void tick(MinecraftServer server) {
        now++;
        if (now % 5 != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            FighterState state = FIGHTERS.get(player.getUUID());
            if (state == null) {
                continue;
            }
            StringBuilder bar = new StringBuilder(state.fighter.title);
            String keys = "ZXCV";
            for (int i = 0; i < keys.length(); i++) {
                long left = state.secondsLeft(i, now);
                bar.append("  ").append(keys.charAt(i)).append(':').append(left == 0 ? "ready" : left + "s");
            }
            bar.append("  ULT ").append(state.meter()).append('%');
            if (state.blocking) {
                bar.append("  BLOCKING");
            }
            player.sendSystemMessage(Component.literal(bar.toString()), true);
        }
    }

    private Battlegrounds() {}
}
