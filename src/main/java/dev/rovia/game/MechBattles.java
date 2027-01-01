package dev.rovia.game;

import static dev.rovia.core.MechParts.*;

import dev.rovia.core.MechParts;
import dev.rovia.core.MechState;
import dev.rovia.mixin.MannequinInvoker;
import dev.rovia.net.ActionPayload;
import dev.rovia.net.HangarPayload;
import dev.rovia.net.MechPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Mech Battles. Damage is tracked per part instead of vanilla health, so arms can be shot
 * or torn off. Pilots fight each other, and drones keep a lone pilot busy.
 */
public final class MechBattles {
    private static final int DRONES = 3;
    /** Drones leave a freshly arrived or rebuilt pilot alone this long. */
    private static final int GRACE = 120;
    private static final int RIP_COOLDOWN = 20;
    private static final Random RANDOM = new Random();

    /** A pilot or a drone. */
    private static final class Mech {
        LivingEntity body;
        MechState state;
        final long[] readyAt = new long[4];
        long respawnAt;
        long safeUntil;
        int sentBits = -1;
    }

    private static final int LEFT = 0;
    private static final int RIGHT = 1;
    private static final int RIP = 2;
    private static final int BOOST = 3;

    private static final Map<UUID, Mech> PILOTS = new HashMap<>();
    private static final List<Mech> DRONE_MECHS = new ArrayList<>();
    private record Debris(Entity entity, long until) {}
    private static final List<Debris> DEBRIS = new ArrayList<>();
    private static long now;
    private static long nextDroneAt;

    public static boolean isPilot(Entity entity) {
        return PILOTS.containsKey(entity.getUUID());
    }

    /** Mechs take no vanilla damage: hits go to their parts. */
    public static boolean isMech(Entity entity) {
        return isPilot(entity) || DRONE_MECHS.stream().anyMatch(d -> d.body == entity);
    }

    static void join(ServerPlayer player) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        Mech mech = new Mech();
        mech.body = player;
        mech.state = new MechState(data.mech);
        mech.safeUntil = now + GRACE;
        PILOTS.put(player.getUUID(), mech);
        fit(mech);
        sendHangar(player, false);
        // Show this pilot every mech already here.
        for (Mech other : all()) {
            if (other != mech) {
                send(player, payload(other));
            }
        }
        broadcast(mech);
        player.sendSystemMessage(Component.literal("Mech online. Left click swings your right arm, right click your"
                + " left. G yanks an enemy arm: three yanks tear it off. R boosts, H opens the hangar."));
    }

    static void leave(ServerPlayer player) {
        Mech mech = PILOTS.remove(player.getUUID());
        if (mech != null) {
            broadcastGone(player);
        }
        strip(player);
        if (PILOTS.isEmpty()) {
            removeDrones();
        }
    }

    /** Takes the mech's size, speed and cloak off a player. Safe to call on anyone. */
    static void strip(ServerPlayer player) {
        boolean wore = modifier(player, Attributes.SCALE, 0, null);
        modifier(player, Attributes.MOVEMENT_SPEED, 0, null);
        modifier(player, Attributes.STEP_HEIGHT, 0, null);
        if (wore) {
            player.removeEffect(MobEffects.INVISIBILITY);
            player.removeEffect(MobEffects.DARKNESS);
        }
    }

    /** Adds, or with a null operation removes, our modifier. Returns whether one was there. */
    private static boolean modifier(LivingEntity body, Holder<Attribute> attribute, double amount,
                                    AttributeModifier.Operation operation) {
        AttributeInstance instance = body.getAttribute(attribute);
        if (instance == null) {
            return false;
        }
        boolean had = instance.removeModifier(dev.rovia.Rovia.id("mech"));
        if (operation != null) {
            // Permanent, so a mech saved mid-fight can still be recognised and stripped.
            instance.addOrReplacePermanentModifier(new AttributeModifier(dev.rovia.Rovia.id("mech"), amount, operation));
        }
        return had;
    }

    private static void fit(Mech mech) {
        LivingEntity body = mech.body;
        modifier(body, Attributes.SCALE, 0.8, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        modifier(body, Attributes.MOVEMENT_SPEED, mech.state.speedBonus(),
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        modifier(body, Attributes.STEP_HEIGHT, 0.6, AttributeModifier.Operation.ADD_VALUE);
        body.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, MobEffectInstance.INFINITE_DURATION, 0,
                false, false, false));
    }

    public static void act(ServerPlayer player, int action) {
        Mech mech = PILOTS.get(player.getUUID());
        if (mech == null || !player.isAlive()) {
            return;
        }
        if (action >= ActionPayload.MECH_EQUIP) {
            equip(player, mech, (action - ActionPayload.MECH_EQUIP) / 10, (action - ActionPayload.MECH_EQUIP) % 10);
        } else if (action == ActionPayload.MECH_HANGAR) {
            sendHangar(player, true);
        } else if (mech.respawnAt == 0) {
            if (action == ActionPayload.MECH_LEFT) {
                strike(mech, LEFT, MechParts.LEFT_ARM);
            } else if (action == ActionPayload.MECH_RIGHT) {
                strike(mech, RIGHT, MechParts.RIGHT_ARM);
            } else if (action == ActionPayload.MECH_RIP) {
                rip(mech);
            } else if (action == ActionPayload.MECH_BOOST && now >= mech.readyAt[BOOST]) {
                mech.readyAt[BOOST] = now + (mech.state.loadout()[SYSTEM] == 0 ? 30 : 70);
                push(player, player.getLookAngle().multiply(1, 0.4, 1).normalize().scale(2.0).add(0, 0.35, 0));
                ((ServerLevel) player.level()).sendParticles(ParticleTypes.FLAME,
                        player.getX(), player.getY() + 1, player.getZ(), 30, 0.3, 0.3, 0.3, 0.1);
                sound(player, SoundEvents.FIRECHARGE_USE, 0.7f);
            }
        }
    }

    private static void equip(ServerPlayer player, Mech mech, int slot, int index) {
        if (slot < 0 || slot >= SLOTS || index < 0 || index >= count(slot)) {
            return;
        }
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        MechParts.Part part = part(slot, index);
        boolean owned = part.cost() == 0 || (data.mechOwned & ownedBit(slot, index)) != 0;
        if (!owned) {
            if (data.scrap < part.cost()) {
                say(player, "You need " + (part.cost() - data.scrap) + " more scrap");
                return;
            }
            data.scrap -= part.cost();
            data.mechOwned |= ownedBit(slot, index);
        }
        data.mech[slot] = index;
        // Refitting rebuilds the whole mech, so it is only instant near full health.
        boolean damaged = mech.state.damageBits() != 0;
        mech.state = new MechState(data.mech);
        fit(mech);
        broadcast(mech);
        if (damaged) {
            ServerLevel level = (ServerLevel) player.level();
            Vec3 spawn = spawnPoint(level);
            Games.teleport(player, level, spawn.x, spawn.y, spawn.z);
        }
        sendHangar(player, false);
        SaveData.save();
    }

    private static void sendHangar(ServerPlayer player, boolean open) {
        SaveData.PlayerData data = SaveData.of(player.getUUID());
        if (ServerPlayNetworking.canSend(player, HangarPayload.TYPE)) {
            ServerPlayNetworking.send(player,
                    new HangarPayload(MechPayload.pack(data.mech), data.mechOwned, data.scrap, open));
        }
    }

    private static List<Mech> all() {
        List<Mech> all = new ArrayList<>(PILOTS.values());
        all.addAll(DRONE_MECHS);
        return all;
    }

    /** One arm attacks: a ray for cannons, the nearest mech in front for everything else. */
    private static void strike(Mech attacker, int button, int arm) {
        if (!attacker.state.has(arm) || now < attacker.readyAt[button]) {
            return;
        }
        MechParts.Part weapon = attacker.state.equipped(arm);
        attacker.readyAt[button] = now + weapon.cooldown();
        LivingEntity body = attacker.body;
        ServerLevel level = (ServerLevel) body.level();
        body.swing(arm == MechParts.LEFT_ARM ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, true);
        boolean cannon = weapon.range() > 10;

        // The ray starts where the camera looks from, so it lands where the crosshair is.
        Vec3 eye = body.getEyePosition();
        Vec3 end = eye.add(body.getLookAngle().scale(weapon.range()));
        if (cannon) {
            end = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body))
                    .getLocation();
        }
        Mech victim = null;
        Vec3 at = null;
        for (Mech other : all()) {
            if (other == attacker || other.respawnAt != 0 || other.body.level() != level) {
                continue;
            }
            var hit = other.body.getBoundingBox().inflate(cannon ? 0.3 : 0.5).clip(eye, end);
            if (hit.isPresent() && (at == null || eye.distanceToSqr(hit.get()) < eye.distanceToSqr(at))) {
                victim = other;
                at = hit.get();
            }
        }
        // A swing that wasn't aimed at anything still connects with a mech right in front.
        if (victim == null && !cannon) {
            for (Mech other : all()) {
                Vec3 to = other.body.position().subtract(body.position());
                if (other != attacker && other.respawnAt == 0 && other.body.level() == level
                        && to.length() < weapon.range() && to.multiply(1, 0, 1).normalize().dot(look(body)) > 0.6) {
                    victim = other;
                    at = other.body.position().add(0, other.body.getBbHeight() * 0.55, 0);
                    break;
                }
            }
        }
        if (cannon) {
            Vec3 stop = at != null ? at : end;
            for (double d = 2; d < eye.distanceTo(stop); d += 0.8) {
                Vec3 p = eye.add(stop.subtract(eye).normalize().scale(d));
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y - 0.4, p.z, 2, 0.05, 0.05, 0.05, 0);
            }
            sound(body, SoundEvents.GENERIC_EXPLODE.value(), 1.8f);
        } else {
            sound(body, SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f);
        }
        if (victim == null) {
            return;
        }
        if (Eternal.in(victim.body)) {
            return;
        }
        int part = victim.state.partAt((at.y - victim.body.getY()) / victim.body.getBbHeight(), sideOf(victim, at));
        apply(attacker, victim, victim.state.damage(part, weapon.damage()), at);
        if (!cannon) {
            push(victim.body, look(body).scale(arm == MechParts.LEFT_ARM && weapon.damage() < 10 ? 0.9 : 0.6)
                    .add(0, 0.2, 0));
        }
    }

    /** How far the point is towards the mech's own right, in body widths. */
    private static double sideOf(Mech mech, Vec3 point) {
        double yaw = Math.toRadians(mech.body.getYRot());
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        return point.subtract(mech.body.position()).dot(right) / mech.body.getBbWidth();
    }

    private static void rip(Mech attacker) {
        boolean anyArm = attacker.state.has(MechParts.LEFT_ARM) || attacker.state.has(MechParts.RIGHT_ARM);
        if (!anyArm || now < attacker.readyAt[RIP]) {
            return;
        }
        Mech victim = null;
        for (Mech other : all()) {
            if (other == attacker || other.respawnAt != 0 || other.body.level() != attacker.body.level()) {
                continue;
            }
            Vec3 to = other.body.position().subtract(attacker.body.position());
            if (to.length() < 4.5 && to.multiply(1, 0, 1).normalize().dot(look(attacker.body)) > 0.4
                    && (victim == null || to.length() < victim.body.distanceTo(attacker.body))) {
                victim = other;
            }
        }
        if (victim == null) {
            return;
        }
        if (Eternal.in(victim.body)) {
            return;
        }
        MechState.Damage damage = victim.state.rip();
        if (damage == null) {
            message(attacker, "No arms left to grab");
            return;
        }
        attacker.readyAt[RIP] = now + RIP_COOLDOWN;
        sound(victim.body, SoundEvents.ANVIL_LAND, 1.6f);
        Vec3 shoulder = victim.body.position().add(0, victim.body.getBbHeight() * 0.65, 0);
        ((ServerLevel) victim.body.level()).sendParticles(ParticleTypes.ELECTRIC_SPARK, shoulder.x, shoulder.y,
                shoulder.z, 25, 0.5, 0.3, 0.5, 0.3);
        if (damage.result() != MechState.Result.ARM_LOST) {
            int count = victim.state.yanks(damage.part());
            message(attacker, "YANK " + count + "/" + MechState.YANKS_TO_BREAK);
            message(victim, "Your arm is being pulled off! " + count + "/" + MechState.YANKS_TO_BREAK);
            // Both machines lurch towards each other.
            push(victim.body, look(attacker.body).scale(-0.35).add(0, 0.15, 0));
        }
        apply(attacker, victim, damage, shoulder);
    }

    private static void apply(Mech attacker, Mech victim, MechState.Damage damage, Vec3 at) {
        ServerLevel level = (ServerLevel) victim.body.level();
        level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 12, 0.2, 0.2, 0.2, 0.2);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()),
                at.x, at.y, at.z, 14, 0.2, 0.2, 0.2, 0.1);
        sound(victim.body, SoundEvents.IRON_GOLEM_HURT, 0.8f);
        String name = SLOT_NAMES[damage.part()].toLowerCase();
        switch (damage.result()) {
            case ARM_LOST -> {
                tearOff(victim, damage.part(), attacker);
                reward(attacker, 15);
                message(attacker, "You took their " + name + "!");
                message(victim, "Your " + name + " is gone!");
            }
            case BROKEN -> {
                message(victim, "Your " + name + (damage.part() == HEAD ? " is destroyed: sensors down" : " are wrecked"));
                if (damage.part() == HEAD && victim.body instanceof ServerPlayer) {
                    victim.body.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false, false));
                }
                fit(victim);
            }
            case DESTROYED -> destroy(attacker, victim);
            case HIT -> {
            }
        }
        broadcast(victim);
    }

    /** The arm flies off and lies where it lands for a while. */
    private static void tearOff(Mech victim, int arm, Mech attacker) {
        ServerLevel level = (ServerLevel) victim.body.level();
        Vec3 shoulder = victim.body.position().add(0, victim.body.getBbHeight() * 0.7, 0);
        Vec3 toward = attacker.body.position().subtract(victim.body.position()).multiply(1, 0, 1).normalize();
        Vec3 landing = victim.body.position().add(toward.scale(2)).add(arm == MechParts.LEFT_ARM ? 0.8 : -0.8, 0, 0);
        var upper = Props.block(level, shoulder, Blocks.IRON_BLOCK, 0f, 0.5f, 0.45f, 1.3f);
        var hand = Props.block(level, shoulder.add(0, 0, 0.8), Blocks.POLISHED_DEEPSLATE, 0f, 0.6f, 0.55f, 0.5f);
        upper.setPos(landing);
        hand.setPos(landing.add(0, 0, 0.8));
        DEBRIS.add(new Debris(upper, now + 200));
        DEBRIS.add(new Debris(hand, now + 200));
        level.sendParticles(ParticleTypes.LAVA, shoulder.x, shoulder.y, shoulder.z, 20, 0.3, 0.3, 0.3, 0);
        sound(victim.body, SoundEvents.ITEM_BREAK.value(), 0.5f);
    }

    private static void destroy(Mech attacker, Mech victim) {
        ServerLevel level = (ServerLevel) victim.body.level();
        Vec3 pos = victim.body.position();
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, pos.x, pos.y + 1.5, pos.z, 3, 0.5, 0.5, 0.5, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, pos.x, pos.y + 1, pos.z, 80, 0.8, 1, 0.8, 0.05);
        sound(victim.body, SoundEvents.GENERIC_EXPLODE.value(), 0.6f);
        reward(attacker, 40);
        if (attacker.body instanceof ServerPlayer winner) {
            SaveData.of(winner.getUUID()).mechKills++;
            say(winner, "MECH DESTROYED  +40 scrap");
        }
        victim.respawnAt = now + 60;
        if (victim.body instanceof ServerPlayer loser) {
            say(loser, "Your mech was destroyed. Rebuilding...");
        }
    }

    private static void reward(Mech mech, int scrap) {
        if (mech.body instanceof ServerPlayer player) {
            SaveData.of(player.getUUID()).scrap += scrap;
            sendHangar(player, false);
        }
    }

    /** Somewhere on the ring round the middle with room for a mech to stand. */
    private static Vec3 spawnPoint(ServerLevel level) {
        BlockPos c = Games.MECH_CENTER;
        for (int tries = 0; tries < 40; tries++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 spot = new Vec3(c.getX() + 0.5 + Math.cos(angle) * 25, c.getY() + 1,
                    c.getZ() + 0.5 + Math.sin(angle) * 25);
            if (level.noCollision(new AABB(spot.x - 1.5, spot.y, spot.z - 1.5, spot.x + 1.5, spot.y + 4,
                    spot.z + 1.5))) {
                return spot;
            }
        }
        return new Vec3(c.getX() + 0.5, c.getY() + 1, c.getZ() - 13.5);
    }

    private static void spawnDrone(ServerLevel level) {
        Mannequin body = EntityType.MANNEQUIN.create(level, EntitySpawnReason.TRIGGERED);
        ((MannequinInvoker) body).rovia$setHideDescription(true);
        body.setCustomName(Component.literal("Drone"));
        body.setCustomNameVisible(true);
        body.setPos(spawnPoint(level));
        Props.adopt(level, body);
        Mech drone = new Mech();
        drone.body = body;
        drone.state = new MechState(new int[] {RANDOM.nextInt(3), RANDOM.nextInt(2), RANDOM.nextInt(2),
            RANDOM.nextInt(2), 0, 0, 1 + RANDOM.nextInt(7)});
        fit(drone);
        DRONE_MECHS.add(drone);
        broadcast(drone);
    }

    private static void removeDrones() {
        for (Mech drone : DRONE_MECHS) {
            broadcastGone(drone.body);
            drone.body.discard();
        }
        DRONE_MECHS.clear();
    }

    /** Walks up to the nearest pilot and swings. Slower than a player, so it can be kited. */
    private static void think(Mech drone) {
        LivingEntity body = drone.body;
        Mech target = null;
        for (Mech pilot : PILOTS.values()) {
            if (pilot.respawnAt == 0 && now >= pilot.safeUntil && pilot.body.level() == body.level()
                    && (target == null || body.distanceTo(pilot.body) < body.distanceTo(target.body))) {
                target = pilot;
            }
        }
        Vec3 velocity = body.getDeltaMovement();
        double forward = 0;
        Vec3 to = Vec3.ZERO;
        if (target != null) {
            to = target.body.position().subtract(body.position());
            float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
            body.setYRot(yaw);
            body.setYHeadRot(yaw);
            body.setYBodyRot(yaw);
            body.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
            forward = to.horizontalDistance() > 3 ? 0.14 * (1 + drone.state.speedBonus()) : 0;
        }
        Vec3 walk = to.multiply(1, 0, 1).normalize().scale(forward);
        // Knockback dies away; gravity pulls; walls are hopped.
        double vy = body.onGround() && body.horizontalCollision ? 0.55 : velocity.y - 0.08;
        Vec3 move = new Vec3(velocity.x * 0.7 + walk.x, vy, velocity.z * 0.7 + walk.z);
        body.setDeltaMovement(move);
        body.move(MoverType.SELF, move);
        // Drones grab for arms too, slowly enough to be punished for it.
        if (target != null && to.length() < 3.5 && now % 100 == 60 && RANDOM.nextInt(3) == 0) {
            rip(drone);
        }
        if (target != null && to.length() < 3.8 && now % 36 == 0) {
            int arm = now % 72 == 0 ? MechParts.LEFT_ARM : MechParts.RIGHT_ARM;
            // Each swing picks a spot between the knees and the head.
            Vec3 spot = target.body.position()
                    .add(0, target.body.getBbHeight() * (0.2 + RANDOM.nextDouble() * 0.75), 0)
                    .subtract(body.getEyePosition());
            body.setXRot((float) -Math.toDegrees(Math.atan2(spot.y, spot.horizontalDistance())));
            strike(drone, arm == MechParts.LEFT_ARM ? LEFT : RIGHT, arm);
        }
    }

    static void tick(MinecraftServer server) {
        now++;
        DEBRIS.removeIf(d -> {
            if (now >= d.until()) {
                d.entity().discard();
                return true;
            }
            return false;
        });
        if (PILOTS.isEmpty()) {
            return;
        }
        ServerLevel level = server.overworld();
        if (!level.isPositionEntityTicking(Games.MECH_CENTER)) {
            return;
        }
        if (DRONE_MECHS.size() < DRONES && now >= nextDroneAt) {
            nextDroneAt = now + 100;
            spawnDrone(level);
        }
        for (Mech drone : List.copyOf(DRONE_MECHS)) {
            if (drone.respawnAt == 0) {
                think(drone);
            } else if (now >= drone.respawnAt) {
                broadcastGone(drone.body);
                drone.body.discard();
                DRONE_MECHS.remove(drone);
                nextDroneAt = now + 100;
            }
        }
        for (Mech mech : all()) {
            if (mech.respawnAt != 0 && now >= mech.respawnAt && mech.body instanceof ServerPlayer player) {
                mech.respawnAt = 0;
                mech.safeUntil = now + GRACE;
                mech.state.repair();
                fit(mech);
                Vec3 spawn = spawnPoint(level);
                Games.teleport(player, level, spawn.x, spawn.y, spawn.z);
                broadcast(mech);
            }
            // Badly damaged mechs smoke.
            if (now % 10 == 0 && mech.state.fraction(CORE) < 0.4f) {
                level.sendParticles(ParticleTypes.LARGE_SMOKE, mech.body.getX(), mech.body.getY() + 1.8,
                        mech.body.getZ(), 3, 0.2, 0.2, 0.2, 0.01);
            }
            if (now % 20 == 0) {
                mech.state.regenerate();
                broadcast(mech);
            }
        }
        if (now % 5 == 0) {
            // Vanilla effects can be cleared (by milk, say), and new viewers need the picture.
            for (Mech mech : PILOTS.values()) {
                if (!mech.body.hasEffect(MobEffects.INVISIBILITY)) {
                    fit(mech);
                }
            }
        }
    }

    private static MechPayload payload(Mech mech) {
        return new MechPayload(mech.body.getId(), MechPayload.pack(mech.state.loadout()), mech.state.damageBits());
    }

    private static void broadcast(Mech mech) {
        MechPayload payload = payload(mech);
        ((ServerLevel) mech.body.level()).players().forEach(viewer -> send(viewer, payload));
    }

    private static void broadcastGone(LivingEntity body) {
        MechPayload gone = new MechPayload(body.getId(), -1, 0);
        ((ServerLevel) body.level()).getServer().getPlayerList().getPlayers().forEach(viewer -> send(viewer, gone));
    }

    private static void send(ServerPlayer viewer, MechPayload payload) {
        if (ServerPlayNetworking.canSend(viewer, MechPayload.TYPE)) {
            ServerPlayNetworking.send(viewer, payload);
        }
    }

    static void clear() {
        removeDrones();
        DEBRIS.forEach(d -> d.entity().discard());
        DEBRIS.clear();
        PILOTS.clear();
        nextDroneAt = 0;
    }

    private static Vec3 look(LivingEntity body) {
        return body.getLookAngle().multiply(1, 0, 1).normalize();
    }

    private static void push(LivingEntity body, Vec3 velocity) {
        body.setDeltaMovement(velocity);
        body.hurtMarked = true;
    }

    private static void sound(LivingEntity at, SoundEvent sound, float pitch) {
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, 1f, pitch);
    }

    private static void message(Mech mech, String text) {
        if (mech.body instanceof ServerPlayer player) {
            say(player, text);
        }
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
    }

    private MechBattles() {}
}
