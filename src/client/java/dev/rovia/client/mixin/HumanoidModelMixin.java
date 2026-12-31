package dev.rovia.client.mixin;

import dev.rovia.client.Animations;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies animation poses to players, and so to their sleeves and armor too. */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void rovia$pose(HumanoidRenderState state, CallbackInfo ci) {
        if (!(state instanceof AvatarRenderState avatar)) {
            return;
        }
        float[] pose = Animations.pose(avatar.id, state.ageInTicks % 1f);
        if (pose == null) {
            return;
        }
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        float rad = (float) (Math.PI / 180);
        model.rightArm.xRot = pose[0] * rad;
        model.rightArm.zRot = pose[1] * rad;
        model.rightArm.yRot = 0;
        model.leftArm.xRot = pose[2] * rad;
        model.leftArm.zRot = pose[3] * rad;
        model.leftArm.yRot = 0;
        model.head.xRot = pose[4] * rad;
        model.head.yRot = 0;
        model.rightLeg.zRot = pose[5] * rad;
        model.leftLeg.zRot = -pose[5] * rad;
    }
}
