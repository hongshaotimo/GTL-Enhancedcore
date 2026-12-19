package com.gtl.enhancedcore.mixin.ftbquests;

import com.gtl.enhancedcore.common.machine.NanoForgeProgression;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.integration.ftbquests.NanoForgeQuestDisplay;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=ItemTask.class,remap=false)
public abstract class NanoForgeQuestDisplayMixin {
    @Unique private Tag enhanced$nanoOriginalIcon;
    @Inject(method="readData",at=@At("RETURN"),require=1)
    private void enhanced$nanoDisplayFormedTask(CompoundTag tag,CallbackInfo ci) {
        enhanced$nanoOriginalIcon=null;
        var task=(ItemTask)(Object)this;
        int stage=NanoForgeQuestDisplay.stage(task);
        if (stage==0 || tag.get("item")==null) return;
        var old=ForgeRegistries.ITEMS.getKey(task.getItemStack().getItem());
        if (old==null || NanoForgeProgression.legacyTier(old.toString())!=stage) return;
        var display=ForgeRegistries.ITEMS.getValue(NanoForgeSeriesMachine.ID);
        if (display!=null) {
            enhanced$nanoOriginalIcon=tag.get("item").copy();
            task.setStackAndCount(new ItemStack(display).setHoverName(
                    Component.translatable("gui.gtl_enhancedcore.nano_forge_series.task_marker",stage)),1);
        }
    }
    @Inject(method="writeData",at=@At("RETURN"),require=1)
    private void enhanced$nanoPreserveQuestConfig(CompoundTag tag,CallbackInfo ci) {
        if (enhanced$nanoOriginalIcon!=null) tag.put("item",enhanced$nanoOriginalIcon.copy());
    }
    @Inject(method="test(Lnet/minecraft/world/item/ItemStack;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void enhanced$nanoNoInventoryCredit(ItemStack item,CallbackInfoReturnable<Boolean> ret) {
        if (NanoForgeQuestDisplay.stage((ItemTask)(Object)this)!=0)ret.setReturnValue(false);
    }
    @Inject(method="submitTask(Ldev/ftb/mods/ftbquests/quest/TeamData;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/ItemStack;)V",
            at=@At("HEAD"),cancellable=true,require=1)
    private void enhanced$nanoNoInventorySubmit(TeamData data,ServerPlayer p,ItemStack item,CallbackInfo ci) {
        if (NanoForgeQuestDisplay.stage((ItemTask)(Object)this)!=0)ci.cancel();
    }
}
