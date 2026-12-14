package com.gtl.enhancedcore.common.machine.storage;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.integration.ae2.storagegraph.ExternalInventoryIdentity;

import java.util.List;

/** Extraction-only AE mount backed by a shared catalog, not a real inventory. */
public final class CreativeTankStorage implements MEStorage {
    // AE2 traverses low priorities first when extracting: leave real cell stock alone.
    public static final int PRIORITY = Integer.MIN_VALUE;
    // A finite working value for AE's inventory/crafting counters, not a withdrawal cap.
    private static final long PUBLISHED_AMOUNT = 1L << 60;

    CreativeTankStorage() {
        // Mark the GTLCore graph leaf infinite without claiming an external container identity.
        ExternalInventoryIdentity.putInfinite(this, 0);
    }

    public static boolean supplies(AEKey key) {
        return key instanceof AEFluidKey fluid && !fluid.hasTag() && fluid.getFluid() != Fluids.EMPTY
                && (!(fluid.getFluid() instanceof FlowingFluid flowing) || flowing.getSource() == flowing);
    }

    @Override
    public void getAvailableStacks(KeyCounter out) {
        for (var key : Catalog.KEYS) {
            if (out.get(key) < PUBLISHED_AMOUNT) out.set(key, PUBLISHED_AMOUNT);
        }
    }

    @Override
    public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
        return supplies(key) ? amount : 0;
    }

    @Override
    public Component getDescription() {
        return Component.translatable("block.gtceu.creative_tank");
    }

    private static final class Catalog {
        private static final List<AEFluidKey> KEYS = ForgeRegistries.FLUIDS.getValues().stream()
                .map(AEFluidKey::of).filter(CreativeTankStorage::supplies).toList();
    }
}
