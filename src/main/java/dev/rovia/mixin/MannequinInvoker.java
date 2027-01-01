package dev.rovia.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Mannequin.class)
public interface MannequinInvoker {
    @Invoker("setHideDescription")
    void rovia$setHideDescription(boolean hide);

    @Invoker("setProfile")
    void rovia$setProfile(net.minecraft.world.item.component.ResolvableProfile profile);
}
