package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** Shared by the local field and the out-of-chunk presentation. The optical field has no collider. */
public record StellarForgeField(DraconicModel.Placement placement) {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "star_ultimate_material_forge_factory");

    public static StellarForgeField of(MultiblockControllerMachine machine) {
        return new StellarForgeField(DraconicModel.Placement.at(machine, machine.getFrontFacing(),
                machine.getUpwardsFacing(), machine.isFlipped(), 30, -106));
    }

    public Matrix4f basis() { return placement.basis().scale(-1, 1, -1); }
    public AABB bounds() { return AABB.ofSize(placement.center(), 94, 94, 94); }
}
