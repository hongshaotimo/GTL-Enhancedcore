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
        if (progress <= 0F) return;
        head.xRot = Mth.lerp(progress, head.xRot, -Mth.PI / 4F);
        hat.copyFrom(head);
        gtl_enhancedcore$blendPart(rightLeg, progress, 0.025F, 0.028F);
        gtl_enhancedcore$blendPart(leftLeg, progress, 0.025F, -0.028F);
        if (!player.isUsingItem() && !player.swinging) {
            gtl_enhancedcore$blendPart(rightArm, progress, 0.12F, 0.09F);
            gtl_enhancedcore$blendPart(leftArm, progress, 0.12F, -0.09F);
        }
    }

    @Unique
    private static void gtl_enhancedcore$blendPart(ModelPart part, float progress, float pitch, float roll) {
        part.xRot = progress == 1F ? pitch : Mth.lerp(progress, part.xRot, pitch);
        part.yRot *= 1F - progress;
        if (progress == 1F) part.yRot = 0F;
        part.zRot = progress == 1F ? roll : Mth.lerp(progress, part.zRot, roll);
    }
}
