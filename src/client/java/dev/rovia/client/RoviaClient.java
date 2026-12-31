package dev.rovia.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.rovia.Rovia;
import dev.rovia.net.ActionPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

public final class RoviaClient implements ClientModInitializer {
    private boolean wasBlocking;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(Rovia.id("battlegrounds"));
        // Indexes match the action numbers in ActionPayload.
        KeyMapping[] keys = {
            key(category, "move1", GLFW.GLFW_KEY_Z),
            key(category, "move2", GLFW.GLFW_KEY_X),
            key(category, "move3", GLFW.GLFW_KEY_C),
            key(category, "move4", GLFW.GLFW_KEY_V),
            key(category, "ultimate", GLFW.GLFW_KEY_G),
            key(category, "dash", GLFW.GLFW_KEY_R),
        };
        KeyMapping block = key(category, "block", GLFW.GLFW_KEY_LEFT_ALT);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || !ClientPlayNetworking.canSend(ActionPayload.TYPE)) {
                wasBlocking = false;
                return;
            }
            for (int action = 0; action < keys.length; action++) {
                while (keys[action].consumeClick()) {
                    ClientPlayNetworking.send(new ActionPayload(action));
                }
            }
            if (block.isDown() != wasBlocking) {
                wasBlocking = block.isDown();
                ClientPlayNetworking.send(new ActionPayload(
                        wasBlocking ? ActionPayload.BLOCK_ON : ActionPayload.BLOCK_OFF));
            }
        });
    }

    private static KeyMapping key(KeyMapping.Category category, String name, int code) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.rovia." + name, InputConstants.Type.KEYSYM, code, category));
    }
}
