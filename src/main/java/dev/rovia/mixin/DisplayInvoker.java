package dev.rovia.mixin;

import com.mojang.math.Transformation;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.class)
public interface DisplayInvoker {
    @Invoker("setTransformation")
    void rovia$setTransformation(Transformation transformation);

    @Invoker("setPosRotInterpolationDuration")
    void rovia$setMoveSmoothing(int ticks);
}
