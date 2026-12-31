package com.gtl.enhancedcore.mixin.upgrade;
import com.gtl.enhancedcore.common.processreview.*;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.gtladd.gtladditions.api.machine.feature.TierRequirement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(targets="com.gtladd.gtladditions.api.machine.gui.StructureTierPage$TierScreenWidget",remap=false)
public abstract class UpgradeSupplyButtonsMixin extends Widget {
    protected UpgradeSupplyButtonsMixin(){super(0,0,0,0);}
    @Shadow @Final private int actionY;
    @Shadow private int selectedTier,unlockedTier;
    @Shadow private boolean hasPendingTier,hasRendered;
    @Shadow private TierRequirement requirement;
    @Shadow @Final private long[] paid;
    @Shadow private void drawActionButton(GuiGraphics g,int x,int y,int w,int h,Component c,boolean enabled,boolean on,boolean flash,boolean hovered){throw new AssertionError();}
    @Unique private boolean enhancedcore$shown(){return selectedTier==unlockedTier+1&&!hasPendingTier;}
    @Unique private UpgradeSupplyView enhancedcore$view(){return (UpgradeSupplyView)this;}
    @Unique private int enhancedcore$hit(double x,double y){
        return y<actionY||y>=actionY+15||x<144||x>=280?-1:x<179?0:x<228?1:2;
    }
    @Inject(method="drawBottomActions",at=@At("TAIL"))private void enhancedcore$draw(GuiGraphics g,double mx,double my,CallbackInfo ci){
        if(!enhancedcore$shown())return;
        for(int i=0;i<3;i++){
            int x=i==0?144:i==1?179:228,w=i==0?35:i==1?49:52;
            String label=i==0?"select":i==1?"pull":enhancedcore$view().enhancedcore$confirm(selectedTier)?"confirm":"order";
            drawActionButton(g,x,actionY,w,15,UpgradeSupply.tr(label),true,true,false,enhancedcore$hit(mx,my)==i);
        }
    }
    @Inject(method="mouseClicked",at=@At("HEAD"),cancellable=true)private void enhancedcore$click(double mx,double my,int button,CallbackInfoReturnable<Boolean> ci){
        int i=enhancedcore$hit(mx-getPosition().x,my-getPosition().y);
        if(button!=0||i<0||!hasRendered||!enhancedcore$shown())return;
        int op=i==2&&enhancedcore$view().enhancedcore$confirm(selectedTier)?3:i;
        writeClientAction(UpgradeSupply.PACKET,b->{b.writeByte(op);b.writeVarInt(selectedTier);b.writeLong(enhancedcore$view().enhancedcore$ticket());});ci.setReturnValue(true);
    }
    @Inject(method="drawInForeground",at=@At("TAIL"))private void enhancedcore$tooltip(GuiGraphics g,int mx,int my,float pt,CallbackInfo ci){
        if(!enhancedcore$shown()||enhancedcore$hit(mx-getPosition().x,my-getPosition().y)<0||gui.getModularUIGui()==null)return;
        List<Component> tips=new ArrayList<>();tips.add(enhancedcore$view().enhancedcore$status(selectedTier));tips.add(UpgradeSupply.tr("hint"));
        if(requirement!=null){
            var bag=gui.entityPlayer.getInventory().items.stream().map(ItemStack::copy).toList();
            int i=0;for(var cost:requirement.getCosts()){
                long due=Math.max(0,cost.getAmount()-(i<paid.length?paid[i]:0));i++;long have=0;var ing=cost.getIngredient();
                for(var s:bag){if(have>=due)break;if(!s.isEmpty()&&!s.hasTag()&&ing.test(s)){int used=(int)Math.min(s.getCount(),due-have);s.shrink(used);have+=used;}}
                var opts=ing.getItems();if(opts.length>0)tips.add(UpgradeSupply.tr("line",opts[0].getHoverName(),have,due-have));
            }
        }
        gui.getModularUIGui().setHoverTooltip(tips,ItemStack.EMPTY,null,null);
    }
}