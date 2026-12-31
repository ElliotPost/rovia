package dev.rovia.client.mixin;

import dev.rovia.core.LoadingArt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Paints over the vanilla loading screen, keeping its timing and fades. */
@Mixin(LoadingOverlay.class)
public abstract class LoadingOverlayMixin {
    @Shadow @Final private boolean fadeIn;
    @Shadow private long fadeOutStart;
    @Shadow private long fadeInStart;

    @Inject(method = "render", at = @At("TAIL"))
    private void rovia$draw(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        long now = Util.getMillis();
        float alpha = 1f;
        if (fadeOutStart > -1L) {
            alpha = 1f - Mth.clamp((now - fadeOutStart) / 1000f - 1f, 0f, 1f);
        } else if (fadeIn && fadeInStart > -1L) {
            alpha = Mth.clamp((now - fadeInStart) / 500f, 0f, 1f);
        }
        graphics.nextStratum();
        LoadingArt.draw(graphics::fill, graphics.guiWidth(), graphics.guiHeight(), now, alpha);
    }
}
