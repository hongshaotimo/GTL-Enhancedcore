package com.gtl.enhancedcore.mixin.machineaudio;

import com.gtl.enhancedcore.common.machine.MachineActivity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.gtlcore.gtlcore.common.machine.generator.MagicEnergyMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** This legacy generator has no independent field holder. Mirror its one-second crystal check locally. */
@Mixin(value = MagicEnergyMachine.class, remap = false)
public abstract class CrystalAudioMixin implements MachineActivity {
    @Unique private long enhanced$nextCrystal;
    @Unique private boolean enhanced$crystal;

    @Override public boolean enhanced$running() {
        var generator = (MagicEnergyMachine) (Object) this;
        var level = generator.getLevel();
        if (level.getGameTime() >= enhanced$nextCrystal) {
            enhanced$nextCrystal = level.getGameTime() + 20;
            var target = Vec3.atLowerCornerOf(generator.getPos().above());
            enhanced$crystal = !level.getEntitiesOfClass(EndCrystal.class, AABB.ofSize(target, 1, 1, 1)).isEmpty();
        }
        return enhanced$crystal;
    }
}
