package dev.rovia.client.mixin;

import dev.rovia.client.Animations;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "setup", at = @At("TAIL"))
    private void rovia$cutscene(Level level, Entity entity, boolean detached, boolean mirrored, float partialTick,
                                CallbackInfo ci) {
        Animations.Shot shot = Animations.shot(partialTick);
        if (shot != null) {
            Vec3 position = shot.position();
            // Don't let walls or mountains get between the camera and the action.
            BlockHitResult wall = level.clip(new ClipContext(shot.target(), position,
                    ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
            if (wall.getType() != HitResult.Type.MISS) {
                position = wall.getLocation().lerp(shot.target(), 0.1);
            }
            Vec3 to = shot.target().subtract(position);
            setRotation((float) Math.toDegrees(Math.atan2(-to.x, to.z)),
                    (float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
            setPosition(position);
        }
    }
}
