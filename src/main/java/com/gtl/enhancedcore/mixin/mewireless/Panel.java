package com.gtl.enhancedcore.mixin.mewireless;
import com.gtl.enhancedcore.common.machine.ore.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.server.level.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
@Mixin(value=OrePanel.class,remap=false)
abstract class Panel {
 @Shadow @Final OreCenterMachine machine;
 @Redirect(method="snapshot",at=@At(value="FIELD",target="Lcom/gtl/enhancedcore/common/machine/ore/OreLink;pos:Lnet/minecraft/core/BlockPos;"),require=2,allow=2)
 private BlockPos orePosition(OreLink link){return NativeOreEndpoint.of(link).displayPos();}
 @Redirect(method="snapshot",at=@At(value="INVOKE",target="Lnet/minecraft/core/BlockPos;m_123344_()Ljava/lang/String;"),require=1,allow=1)
 private String oreLabel(BlockPos p){return NativeOreEndpoint.of(machine).display(p);}
 @Redirect(method="handleClientAction",at=@At(value="INVOKE",target="Lcom/gtl/enhancedcore/common/machine/ore/OreLink;clear()V"),require=1,allow=1)
 private void oreUnlink(OreLink link){NativeOreEndpoint.of(link).unlink();}
}
