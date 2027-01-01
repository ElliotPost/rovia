package dev.rovia.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.rovia.client.MechClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A pilot sees the mech's arms where their own hands would be. */
@Mixin(ItemInHandRenderer.class)
public abstract class MechHandsMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void rovia$mechArms(float partialTick, PoseStack pose, SubmitNodeCollector out, LocalPlayer player,
                                int light, CallbackInfo ci) {
        if (MechClient.piloting()) {
            MechClient.drawArms(partialTick, pose, out, player, light);
            // The method we're replacing also flushes what was submitted, so that falls to us.
            Minecraft client = Minecraft.getInstance();
            client.gameRenderer.getFeatureRenderDispatcher().renderAllFeatures();
            client.renderBuffers().bufferSource().endBatch();
            ci.cancel();
        }
    }
}
