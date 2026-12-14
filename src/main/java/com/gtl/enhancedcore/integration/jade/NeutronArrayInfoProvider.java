package com.gtl.enhancedcore.integration.jade;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.NeutronControlFactoryMachine;
import com.gtl.enhancedcore.common.machine.hatch.NeutronArrayHatchMachine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

public final class NeutronArrayInfoProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    private static final String LIMIT = "neutronArrayParallelLimit";

    @Override public ResourceLocation getUid() { return GTLEnhancedcore.id("neutron_array_info"); }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (accessor.getBlockEntity() instanceof MetaMachineBlockEntity entity
                && entity.getMetaMachine() instanceof NeutronControlFactoryMachine factory && factory.isFormed()) {
            data.putInt(LIMIT, factory.parallelLimit());
        }
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        if (!(accessor.getBlockEntity() instanceof MetaMachineBlockEntity entity)) return;
        if (entity.getMetaMachine() instanceof NeutronArrayHatchMachine hatch) {
            tooltip.add(hatch.stageInfo());
        } else if (entity.getMetaMachine() instanceof NeutronControlFactoryMachine && accessor.getServerData().contains(LIMIT)) {
            tooltip.add(NeutronControlFactoryMachine.parallelInfo(accessor.getServerData().getInt(LIMIT)));
        }
    }
}
