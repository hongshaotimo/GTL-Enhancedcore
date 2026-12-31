package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.item.AstralFlightVisuals;
import com.gtl.enhancedcore.common.item.AstralWings;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class AstralFlightPoseMixin<T extends LivingEntity> {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart hat;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim", at = @At("TAIL"))
    private void gtl_enhancedcore$astralFlightPose(T entity, float limbSwing, float limbSwingAmount,
                                                  float ageInTicks, float netHeadYaw, float headPitch,
                                                  CallbackInfo callback) {
        if (!(entity instanceof AbstractClientPlayer player) || !AstralWings.isEquipped(player)
                || player.isFallFlying() || player.isSpectator() || player.isInvisible() || player.isAutoSpinAttack()
                || player.isPassenger() || player.isVisuallySwimming() || player.isSleeping() || !player.isAlive()) return;
        float partial = Mth.clamp(ageInTicks-player.tickCount, 0, 1);
        var motion = AstralFlightVisuals.sample(player, partial);
        float blend = (float)motion.level();
        if (!player.isUsingItem() && !player.swinging) {
            rightArm.xRot=gtl_enhancedcore$rearArc(rightArm.xRot);
            leftArm.xRot=gtl_enhancedcore$rearArc(leftArm.xRot);
        }
        if (blend <= 0F && motion.yaw() == 0.) return;
        // The player's head is inside the rolled and pitched torso. Extract its
        // two free axes from Rx(tilt) Rz(-bank) Ry(look) Rx(view pitch).
        // Do not store a zRot on a shared model, even for one frame.
        float look = Mth.clamp(Mth.wrapDegrees(netHeadYaw-(float)motion.yaw()), -81F, 81F)*Mth.DEG_TO_RAD;
        float tilt = (float)motion.pitch()*Mth.DEG_TO_RAD*.947F;
        float roll = (float)motion.roll()*Mth.DEG_TO_RAD*.78F;
        float a = Mth.sin(tilt)*Mth.sin(roll), b = Mth.cos(tilt);
        float x = a*Mth.cos(look) + b*Mth.sin(look);
        float z = b*Mth.cos(look) - a*Mth.sin(look);
        head.xRot = Mth.clamp(head.xRot + (float)Math.atan2(Mth.sin(tilt)*Mth.cos(roll), z), -1.39F, 1.42F);
        head.yRot = (float)Math.asin(Mth.clamp(x,-1F,1F));
        hat.copyFrom(head);
        if (blend <= 0F) return;

        float stream = (float)motion.stream();
        float bank = (float)motion.bank();
        float drift = (float)motion.lateral();
        float stop = (float)motion.brake();
        float push = (float)motion.push();
        float rise = (float)motion.climb();
        float shoulder = (float)motion.stroke(2.75);
        float feet = (float)motion.stroke(5.4);
        float step = (float)Math.sin(Math.PI*motion.contact());

        // The feet lag the chest and part for touchdown. Keep a leading foot
        // through take-off and deceleration, with a tighter line at speed.
        float drag = .042F+.065F*stream+.065F*rise+.087F*push-.147F*stop-.090F*step-.021F*feet;
        float split = .158F-.101F*stream+.054F*stop+.028F*feet+.050F*step;
        float stance = .041F-.022F*stream+.038F*stop+.026F*step;
        float lean = -.064F*bank+.109F*drift;
        gtl_enhancedcore$blendPart(rightLeg, blend, drag+split, stance+lean);
        gtl_enhancedcore$blendPart(leftLeg, blend, drag-split, -stance+lean);
        if (!player.isUsingItem() && !player.swinging) {
            // Hands open with the lower fan to check speed, then tuck behind
            // the hip. Allow the inner shoulder to lead through a bank.
            float spread = .223F-.090F*stream+.179F*stop+.049F*shoulder+.041F*step;
            float trail = .041F+.193F*stream+.046F*rise+.043F*shoulder-.228F*stop+.041F*push;
            float turn = .083F*bank-.062F*drift;
            float counter = .071F*bank-.056F*drift;
            gtl_enhancedcore$blendPart(rightArm, blend, trail+turn, spread-counter);
            gtl_enhancedcore$blendPart(leftArm, blend, trail-turn, -spread-counter);
        }
    }

    @Unique
    private static float gtl_enhancedcore$rearArc(float pitch) {
        return pitch<=.35F ? pitch : .35F+.14F*(float)Math.tanh((pitch-.35F)/.14F);
    }

    @Unique
    private static void gtl_enhancedcore$blendPart(ModelPart part, float progress, float pitch, float roll) {
        part.xRot = progress == 1F ? pitch : Mth.lerp(progress, part.xRot, pitch);
        part.yRot *= 1F - progress;
        if (progress == 1F) part.yRot = 0F;
        part.zRot = progress == 1F ? roll : Mth.lerp(progress, part.zRot, roll);
    }
}
