package dev.rovia.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The things that come with a warning. One at a time: each asks for a different answer. */
final class HallsThreats {
    enum Type {
        TIDE(3, "The black tide is rising... GET OFF THE FLOOR", SoundEvents.WARDEN_HEARTBEAT,
                "The tide took your legs."),
        TROLLEY(5, "A bell! The runaway trolley... GET OFF THE RED RUG", SoundEvents.BELL_BLOCK,
                "The trolley ran you down."),
        MOTH(8, "Wings beat in the dark... SNEAK to shutter your lantern", SoundEvents.PHANTOM_FLAP,
                "The moth found your light."),
        USHER(11, "Slow footsteps... STAND IN A WARDROBE", SoundEvents.ARMOR_STAND_HIT,
                "The Usher showed you out."),
        LISTENER(15, "Wet breathing... HOLD COMPLETELY STILL", SoundEvents.WARDEN_SNIFF,
                "The Listener heard you."),
        SNUFFER(20, "Cold on your neck... TURN AND LOOK BEHIND YOU", SoundEvents.VEX_AMBIENT,
                "The Snuffer pinched your flame.");

        final int fromRoom;
        final String warning;
        final SoundEvent sound;
        final String caught;

        Type(int fromRoom, String warning, SoundEvent sound, String caught) {
            this.fromRoom = fromRoom;
            this.warning = warning;
            this.sound = sound;
            this.caught = caught;
        }
    }

    private static final Random RANDOM = new Random();

    private final Type type;
    private final long start;
    private final long strikeAt;
    private final HallsRooms.Room room;
    private final List<Entity> body = new ArrayList<>();
    private final Map<UUID, Vec3> heard = new HashMap<>();
    private Vec3 position;
    private UUID followed;
    private boolean repelled;
    private Type last;

    HallsThreats(ServerLevel level, HallsRooms.Room room, Type type, long now, int warningTicks,
            List<ServerPlayer> players) {
        this.type = type;
        this.room = room;
        this.start = now;
        this.strikeAt = now + warningTicks;
        ServerPlayer victim = players.get(RANDOM.nextInt(players.size()));
        double floor = Games.HALLS_START.getY() + 1;
        double middle = Games.HALLS_START.getZ() + 0.5;
        switch (type) {
            case SNUFFER -> {
                followed = victim.getUUID();
                Vec3 behind = victim.getLookAngle().multiply(1, 0, 1).normalize().scale(-6);
                position = victim.position().add(behind).add(0, 1.2, 0);
                part(level, Blocks.BLACK_CONCRETE, 0f, 0.5f, 0.7f, 0.5f);
                part(level, Blocks.SHROOMLIGHT, 0.45f, 0.12f, 0.12f, 0.55f);
            }
            case TROLLEY -> {
                position = new Vec3(room.x0 + 1.5, floor, middle);
                part(level, Blocks.IRON_BLOCK, 0.4f, 1.8f, 0.9f, 2.2f);
                part(level, Blocks.SHROOMLIGHT, 1.3f, 0.6f, 0.5f, 0.6f);
                part(level, Blocks.COAL_BLOCK, 0f, 2f, 0.45f, 2.4f);
            }
            case USHER -> {
                position = new Vec3(room.x0 + 1.5, floor, middle);
                part(level, Blocks.BLACK_WOOL, 0f, 0.5f, 3.1f, 0.5f);
                part(level, Blocks.BONE_BLOCK, 3.1f, 0.6f, 0.6f, 0.6f);
                part(level, Blocks.BLACK_WOOL, 1.4f, 0.2f, 1.5f, 1.5f);
            }
            case LISTENER -> {
                position = new Vec3((room.x0 + room.x1) / 2.0, floor, middle);
                part(level, Blocks.SCULK, 0f, 1.2f, 1.4f, 1.2f);
                part(level, Blocks.SCULK_CATALYST, 1.4f, 0.8f, 0.6f, 0.8f);
                part(level, Blocks.OCHRE_FROGLIGHT, 2.1f, 1.4f, 0.12f, 0.2f);
            }
            case MOTH -> {
                position = new Vec3((room.x0 + room.x1) / 2.0, floor + 2.5, middle);
                part(level, Blocks.GRAY_WOOL, 0f, 0.6f, 0.6f, 0.6f);
                part(level, Blocks.LIGHT_GRAY_STAINED_GLASS, 0.3f, 0.3f, 0.08f, 5f);
                part(level, Blocks.REDSTONE_BLOCK, 0.45f, 0.7f, 0.12f, 0.35f);
            }
            default -> position = new Vec3(room.x0 + 1.5, floor, middle);
        }
        sound(level, victim.position(), type.sound, 0.6f);
    }

    Type type() {
        return type;
    }

    private void part(ServerLevel level, Block block, float up, float w, float h, float d) {
        body.add(Props.block(level, position, block, up, w, h, d));
    }

    /** True once it has struck and gone. */
    boolean tick(ServerLevel level, long now, List<ServerPlayer> players, List<ServerPlayer> caught) {
        float progress = Math.min(1f, (now - start) / (float) (strikeAt - start));
        long left = strikeAt - now;
        if (left > 0 && now % 10 == 0) {
            for (ServerPlayer player : players) {
                LanternHalls.say(player, type.warning + "  " + (left / 20 + 1));
                sound(level, player.position(), type.sound, 0.7f + progress * 0.5f);
            }
        }
        // The lamps stutter while something is on its way.
        if (now % 4 == 0) {
            room.lamps.forEach(pos -> level.setBlock(pos, RANDOM.nextInt(3) == 0
                    ? Blocks.AIR.defaultBlockState() : HallsRooms.lamp(), Block.UPDATE_CLIENTS));
        }
        move(level, now, progress, players);
        if (left == 0) {
            for (ServerPlayer player : players) {
                if (!repelled && exposed(player)) {
                    caught.add(player);
                }
            }
        }
        if (type == Type.LISTENER && left == 16) {
            players.forEach(p -> heard.put(p.getUUID(), p.position()));
        }
        if (now < strikeAt + 8) {
            return false;
        }
        discard(level);
        return true;
    }

    private void move(ServerLevel level, long now, float progress, List<ServerPlayer> players) {
        double middle = Games.HALLS_START.getZ() + 0.5;
        switch (type) {
            case TROLLEY, USHER -> {
                // It crosses the room around the moment it strikes.
                double from = room.x0 + 1.5;
                double run = (now - strikeAt + 12) / 24.0;
                if (run >= 0 && run <= 1) {
                    position = new Vec3(from + (room.x1 - 2 - from) * run, position.y, middle);
                }
            }
            case SNUFFER -> {
                for (ServerPlayer player : players) {
                    Vec3 to = position.add(0, 0.4, 0).subtract(player.getEyePosition()).normalize();
                    if (player.getLookAngle().dot(to) > 0.85 && progress > 0.15f) {
                        repelled = true;
                    }
                    if (!repelled && player.getUUID().equals(followed)) {
                        position = position.lerp(player.position().add(0, 1.2, 0), 0.02);
                    }
                }
                if (repelled) {
                    position = position.add(0, 0.25, 0);
                }
            }
            case TIDE -> {
                if (progress > 0.7f) {
                    for (int x = room.x0 + 1; x < room.x1; x += 2) {
                        for (int z = -6; z <= 6; z += 2) {
                            level.sendParticles(ParticleTypes.SQUID_INK, x + 0.5, position.y + 0.2, middle + z,
                                    1, 0.6, 0.1, 0.6, 0.01);
                        }
                    }
                }
            }
            case MOTH -> position = new Vec3(room.x0 + 2 + (room.x1 - room.x0 - 4) * progress,
                    Games.HALLS_START.getY() + 3.5 + Math.sin(now * 0.5) * 0.4, middle);
            default -> {
            }
        }
        body.forEach(part -> part.setPos(position));
    }

    private boolean exposed(ServerPlayer player) {
        return switch (type) {
            case TIDE -> player.getY() < Games.HALLS_START.getY() + 1.4;
            case TROLLEY -> Math.abs(player.getZ() - Games.HALLS_START.getZ() - 0.5) < 1.6;
            case MOTH -> LanternHalls.lit(player);
            case USHER -> !player.level().getBlockState(player.blockPosition().below()).is(Blocks.BLACK_WOOL);
            case LISTENER -> {
                Vec3 before = heard.get(player.getUUID());
                yield before != null && before.distanceTo(player.position()) > 0.2;
            }
            case SNUFFER -> player.getUUID().equals(followed);
        };
    }

    void discard(ServerLevel level) {
        body.forEach(Entity::discard);
        body.clear();
        room.lamps.forEach(pos -> level.setBlock(pos, HallsRooms.lamp(), Block.UPDATE_CLIENTS));
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, net.minecraft.sounds.SoundSource.AMBIENT, 1.2f, pitch);
    }
}
