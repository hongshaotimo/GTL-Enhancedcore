package com.gtl.enhancedcore.integration.jade;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import com.gtl.enhancedcore.common.recipe.MachineDiagnostics;
import java.util.ArrayList;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

/** Only the center-specific efficiency, thread occupancy and state. GTCEu owns outputs, EU and parallel. */
public final class OreCenterInfoProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    private static final String KEY="enhancedOreProduction";
    @Override public ResourceLocation getUid(){return GTLEnhancedcore.id("ore_production");}

    @Override public void appendServerData(CompoundTag data,BlockAccessor accessor){
        if(!(accessor.getBlockEntity() instanceof MetaMachineBlockEntity be)
                ||!(be.getMetaMachine() instanceof OreCenterMachine machine))return;
        data.remove(KEY);
        if(machine.liveStage()==0)return;
        var lines=new ArrayList<Component>();
        machine.addDisplayText(lines);
        var list=new ListTag();
        for(var line:lines)list.add(StringTag.valueOf(Component.Serializer.toJson(line)));
        data.put(KEY,list);
    }

    @Override public void appendTooltip(ITooltip tooltip,BlockAccessor accessor,IPluginConfig config){
        var lines=accessor.getServerData().getList(KEY,Tag.TAG_STRING);
        for(int i=0;i<lines.size();i++){
            Component line=MachineDiagnostics.decode(lines.getString(i));
            if(line!=null)tooltip.add(line);
        }
    }
}
