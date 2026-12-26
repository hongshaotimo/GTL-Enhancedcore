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
        if (blend <= 0F) return;
        float stream = (float)motion.stream();
        float stroke = (float)motion.stroke(3.1);
        float bank = (float)motion.bank();
        float catchAir = (float)motion.brake();
        float rise = (float)motion.climb();
        // Preserve the look direction while the shoulder line rolls under the head.
        head.xRot = Mth.clamp(head.xRot + (float)motion.pitch()*Mth.DEG_TO_RAD*.94F, -1.39F, 1.42F);
        head.yRot -= (float)motion.yaw()*Mth.DEG_TO_RAD;
        hat.copyFrom(head);
        // The feet trail the pelvis, then separate slightly to accept weight on braking.
        float drag = .035F + .102F*stream + .052F*rise - .108F*catchAir;
        float split = .146F - .106F*stream + .046F*catchAir + .027F*stroke;
        float stance = .036F - .022F*stream;
        gtl_enhancedcore$blendPart(rightLeg, blend, drag+split, stance-.046F*bank);
        gtl_enhancedcore$blendPart(leftLeg, blend, drag-split, -stance-.046F*bank);
        if (!player.isUsingItem() && !player.swinging) {
            float spread = .235F - .125F*stream + .112F*catchAir + .033F*stroke;
            float trail = .065F + .198F*stream + .061F*rise + .037F*stroke - .208F*catchAir;
            gtl_enhancedcore$blendPart(rightArm, blend, trail+.044F*bank, spread-.067F*bank);
            gtl_enhancedcore$blendPart(leftArm, blend, trail-.044F*bank, -spread-.067F*bank);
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
