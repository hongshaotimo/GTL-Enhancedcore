package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gtl.enhancedcore.common.structure.PanelPortLayouts;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Some addons rebind the factory after register(). Always follow the final supplier. */
@Mixin(value = MultiblockMachineDefinition.class, remap = false)
public abstract class PanelPortFactoryMixin {
    @Unique private volatile PanelPortLayouts.Binding enhancedcore$panelBinding;

    @WrapMethod(method = "getPatternFactory")
    private Supplier<BlockPattern> enhancedcore$withPorts(Operation<Supplier<BlockPattern>> original) {
        var source = original.call();
        var id = ((MultiblockMachineDefinition) (Object) this).getId();
        if (source == null || id == null) return source;
        var binding = enhancedcore$panelBinding;
        if (binding == null || binding.source() != source) {
            // Apply before cloning donor abilities. PanelPortLayouts.Slot must remain the outer
            // predicate for the casing fast path and formed appearance lookup.
            var threaded = com.gtl.enhancedcore.common.structure.ThreadHatchPatterns.bind(source,id);
            binding = PanelPortLayouts.applies(id)
                    ? new PanelPortLayouts.Binding(source, PanelPortLayouts.bind(id, threaded.decorated()).decorated())
                    : threaded;
            enhancedcore$panelBinding = binding;
        }
        return binding.decorated();
    }
}
