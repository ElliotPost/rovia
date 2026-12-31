package dev.rovia.game;

import com.mojang.math.Transformation;
import dev.rovia.mixin.BlockDisplayInvoker;
import dev.rovia.mixin.DisplayInvoker;
import dev.rovia.mixin.InteractionInvoker;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Little trash cans fighters can pick up and throw. Each is two block displays (bin and lid)
 * and an invisible box that takes the clicks, so no custom entity or model is needed.
 */
public final class TrashCans {
    private static final double SIZE = 0.8;

    private static final class Can {
        ServerLevel level;
        Vec3 pos;
        Vec3 velocity = Vec3.ZERO;
        UUID holder;
        UUID thrower;
        int airTicks;
        final Set<UUID> alreadyHit = new HashSet<>();
        final List<Display.BlockDisplay> parts = new ArrayList<>();
        Interaction box;
    }

    private static final List<Can> CANS = new ArrayList<>();

    public static void spawn(ServerLevel level, double x, double y, double z) {
        Can can = new Can();
        can.level = level;
        can.pos = new Vec3(x, y, z);
        can.parts.add(part(level, can.pos, Blocks.CAULDRON.defaultBlockState(), 0f, (float) SIZE));
        can.parts.add(part(level, can.pos, Blocks.IRON_TRAPDOOR.defaultBlockState(), (float) SIZE, (float) SIZE));
        can.box = EntityType.INTERACTION.create(level, EntitySpawnReason.TRIGGERED);
        ((InteractionInvoker) can.box).rovia$setWidth(0.9f);
        ((InteractionInvoker) can.box).rovia$setHeight(1f);
        can.box.setPos(can.pos);
        level.addFreshEntity(can.box);
        CANS.add(can);
    }

    private static Display.BlockDisplay part(ServerLevel level, Vec3 pos, BlockState state, float up, float scale) {
        Display.BlockDisplay display = EntityType.BLOCK_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
        ((BlockDisplayInvoker) display).rovia$setBlockState(state);
        ((DisplayInvoker) display).rovia$setTransformation(new Transformation(
                new Vector3f(-scale / 2, up, -scale / 2), new Quaternionf(),
                new Vector3f(scale, scale, scale), new Quaternionf()));
        ((DisplayInvoker) display).rovia$setMoveSmoothing(2);
        display.setPos(pos);
        level.addFreshEntity(display);
        return display;
    }

    public static boolean isCarrying(ServerPlayer player) {
        return carried(player) != null;
    }

    private static Can carried(ServerPlayer player) {
        for (Can can : CANS) {
            if (player.getUUID().equals(can.holder)) {
                return can;
            }
        }
        return null;
    }

    /** Picks up the can whose click box this is. */
    public static boolean grab(ServerPlayer player, Entity clicked) {
        if (!Battlegrounds.isFighter(player) || isCarrying(player)) {
            return false;
        }
        for (Can can : CANS) {
            if (can.box == clicked && can.holder == null && player.distanceTo(clicked) < 5) {
                can.holder = player.getUUID();
                can.thrower = null;
                can.velocity = Vec3.ZERO;
                can.level.playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(),
                        SoundSource.PLAYERS, 1f, 1f);
                return true;
            }
        }
        return false;
    }

    static void hurl(ServerPlayer player) {
        Can can = carried(player);
        if (can != null) {
            release(can, player, player.getLookAngle().scale(1.3).add(0, 0.2, 0));
            can.thrower = player.getUUID();
        }
    }

    static void drop(ServerPlayer player) {
        Can can = carried(player);
        if (can != null) {
            release(can, player, Vec3.ZERO);
        }
    }

    private static void release(Can can, ServerPlayer player, Vec3 velocity) {
        can.holder = null;
        can.pos = player.getEyePosition().subtract(0, SIZE / 2, 0);
        can.velocity = velocity;
        can.airTicks = 0;
        can.alreadyHit.clear();
    }

    static void tick(MinecraftServer server) {
        for (Can can : CANS) {
            if (can.holder != null) {
                ServerPlayer holder = server.getPlayerList().getPlayer(can.holder);
                if (holder == null || !holder.isAlive() || holder.level() != can.level) {
                    can.holder = null;
                    can.velocity = Vec3.ZERO;
                } else {
                    can.pos = holder.position().add(0, 2.1, 0);
                    move(can);
                }
            } else if (can.thrower != null || !resting(can)) {
                fly(server, can);
                move(can);
            }
        }
    }

    private static boolean resting(Can can) {
        return can.velocity.lengthSqr() < 0.01 && solid(can.level, can.pos.subtract(0, 0.05, 0));
    }

    private static void fly(MinecraftServer server, Can can) {
        can.airTicks++;
        Vec3 v = can.velocity.scale(0.99).add(0, -0.06, 0);
        // Short steps so a fast can doesn't pass through walls or fighters.
        for (int i = 0; i < 4; i++) {
            Vec3 step = v.scale(0.25);
            if (solid(can.level, can.pos.add(step.x, 0.1, 0))) {
                v = v.multiply(-0.4, 1, 1);
            } else {
                can.pos = can.pos.add(step.x, 0, 0);
            }
            if (solid(can.level, can.pos.add(0, 0.1, step.z))) {
                v = v.multiply(1, 1, -0.4);
            } else {
                can.pos = can.pos.add(0, 0, step.z);
            }
            if (solid(can.level, can.pos.add(0, step.y, 0))) {
                if (v.y < -0.25) {
                    can.level.playSound(null, BlockPos.containing(can.pos), SoundEvents.ANVIL_LAND,
                            SoundSource.PLAYERS, 0.4f, 1.8f);
                }
                v = new Vec3(v.x * 0.6, v.y < -0.25 ? -v.y * 0.35 : 0, v.z * 0.6);
            } else {
                can.pos = can.pos.add(0, step.y, 0);
            }
            strike(server, can, v);
        }
        can.velocity = v;
        if (resting(can) || can.airTicks > 200) {
            can.velocity = Vec3.ZERO;
            can.thrower = null;
        }
    }

    private static void strike(MinecraftServer server, Can can, Vec3 velocity) {
        ServerPlayer thrower = can.thrower == null ? null : server.getPlayerList().getPlayer(can.thrower);
        if (thrower == null || velocity.lengthSqr() < 0.04) {
            return;
        }
        AABB body = new AABB(can.pos, can.pos).inflate(SIZE / 2, 0, SIZE / 2).expandTowards(0, SIZE, 0);
        for (LivingEntity target : can.level.getEntitiesOfClass(LivingEntity.class, body, LivingEntity::isAlive)) {
            // It can't clip the thrower on the way out, only after a bounce.
            if ((target != thrower || can.airTicks > 10) && can.alreadyHit.add(target.getUUID())) {
                Battlegrounds.canHit(thrower, target, velocity);
            }
        }
    }

    private static boolean solid(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static void move(Can can) {
        can.parts.forEach(part -> part.setPos(can.pos));
        // While carried, the click box is tucked away so it doesn't block the holder's aim.
        can.box.setPos(can.holder != null ? can.pos.add(0, 1.5, 0) : can.pos);
    }

    public static void clear() {
        for (Can can : CANS) {
            can.parts.forEach(Entity::discard);
            can.box.discard();
        }
        CANS.clear();
    }

    private TrashCans() {}
}
