package dev.rovia.mixin;

import net.minecraft.world.entity.Interaction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Interaction.class)
public interface InteractionInvoker {
    @Invoker("setWidth")
    void rovia$setWidth(float width);

    @Invoker("setHeight")
    void rovia$setHeight(float height);
}
