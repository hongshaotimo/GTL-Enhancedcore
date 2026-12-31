package com.gtl.enhancedcore.common.machine.hatch;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.part.TieredPartMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.function.IntSupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

/** A separate part ability. Never occupies a material handler or ADD's single Omega pointer. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ThreadHatchMachine extends TieredPartMachine implements IntSupplier {
    public static final PartAbility THREAD_HATCH = new PartAbility("thread_hatch");
    public static final ResourceLocation ADAPTIVE = new ResourceLocation("gtmadvancedhatch", "adaptive_net_thread_hatch");

    public ThreadHatchMachine(IMachineBlockEntity holder, int tier) {
        super(holder, tier);
    }

    // The block registry has finished by the item event, regardless of addon registration order.
    @SubscribeEvent
    public static void registerAdaptive(RegisterEvent event) {
        if (!Registries.ITEM.equals(event.getRegistryKey())) return;
        var block = ForgeRegistries.BLOCKS.getValue(ADAPTIVE);
        if (block != null && block != Blocks.AIR) THREAD_HATCH.register(GTValues.MAX, block);
    }

    public static int bonus(int tier) {
        if (tier < GTValues.EV || tier > GTValues.MAX) throw new IllegalArgumentException("Thread hatch tier " + tier);
        return 1 << (tier - GTValues.EV);
    }

    @Override public int getAsInt() { return bonus(getTier()); }
    @Override public boolean canShared() { return false; }

    /** Read the rated bonus directly from the item in the adaptive terminal. No block entity, NBT or duplicate table. */
    public static final class ThreadItem extends MetaMachineItem implements IntSupplier {
        private final int threads;
        public ThreadItem(IMachineBlock block, Properties properties, int tier) {
            super(block, properties);
            threads = bonus(tier);
        }
        @Override public int getAsInt() { return threads; }
    }
}
