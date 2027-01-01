package dev.rovia.game;

import dev.rovia.net.ActionPayload;
import dev.rovia.net.StatePayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server side rules of Rovia Battlegrounds. */
public final class Battlegrounds {
    private static final Map<UUID, FighterState> FIGHTERS = new HashMap<>();
    private static long now;

    public static boolean isFighter(Entity entity) {
        return FIGHTERS.containsKey(entity.getUUID());
    }

    static void clear() {
        FIGHTERS.clear();
    }

    /** Starts fighting; Games has already put the player in the arena. */
    static void join(ServerPlayer player, Fighter fighter) {
        FighterState state = new FighterState(fighter);
        state.unlimited = Eternal.in(player);
        FIGHTERS.put(player.getUUID(), state);
        sync(player);
        player.sendSystemMessage(Component.literal("You are now " + fighter.title
                + ". Left click to combo, switch slots 1-4 to use moves, G ultimate, R dash, hold Left Alt to block."
                + " The book (slot 9) changes fighter or game."));
    }

    static void leave(ServerPlayer player) {
        if (FIGHTERS.remove(player.getUUID()) != null) {
            TrashCans.drop(player);
            sync(player);
        }
    }

    public static void punch(ServerPlayer player, LivingEntity target) {
        FighterState state = FIGHTERS.get(player.getUUID());
        if (state == null || player.distanceTo(target) > 5 || Panel.isBusy(player)) {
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
        // Checked on every use, so losing operator takes the moves away.
        if (state.fighter == Fighter.PANEL && !Panel.mayUse(player)) {
            Games.leave(player);
            return;
        }
        if (Panel.isBusy(player) && action != ActionPayload.BLOCK_OFF) {
            return;
        }
        if (action == ActionPayload.THROW) {
            TrashCans.hurl(player);
        } else if (TrashCans.isCarrying(player)) {
            return;
        } else if (action == ActionPayload.BLOCK_ON || action == ActionPayload.BLOCK_OFF) {
            state.blocking = action == ActionPayload.BLOCK_ON;
        } else if (action == ActionPayload.DASH) {
            if (state.useDash(now)) {
                ((ServerLevel) player.level()).sendParticles(ParticleTypes.CLOUD,
                        player.getX(), player.getY() + 0.5, player.getZ(), 15, 0.3, 0.3, 0.3, 0.05);
                launch(player, look(player).scale(1.6).add(0, 0.15, 0));
            }
        } else {
            Move move = action == ActionPayload.ULTIMATE ? state.useUltimate() : state.useMove(action, now);
            if (move != null) {
                perform(player, state, move, action == ActionPayload.ULTIMATE);
                sync(player);
            }
        }
    }

    private static void perform(ServerPlayer player, FighterState state, Move move, boolean ultimate) {
        if (state.fighter == Fighter.PANEL) {
            Panel.perform(player, state, move);
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        Vec3 look = look(player);
        ParticleOptions particle = particle(state.fighter);

        if (move.shape() == Move.Shape.STRIKE) {
            Vec3 point = player.pick(move.range(), 1f, false).getLocation();
            bolt(level, point);
            for (LivingEntity target : targets(level, player, new AABB(point, point).inflate(3))) {
                hit(player, state, target, move.damage(), move.knockback(), move.lift());
            }
        } else {
            Vec3 eye = player.getEyePosition();
            // The beam stops at the first wall.
            Vec3 end = player.pick(move.range(), 1f, false).getLocation();
            for (LivingEntity target : targets(level, player, player.getBoundingBox().inflate(move.range()))) {
                Vec3 offset = target.position().subtract(player.position());
                if (move.shape() == Move.Shape.BEAM) {
                    if (target.getBoundingBox().inflate(1).clip(eye, end).isEmpty()) {
                        continue;
                    }
                } else if (offset.length() > move.range()
                        || move.shape() == Move.Shape.CONE && offset.multiply(1, 0, 1).normalize().dot(look) <= 0.6) {
                    continue;
                }
                if (move.shape() == Move.Shape.STORM) {
                    bolt(level, target.position());
                }
                hit(player, state, target, move.damage(), move.knockback(), move.lift());
            }
            if (move.shape() == Move.Shape.BEAM) {
                for (double d = 1; d < eye.distanceTo(end); d += 0.7) {
                    Vec3 p = eye.add(end.subtract(eye).normalize().scale(d));
                    level.sendParticles(particle, p.x, p.y - 0.3, p.z, ultimate ? 12 : 3, 0.15, 0.15, 0.15, 0.02);
                }
            } else {
                Vec3 at = move.shape() == Move.Shape.CONE ? player.position().add(look.scale(2)) : player.position();
                double spread = move.shape() == Move.Shape.CONE ? 0.8 : move.range() / 2;
                level.sendParticles(particle, at.x, at.y + 1, at.z, ultimate ? 300 : 40, spread, 0.6, spread, 0.1);
            }
        }

        if (move.dash() > 0) {
            launch(player, look.scale(move.dash()).add(0, 0.2, 0));
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                ultimate ? SoundEvents.LIGHTNING_BOLT_THUNDER : SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 1f, ultimate ? 0.8f : 1f);
    }

    private static ParticleOptions particle(Fighter fighter) {
        return switch (fighter) {
            case ARC, TEMPEST -> ParticleTypes.ELECTRIC_SPARK;
            case SERVO -> ParticleTypes.FLAME;
            case VEX -> ParticleTypes.WITCH;
            case KESTREL -> ParticleTypes.SWEEP_ATTACK;
            case BREAKER -> ParticleTypes.CLOUD;
            case PANEL -> ParticleTypes.END_ROD;
        };
    }

    private static List<LivingEntity> targets(ServerLevel level, ServerPlayer player, AABB box) {
        return level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive());
    }

    /** Lightning for show only: the move deals the damage, and nothing catches fire. */
    private static void bolt(ServerLevel level, Vec3 at) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
        if (bolt != null) {
            bolt.setPos(at);
            bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
        }
    }

    static void hit(ServerPlayer attacker, FighterState state, LivingEntity target,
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
        // Heavy blows kick up whatever the target is standing on.
        if (damage >= 4) {
            var ground = level.getBlockState(target.blockPosition().below());
            if (!ground.isAir()) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground),
                        target.getX(), target.getY() + 0.2, target.getZ(), 40, 1.2, 0.2, 1.2, 0.2);
            }
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + 1, target.getZ(),
                    1, 0, 0, 0, 0);
            level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ANVIL_LAND,
                    SoundSource.PLAYERS, 0.25f, 0.6f);
        }
        if (!target.isAlive()) {
            attacker.sendSystemMessage(Component.literal("K.O. " + target.getName().getString()), true);
            level.sendParticles(ParticleTypes.EXPLOSION, target.getX(), target.getY() + 1, target.getZ(),
                    3, 0.4, 0.4, 0.4, 0);
        }
        level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 1, target.getZ(), 10, 0.3, 0.3, 0.3, 0.1);
        state.charge(damage);
        if (defender != null) {
            defender.charge(damage / 2);
        }
    }

    /** Damage from a thrown can, credited to whoever threw it. */
    static void canHit(ServerPlayer thrower, LivingEntity target, Vec3 velocity) {
        FighterState state = FIGHTERS.get(thrower.getUUID());
        if (state != null) {
            hit(thrower, state, target, 6f, 0, 0);
            launch(target, velocity.multiply(0.8, 0, 0.8).add(0, 0.4, 0));
        }
    }

    private static void sync(ServerPlayer player) {
        FighterState state = FIGHTERS.get(player.getUUID());
        if (!ServerPlayNetworking.canSend(player, StatePayload.TYPE)) {
            return;
        }
        if (state == null) {
            ServerPlayNetworking.send(player, StatePayload.NONE);
            return;
        }
        ServerPlayNetworking.send(player, new StatePayload(state.fighter.ordinal(),
                state.ticksLeft(0, now), state.ticksLeft(1, now), state.ticksLeft(2, now),
                state.ticksLeft(3, now), state.meter(), TrashCans.isCarrying(player)));
    }

    private static void launch(LivingEntity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        entity.hurtMarked = true;
    }

    private static Vec3 look(ServerPlayer player) {
        return player.getLookAngle().multiply(1, 0, 1).normalize();
    }

    static void tick(MinecraftServer server) {
        now++;
        Panel.tick();
        // Cans aren't saved with the world: set them out again once someone is in the arena.
        if (!FIGHTERS.isEmpty() && TrashCans.isEmpty()
                && server.overworld().isPositionEntityTicking(Games.ARENA_CENTER)) {
            TrashCans.spawnSet(server.overworld(), Games.ARENA_CENTER);
        }
        TrashCans.tick(server);
        if (now % 2 == 0) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (isFighter(player)) {
                    sync(player);
                }
            }
        }
    }

    private Battlegrounds() {}
}
