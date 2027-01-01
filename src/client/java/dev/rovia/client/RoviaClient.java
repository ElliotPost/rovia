package dev.rovia.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.rovia.Rovia;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import dev.rovia.net.JoinPayload;
import dev.rovia.game.GameBook;
import dev.rovia.net.ActionPayload;
import dev.rovia.net.AnimationPayload;
import dev.rovia.net.StatePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

public final class RoviaClient implements ClientModInitializer {
    private static final int SLOTS = 4;

    private StatePayload state = StatePayload.NONE;
    private int slot = -1;
    private boolean wasBlocking;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(Rovia.id("battlegrounds"));
        KeyMapping ultimate = key(category, "ultimate", GLFW.GLFW_KEY_G);
        KeyMapping dash = key(category, "dash", GLFW.GLFW_KEY_R);
        KeyMapping block = key(category, "block", GLFW.GLFW_KEY_LEFT_ALT);

        // The hub takes the title screen's place.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.screen instanceof TitleScreen && client.getOverlay() == null && !HubScreen.classic) {
                client.setScreen(new HubScreen());
            }
        });
        // Picking a game on the hub joins it as soon as the world is up.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (HubScreen.pending != null) {
                String command = HubScreen.pending;
                HubScreen.pending = null;
                client.execute(() -> ClientPlayNetworking.send(new JoinPayload(command, -1)));
            }
        });
        MechClient.register(category);
        // Right clicking the book opens the game list.
        UseItemCallback.EVENT.register((player, level, hand) -> openBook(player, level, hand));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> openBook(player, level, hand));
        ClientPlayNetworking.registerGlobalReceiver(dev.rovia.net.EternalPayload.TYPE, (payload, context) ->
                GamesScreen.eternalChanged(payload.on(), context.client().screen));
        ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (payload, context) -> state = payload);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            state = StatePayload.NONE;
            client.execute(() -> Animations.clear(client));
        });
        ClientPlayNetworking.registerGlobalReceiver(AnimationPayload.TYPE,
                (payload, context) -> Animations.start(context.client(), payload));
        ClientTickEvents.END_CLIENT_TICK.register(Animations::tick);
        HudElementRegistry.addLast(Rovia.id("cutscene"), (graphics, delta) -> Animations.drawCutscene(graphics));
        HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, vanilla -> (graphics, delta) -> {
            if (Animations.cutscene() != null || MechClient.piloting()) {
                return;
            }
            if (state.fighter() < 0) {
                vanilla.render(graphics, delta);
            } else {
                FighterHotbar.render(graphics, state, Math.max(0, slot));
            }
        });

        for (var bar : List.of(VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR,
                VanillaHudElements.ARMOR_BAR, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL)) {
            HudElementRegistry.replaceElement(bar, vanilla -> (graphics, delta) -> {
                if (!MechClient.piloting()) {
                    vanilla.render(graphics, delta);
                }
            });
        }

        // Start of tick: ahead of vanilla's own key handling, so these clicks can be taken over.
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.player == null || state.fighter() < 0) {
                slot = -1;
                wasBlocking = false;
                return;
            }
            if (Animations.cutscene() != null) {
                // Hold still until the cutscene ends.
                KeyMapping.releaseAll();
                for (KeyMapping hotbar : client.options.keyHotbarSlots) {
                    while (hotbar.consumeClick()) {}
                }
                while (client.options.keyAttack.consumeClick() || ultimate.consumeClick() || dash.consumeClick()) {}
                client.player.getInventory().setSelectedSlot(Math.max(0, slot));
                return;
            }
            useSlots(client);
            if (state.carrying()) {
                boolean thrown = false;
                while (client.options.keyAttack.consumeClick()) {
                    thrown = true;
                }
                if (thrown && client.screen == null) {
                    send(ActionPayload.THROW);
                }
            }
            while (ultimate.consumeClick()) {
                send(ActionPayload.ULTIMATE);
            }
            while (dash.consumeClick()) {
                send(ActionPayload.DASH);
            }
            if (block.isDown() != wasBlocking) {
                wasBlocking = block.isDown();
                send(wasBlocking ? ActionPayload.BLOCK_ON : ActionPayload.BLOCK_OFF);
            }
        });
    }

    private static InteractionResult openBook(Player player, Level level, InteractionHand hand) {
        if (level.isClientSide() && GameBook.is(player.getItemInHand(hand))) {
            Minecraft.getInstance().setScreen(new GamesScreen());
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    /** Only four slots exist while fighting, and switching to one uses its move. */
    private void useSlots(Minecraft client) {
        Inventory inventory = client.player.getInventory();
        if (slot < 0) {
            // Just joined: settle on the first slot without using a move.
            slot = 0;
            inventory.setSelectedSlot(0);
        }
        int pressed = -1;
        for (int i = 0; i < client.options.keyHotbarSlots.length; i++) {
            while (client.options.keyHotbarSlots[i].consumeClick()) {
                if (i < SLOTS) {
                    pressed = i;
                } else if (i == GameBook.SLOT) {
                    client.setScreen(new GamesScreen());
                }
            }
        }
        int selected = inventory.getSelectedSlot();
        if (pressed < 0 && selected != slot) {
            // Scrolled: wrap around inside the four slots.
            int step = Math.floorMod(selected - slot, 9) <= 4 ? 1 : -1;
            pressed = Math.floorMod(slot + step, SLOTS);
        }
        if (pressed >= 0) {
            slot = pressed;
            send(pressed);
        }
        inventory.setSelectedSlot(slot);
    }

    private static void send(int action) {
        ClientPlayNetworking.send(new ActionPayload(action));
    }

    private static KeyMapping key(KeyMapping.Category category, String name, int code) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.rovia." + name, InputConstants.Type.KEYSYM, code, category));
    }
}
