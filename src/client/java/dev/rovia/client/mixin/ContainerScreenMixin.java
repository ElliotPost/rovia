package dev.rovia.client.mixin;

import dev.rovia.client.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.DispenserScreen;
import net.minecraft.client.gui.screens.inventory.HopperScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Container screens in the Rovia style. Plain storage screens get a whole new panel; screens with
 * progress arrows or previews keep their own art inside an accent frame.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenMixin {
    @Shadow protected int leftPos;
    @Shadow protected int topPos;
    @Shadow @Final protected int imageWidth;
    @Shadow @Final protected int imageHeight;
    @Shadow @Final protected AbstractContainerMenu menu;

    @Inject(method = "renderBackground", at = @At("TAIL"))
    private void rovia$restyle(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        Object screen = this;
        boolean storage = screen instanceof ContainerScreen || screen instanceof ShulkerBoxScreen
                || screen instanceof DispenserScreen || screen instanceof HopperScreen;
        if (storage) {
            graphics.nextStratum();
            Ui.card(graphics, leftPos - 2, topPos - 2, imageWidth + 4, imageHeight + 4, Ui.ACCENT);
            Ui.card(graphics, leftPos, topPos, imageWidth, imageHeight, 0xFFE9E9F1);
            for (Slot slot : menu.slots) {
                int x = leftPos + slot.x - 1;
                int y = topPos + slot.y - 1;
                graphics.fill(x, y, x + 18, y + 18, 0xFFB9BACB);
                graphics.fill(x + 1, y + 1, x + 17, y + 17, 0xFFD2D3DF);
            }
        } else {
            graphics.renderOutline(leftPos - 1, topPos - 1, imageWidth + 2, imageHeight + 2, Ui.ACCENT);
        }
    }
}
