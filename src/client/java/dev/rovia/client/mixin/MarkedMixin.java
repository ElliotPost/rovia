package dev.rovia.client.mixin;

import dev.rovia.client.MechClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The Spire Crest outlines other mechs, through walls, for its wearer only. */
@Mixin(Minecraft.class)
public abstract class MarkedMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void rovia$marked(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (MechClient.marks(entity)) {
            cir.setReturnValue(true);
        }
    }
}
