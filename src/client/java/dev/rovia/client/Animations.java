package dev.rovia.client;

import dev.rovia.core.Animation;
import dev.rovia.net.AnimationPayload;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

/** Which players are animating, and the local player's cutscene camera. */
public final class Animations {
    private record Playing(Animation animation, long startTick) {}

    /** Camera position around the caster: angle from their facing, distance and height. */
    public record Shot(Vec3 position, Vec3 target) {}

    private static final Map<Integer, Playing> PLAYING = new HashMap<>();
    private static long ticks;
    private static Playing cutscene;
    private static Vec3 origin;
    private static float originYaw;
    private static CameraType previousCamera;

    static void start(Minecraft client, AnimationPayload payload) {
        Playing playing = new Playing(Animation.values()[payload.animation()], ticks);
        PLAYING.put(payload.entityId(), playing);
        if (client.player != null && client.player.getId() == payload.entityId()) {
            if (cutscene == null) {
                previousCamera = client.options.getCameraType();
            }
            cutscene = playing;
            origin = client.player.position();
            originYaw = client.player.getYRot();
            client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
    }

    static void tick(Minecraft client) {
        if (client.isPaused()) {
            return;
        }
        ticks++;
        PLAYING.values().removeIf(p -> ticks - p.startTick > p.animation.ticks);
        if (cutscene != null && ticks - cutscene.startTick > cutscene.animation.ticks) {
            endCutscene(client);
        }
    }

    static void clear(Minecraft client) {
        PLAYING.clear();
        endCutscene(client);
    }

    private static void endCutscene(Minecraft client) {
        if (cutscene != null) {
            cutscene = null;
            client.options.setCameraType(previousCamera);
        }
    }

    public static Animation cutscene() {
        return cutscene == null ? null : cutscene.animation;
    }

    /** The pose of this entity right now, or null if it is not animating. */
    public static float[] pose(int entityId, float partialTick) {
        Playing playing = PLAYING.get(entityId);
        return playing == null ? null : playing.animation.pose(ticks - playing.startTick + partialTick);
    }

    /** Where the cutscene camera is, or null outside a cutscene. */
    public static Shot shot(float partialTick) {
        if (cutscene == null) {
            return null;
        }
        float t = ticks - cutscene.startTick + partialTick;
        Vec3 chest = origin.add(0, 1.3, 0);
        if (cutscene.animation == Animation.BAN_HAMMER) {
            // Side on, wide enough to see the hammer fall.
            Vec3 middle = around(0, 3, 1.5);
            return new Shot(around(75 - t * 0.4f, 12, 4).add(around(0, 3, 0).subtract(origin)), middle.add(0, t < 18 ? 2 : 0, 0));
        }
        if (cutscene.animation != Animation.SHUTDOWN) {
            // Over the shoulder and to one side: the pose up close, the targets ahead.
            return new Shot(around(125 - t, 6, 2.8), around(0, 2.5f, 1.2));
        }
        if (t < 45) {
            // Slow circle around the caster, starting in front.
            return new Shot(around(t * 3, 4, 1.8), chest);
        }
        if (t < 80) {
            // Low angle looking up while the charge builds.
            return new Shot(around(20, 3.5f - (t - 45) / 25, 0.4), chest.add(0, 0.6, 0));
        }
        // Pull back high to see everything go.
        float out = Math.min(1f, (t - 80) / 20f);
        return new Shot(around(180 + (t - 80) / 2, 6 + 10 * out, 4 + 7 * out), around(0, 4, 0.5));
    }

    private static Vec3 around(float degrees, float distance, double height) {
        double yaw = Math.toRadians(originYaw + degrees);
        return origin.add(-Math.sin(yaw) * distance, height, Math.cos(yaw) * distance);
    }

    static void drawCutscene(GuiGraphics graphics) {
        if (cutscene == null) {
            return;
        }
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int bar = height / 8;
        graphics.fill(0, 0, width, bar, 0xFF000000);
        graphics.fill(0, height - bar, width, height, 0xFF000000);
        long t = ticks - cutscene.startTick;
        // The caption arrives with the impact.
        long impact = cutscene.animation.impact;
        if (t >= impact) {
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(width / 2f, bar + 8f);
            pose.scale(3f, 3f);
            graphics.drawCenteredString(Minecraft.getInstance().font, cutscene.animation.caption, 0, 0, 0xFFFF4040);
            pose.popMatrix();
        }
        if (t < 2 || t >= impact && t < impact + 2) {
            graphics.fill(0, 0, width, height, 0x90FFFFFF);
        }
    }

    private Animations() {}
}
