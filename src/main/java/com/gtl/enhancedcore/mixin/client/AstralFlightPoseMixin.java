package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.item.AstralFlightVisuals;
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
    private void gtl_enhancedcore$elytraFlightPose(T entity, float limbSwing, float limbSwingAmount,
                                                  float ageInTicks, float netHeadYaw, float headPitch,
                                                  CallbackInfo callback) {
        if (!(entity instanceof AbstractClientPlayer player)) return;
        float progress = AstralFlightVisuals.poseProgress(player, ageInTicks - player.tickCount);
        // Only the rear arc approaches the sockets. Leave the forward reach untouched.
        if (com.gtl.enhancedcore.common.item.AstralWings.isEquipped(player) && !player.isFallFlying()
                && !player.isSpectator() && !player.isInvisible() && !player.isAutoSpinAttack()) {
            rightArm.xRot=gtl_enhancedcore$rearArc(rightArm.xRot);
            leftArm.xRot=gtl_enhancedcore$rearArc(leftArm.xRot);
        }
        if (progress <= 0F) return;
        float press=(float)com.gtl.enhancedcore.client.item.AstralFlightRig.stroke(ageInTicks);
        head.xRot = Mth.lerp(progress, head.xRot, -Mth.PI / 4F);
        hat.copyFrom(head);
        gtl_enhancedcore$blendPart(rightLeg, progress, .11F + .036F*press, .09F);
        gtl_enhancedcore$blendPart(leftLeg, progress, -.065F + .036F*press, -.09F);
        if (!player.isUsingItem() && !player.swinging) {
            gtl_enhancedcore$blendPart(rightArm, progress, -.30F - .13F*press, .41F+.15F*press);
            gtl_enhancedcore$blendPart(leftArm, progress, -.30F - .13F*press, -.41F-.15F*press);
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
