package com.gtl.enhancedcore.mixin.upgrade;
import com.gtl.enhancedcore.common.processreview.*;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="com.gtladd.gtladditions.api.machine.gui.StructureTierPage$TierScreenWidget",remap=false)
public abstract class UpgradeSupplyWidgetMixin extends Widget implements UpgradeSupplyView {
    protected UpgradeSupplyWidgetMixin(){super(0,0,0,0);}
    @Shadow @Final private StructureTierTrait tiers;
    @Shadow private int selectedTier;
    @Unique private UpgradeSupply enhancedcore$supply;
    @Unique private long enhancedcore$network;
    @Unique private int enhancedcore$lastTier;
    @Unique private boolean enhancedcore$ask;
    @Unique private Component enhancedcore$note;
    @Override public long enhancedcore$ticket(){return enhancedcore$network;}
    @Override public boolean enhancedcore$confirm(int stage){return stage==enhancedcore$lastTier&&enhancedcore$ask;}
    @Override public Component enhancedcore$status(int stage){return stage==enhancedcore$lastTier&&enhancedcore$note!=null?enhancedcore$note:UpgradeSupply.tr("hint");}
    @Unique private void enhancedcore$reply(UpgradeSupply.View v){if(v!=null)writeUpdateInfo(UpgradeSupply.PACKET,b->{b.writeVarInt(selectedTier);b.writeLong(v.ticket());b.writeBoolean(v.confirm());b.writeComponent(v.status());});}
    @Inject(method="handleClientAction",at=@At("HEAD"),cancellable=true)
    private void enhancedcore$action(int id,FriendlyByteBuf buf,CallbackInfo ci){
        if(id!=UpgradeSupply.PACKET)return;ci.cancel();if(!(gui.entityPlayer instanceof ServerPlayer p))return;
        int op=buf.readUnsignedByte(),stage=buf.readVarInt();long seen=buf.readLong();if(op>3||!p.containerMenu.stillValid(p))return;
        if(enhancedcore$supply==null)enhancedcore$supply=new UpgradeSupply();
        enhancedcore$reply(enhancedcore$supply.action(p,tiers,selectedTier,op,stage,seen));
    }
    @Inject(method="detectAndSendChanges",at=@At("TAIL")) private void enhancedcore$poll(CallbackInfo ci){
        if(enhancedcore$supply!=null&&gui.entityPlayer instanceof ServerPlayer p)enhancedcore$reply(enhancedcore$supply.poll(p,tiers,selectedTier));
    }
    @Inject(method="readUpdateInfo",at=@At("HEAD"),cancellable=true)
    private void enhancedcore$update(int id,FriendlyByteBuf buf,CallbackInfo ci){
        if(id!=UpgradeSupply.PACKET)return;ci.cancel();enhancedcore$lastTier=buf.readVarInt();enhancedcore$network=buf.readLong();enhancedcore$ask=buf.readBoolean();enhancedcore$note=buf.readComponent();
    }
}