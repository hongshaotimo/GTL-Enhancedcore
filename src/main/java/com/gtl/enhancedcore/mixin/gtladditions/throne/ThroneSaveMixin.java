package com.gtl.enhancedcore.mixin.gtladditions.throne;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtl.enhancedcore.common.structure.ThroneHooks;
import com.gtladd.gtladditions.common.machine.trait.StarRitualTrait;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;

/** This trait belongs to the host alone. Preserve FA-1 data during a temporary switch to native mode. */
@Mixin(value = StarRitualTrait.class, remap = false)
public abstract class ThroneSaveMixin extends MachineTrait {
    protected ThroneSaveMixin(MetaMachine machine) { super(machine); }
    @Override public void saveCustomPersistedData(CompoundTag tag, boolean forDrop) {
        super.saveCustomPersistedData(tag, forDrop);
        if (!forDrop && getMachine() instanceof ThroneHooks.Access owner) owner.enhancedcore$throne().save(tag);
    }
    @Override public void loadCustomPersistedData(CompoundTag tag) {
        super.loadCustomPersistedData(tag);
        if (getMachine() instanceof ThroneHooks.Access owner) owner.enhancedcore$throne().load(tag);
    }
}
