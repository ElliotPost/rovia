package dev.rovia.client;

import static dev.rovia.core.MechParts.*;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.player.LocalPlayer;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.rovia.net.ActionPayload;
import dev.rovia.net.HangarPayload;
import dev.rovia.net.MechPayload;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import org.lwjgl.glfw.GLFW;

/** Mech state on the client: what to draw, the pilot's controls and the damage display. */
public final class MechClient {
    private static final Map<Integer, MechPayload> MECHS = new HashMap<>();
    static HangarPayload hangar = new HangarPayload(0, 0, 0, false);
    private static CameraType cameraBefore;

    static MechPayload mech(int entityId) {
        return MECHS.get(entityId);
    }

    public static boolean piloting() {
        Minecraft client = Minecraft.getInstance();
        return client.player != null && MECHS.containsKey(client.player.getId());
    }

    static void register(KeyMapping.Category category) {
        KeyMapping rip = key(category, "rip", GLFW.GLFW_KEY_G);
        KeyMapping boost = key(category, "boost", GLFW.GLFW_KEY_R);
        KeyMapping openHangar = key(category, "hangar", GLFW.GLFW_KEY_H);

        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new MechLayer(avatar));
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(MechPayload.TYPE, (payload, context) -> {
            if (payload.loadout() < 0) {
                MECHS.remove(payload.entityId());
            } else {
                MECHS.put(payload.entityId(), payload);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(HangarPayload.TYPE, (payload, context) -> {
            hangar = payload;
            if (payload.open()) {
                context.client().setScreen(new HangarScreen());
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            MECHS.clear();
            restoreCamera(client);
        }));
        HudElementRegistry.addLast(dev.rovia.Rovia.id("mech"), (graphics, delta) -> drawHud(graphics));

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (!piloting()) {
                restoreCamera(client);
                return;
            }
            // A mech is flown from its cockpit.
            if (cameraBefore == null) {
                cameraBefore = client.options.getCameraType();
            }
            client.options.setCameraType(CameraType.FIRST_PERSON);
            boolean left = false;
            boolean right = false;
            while (client.options.keyAttack.consumeClick()) {
                left = true;
            }
            while (client.options.keyUse.consumeClick()) {
                right = true;
            }
            if (client.screen == null) {
                // Holding a button keeps swinging; the server enforces the cooldown.
                // Left button, right arm; right button, left arm.
                if (left || client.options.keyAttack.isDown()) {
                    send(ActionPayload.MECH_RIGHT);
                }
                if (right || client.options.keyUse.isDown()) {
                    send(ActionPayload.MECH_LEFT);
                }
                client.options.keyAttack.setDown(false);
            }
            while (client.options.keyHotbarSlots[dev.rovia.game.GameBook.SLOT].consumeClick()) {
                client.setScreen(new GamesScreen());
            }
            while (rip.consumeClick()) {
                send(ActionPayload.MECH_RIP);
            }
            while (boost.consumeClick()) {
                send(ActionPayload.MECH_BOOST);
            }
            while (openHangar.consumeClick()) {
                send(ActionPayload.MECH_HANGAR);
            }
        });
    }

    private static void restoreCamera(Minecraft client) {
        if (cameraBefore != null) {
            client.options.setCameraType(cameraBefore);
            cameraBefore = null;
        }
    }

    public static boolean marks(Entity entity) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || entity == client.player || !MECHS.containsKey(entity.getId())) {
            return false;
        }
        MechPayload own = MECHS.get(client.player.getId());
        return own != null && own.part(HEAD) == 2 && (own.damage() >> (HEAD * 2) & 3) != 3;
    }

    public static void drawArms(float partialTick, PoseStack pose, SubmitNodeCollector out, LocalPlayer player,
                                int light) {
        MechPayload mech = MECHS.get(player.getId());
        if (mech == null) {
            return;
        }
        float swing = (float) Math.sin(player.getAttackAnim(partialTick) * Math.PI);
        boolean right = player.swingingArm != InteractionHand.OFF_HAND;
        MechLayer.viewArm(pose, out, light, mech, RIGHT_ARM, right ? swing : 0);
        MechLayer.viewArm(pose, out, light, mech, LEFT_ARM, right ? 0 : swing);
    }

    static void send(int action) {
        if (ClientPlayNetworking.canSend(ActionPayload.TYPE)) {
            ClientPlayNetworking.send(new ActionPayload(action));
        }
    }

    private static KeyMapping key(KeyMapping.Category category, String name, int code) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.rovia." + name, InputConstants.Type.KEYSYM, code, category));
    }

    /** A small picture of your mech, each part coloured by its health. */
    private static void drawHud(GuiGraphics graphics) {
        Minecraft client = Minecraft.getInstance();
        if (!piloting()) {
            return;
        }
        MechPayload mech = MECHS.get(client.player.getId());
        cockpit(graphics);
        // Top left, out of the way of the arms.
        int x = 10;
        int y = 14;
        Ui.card(graphics, x, y, 118, 84, 0xD012131A);
        graphics.drawString(client.font, "FRAME STATUS", x + 7, y + 6, Ui.ACCENT_SOFT);
        piece(graphics, mech, HEAD, x + 22, y + 19, 10, 10);
        piece(graphics, mech, CORE, x + 19, y + 31, 16, 22);
        // As seen from the cockpit: left arm on the left.
        piece(graphics, mech, LEFT_ARM, x + 9, y + 31, 8, 24);
        piece(graphics, mech, RIGHT_ARM, x + 37, y + 31, 8, 24);
        piece(graphics, mech, LEGS, x + 19, y + 55, 7, 23);
        piece(graphics, mech, LEGS, x + 28, y + 55, 7, 23);
        // A white notch for every yank an arm has taken.
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < (mech.damage() >> (10 + side * 2) & 3); i++) {
                graphics.fill(x + (side == 0 ? 10 : 38), y + 33 + i * 4, x + (side == 0 ? 16 : 44), y + 35 + i * 4,
                        0xFFFFFFFF);
            }
        }
        graphics.drawString(client.font, "Scrap", x + 54, y + 22, Ui.MUTED);
        graphics.drawString(client.font, String.valueOf(hangar.scrap()), x + 54, y + 33, Ui.GOLD);
        graphics.drawString(client.font, "H hangar", x + 54, y + 50, Ui.MUTED);
        graphics.drawString(client.font, "G yank arm", x + 54, y + 61, Ui.MUTED);
    }

    /** The frame of the canopy round the edge of the view. */
    private static void cockpit(GuiGraphics graphics) {
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        int frame = 0xF01A1D22;
        int trim = 0xFFE8862A;
        graphics.fill(0, 0, w, 7, frame);
        graphics.fill(0, 7, w, 8, trim);
        graphics.fill(0, 0, 7, h, frame);
        graphics.fill(w - 7, 0, w, h, frame);
        // Slanted corner struts, drawn as a staircase.
        for (int i = 0; i < 22; i++) {
            int reach = 44 - i * 2;
            graphics.fill(7, 8 + i * 2, 7 + reach, 10 + i * 2, frame);
            graphics.fill(w - 7 - reach, 8 + i * 2, w - 7, 10 + i * 2, frame);
        }
        graphics.fill(w / 2 - 40, 8, w / 2 + 40, 11, frame);
        graphics.fill(w / 2 - 18, 11, w / 2 + 18, 12, trim);
    }

    private static void piece(GuiGraphics graphics, MechPayload mech, int part, int x, int y, int w, int h) {
        int[] colours = {0xFF5DDC8A, 0xFFF2C94C, 0xFFEB5757, 0xFF33353F};
        graphics.fill(x, y, x + w, y + h, colours[mech.damage() >> (part * 2) & 3]);
    }

    private MechClient() {}
}
