package dev.rovia.game;

import com.mojang.math.Transformation;
import dev.rovia.core.Animation;
import dev.rovia.mixin.BlockDisplayInvoker;
import dev.rovia.mixin.DisplayInvoker;
import dev.rovia.net.AnimationPayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The admin moveset. Its moves play an animation and land their effect partway through. */
public final class Panel {
    private record Task(long at, Runnable action) {}

    private static final List<Task> TASKS = new ArrayList<>();
    private static final List<Entity> PROPS = new ArrayList<>();
    private static final java.util.Map<java.util.UUID, Long> BUSY_UNTIL = new java.util.HashMap<>();
    private static long now;

    /** Operators, or anyone in a world that is truly single player (not opened to LAN). */
    public static boolean mayUse(ServerPlayer player) {
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        return server.isSingleplayer() && !server.isPublished()
                || Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    /** A move is still playing. */
    static boolean isBusy(ServerPlayer player) {
        return BUSY_UNTIL.getOrDefault(player.getUUID(), 0L) > now;
    }

    /** Nothing can interrupt a cutscene. */
    public static boolean isInCutscene(Entity entity) {
        return BUSY_UNTIL.getOrDefault(entity.getUUID(), 0L) - now > 40;
    }

    static void perform(ServerPlayer player, FighterState state, Move move) {
        ServerLevel level = (ServerLevel) player.level();
        Animation animation = switch (move.name()) {
            case "Ban Hammer" -> Animation.BAN_HAMMER;
            case "Freeze" -> Animation.FREEZE;
            case "Fling" -> Animation.FLING;
            case "Delete" -> Animation.DELETE;
            default -> Animation.SHUTDOWN;
        };
        BUSY_UNTIL.put(player.getUUID(), now + animation.ticks);
        for (ServerPlayer viewer : level.players()) {
            if (ServerPlayNetworking.canSend(viewer, AnimationPayload.TYPE)) {
                ServerPlayNetworking.send(viewer, new AnimationPayload(player.getId(), animation.ordinal()));
            }
        }
        switch (animation) {
            case BAN_HAMMER -> banHammer(level, player, state, move);
            case FREEZE -> later(animation.impact, () -> freeze(level, player, state, move));
            case FLING -> later(animation.impact, () -> strikeCone(level, player, state, move));
            case DELETE -> later(animation.impact, () -> delete(level, player, state, move));
            case SHUTDOWN -> shutdown(level, player, state, move);
        }
    }

    private static void banHammer(ServerLevel level, ServerPlayer player, FighterState state, Move move) {
        Vec3 look = player.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 point = player.position().add(look.scale(5));
        Display.BlockDisplay head = prop(level, point.add(0, 9, 0), Blocks.REDSTONE_BLOCK.defaultBlockState(), 4, 2.5f, 4);
        Display.BlockDisplay handle = prop(level, point.add(0, 11.5, 0), Blocks.STRIPPED_OAK_LOG.defaultBlockState(), 0.8f, 6, 0.8f);
        later(18, () -> {
            head.setPos(point);
            handle.setPos(point.add(0, 2.5, 0));
        });
        later(22, () -> {
            for (LivingEntity target : around(level, player, point, move.range())) {
                Battlegrounds.hit(player, state, target, move.damage(), move.knockback(), move.lift());
            }
            level.sendParticles(ParticleTypes.EXPLOSION, point.x, point.y + 0.5, point.z, 20, 2.5, 0.3, 2.5, 0);
            sound(level, point, SoundEvents.ANVIL_LAND, 0.5f);
        });
        later(36, () -> {
            head.discard();
            handle.discard();
        });
    }

    private static void freeze(ServerLevel level, ServerPlayer player, FighterState state, Move move) {
        for (LivingEntity target : cone(level, player, move.range())) {
            Battlegrounds.hit(player, state, target, move.damage(), 0, 0);
            hold(level, target, 80);
        }
        sound(level, player.position(), SoundEvents.GLASS_BREAK, 0.6f);
    }

    /** Pins a target where it stands. */
    private static void hold(ServerLevel level, LivingEntity target, int ticks) {
        Vec3 spot = target.position();
        target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 9));
        for (int i = 1; i <= ticks; i++) {
            later(i, () -> {
                if (target.isAlive() && target.level() == level) {
                    target.teleportTo(spot.x, spot.y, spot.z);
                    target.setDeltaMovement(Vec3.ZERO);
                    level.sendParticles(ParticleTypes.SNOWFLAKE, spot.x, spot.y + 1, spot.z, 3, 0.4, 0.6, 0.4, 0);
                }
            });
        }
    }

    private static void strikeCone(ServerLevel level, ServerPlayer player, FighterState state, Move move) {
        for (LivingEntity target : cone(level, player, move.range())) {
            Battlegrounds.hit(player, state, target, move.damage(), move.knockback(), move.lift());
            level.sendParticles(ParticleTypes.GUST, target.getX(), target.getY(), target.getZ(), 4, 0.3, 0.2, 0.3, 0);
        }
        sound(level, player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.5f);
    }

    private static void delete(ServerLevel level, ServerPlayer player, FighterState state, Move move) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = player.pick(move.range(), 1f, false).getLocation();
        for (LivingEntity target : around(level, player, player.position(), move.range())) {
            if (target.getBoundingBox().inflate(1.2).clip(eye, end).isPresent()) {
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, target.getX(), target.getY() + 1, target.getZ(),
                        80, 0.3, 0.7, 0.3, 0.05);
                Battlegrounds.hit(player, state, target, move.damage(), 0, 0);
            }
        }
        for (double d = 1; d < eye.distanceTo(end); d += 0.6) {
            Vec3 p = eye.add(end.subtract(eye).normalize().scale(d));
            level.sendParticles(ParticleTypes.END_ROD, p.x, p.y - 0.3, p.z, 2, 0.05, 0.05, 0.05, 0);
        }
        sound(level, player.position(), SoundEvents.BEACON_DEACTIVATE, 1.4f);
    }

    /** Six seconds: lock everyone nearby, charge up, then wipe them out. */
    private static void shutdown(ServerLevel level, ServerPlayer player, FighterState state, Move move) {
        Vec3 center = player.position();
        List<LivingEntity> caught = around(level, player, center, move.range());
        caught.forEach(target -> hold(level, target, 85));
        for (int i = 0; i < 80; i += 2) {
            int t = i;
            later(i, () -> {
                double radius = 8 - t / 12.0;
                for (int arm = 0; arm < 4; arm++) {
                    double angle = t / 7.0 + Math.PI / 2 * arm;
                    level.sendParticles(ParticleTypes.END_ROD, center.x + Math.cos(angle) * radius,
                            center.y + 0.2 + t / 20.0, center.z + Math.sin(angle) * radius, 2, 0.1, 0.1, 0.1, 0);
                }
            });
        }
        later(45, () -> sound(level, center, SoundEvents.BEACON_ACTIVATE, 0.6f));
        later(86, () -> {
            for (LivingEntity target : caught) {
                if (target.isAlive() && target.level() == level) {
                    EntityType.LIGHTNING_BOLT.spawn(level, bolt -> bolt.setVisualOnly(true),
                            target.blockPosition(), EntitySpawnReason.TRIGGERED, false, false);
                    Battlegrounds.hit(player, state, target, move.damage(), move.knockback(), move.lift());
                }
            }
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y + 1, center.z, 6, 5, 1, 5, 0);
            sound(level, center, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.5f);
        });
    }

    private static List<LivingEntity> around(ServerLevel level, ServerPlayer player, Vec3 point, double range) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(point, point).inflate(range),
                e -> e != player && e.isAlive() && e.position().distanceTo(point) <= range);
    }

    private static List<LivingEntity> cone(ServerLevel level, ServerPlayer player, double range) {
        Vec3 look = player.getLookAngle().multiply(1, 0, 1).normalize();
        return around(level, player, player.position(), range).stream()
                .filter(e -> e.position().subtract(player.position()).multiply(1, 0, 1).normalize().dot(look) > 0.6)
                .toList();
    }

    private static void sound(ServerLevel level, Vec3 at, net.minecraft.sounds.SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, 1.5f, pitch);
    }

    private static Display.BlockDisplay prop(ServerLevel level, Vec3 pos, BlockState block, float w, float h, float d) {
        Display.BlockDisplay display = EntityType.BLOCK_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
        ((BlockDisplayInvoker) display).rovia$setBlockState(block);
        ((DisplayInvoker) display).rovia$setTransformation(new Transformation(
                new Vector3f(-w / 2, 0, -d / 2), new Quaternionf(), new Vector3f(w, h, d), new Quaternionf()));
        ((DisplayInvoker) display).rovia$setMoveSmoothing(4);
        display.setPos(pos);
        level.addFreshEntity(display);
        PROPS.add(display);
        return display;
    }

    private static void later(int ticks, Runnable action) {
        TASKS.add(new Task(now + ticks, action));
    }

    static void tick() {
        now++;
        List<Task> due = TASKS.stream().filter(task -> task.at() <= now).toList();
        TASKS.removeAll(due);
        due.forEach(task -> task.action().run());
        PROPS.removeIf(Entity::isRemoved);
    }

    public static void clear() {
        TASKS.clear();
        PROPS.forEach(Entity::discard);
        PROPS.clear();
        BUSY_UNTIL.clear();
    }

    private Panel() {}
}
