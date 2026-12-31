package com.gtl.enhancedcore.mixin.parallelcheck;

import com.lowdragmc.lowdraglib.gui.widget.Widget;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = Widget.class, remap = false)
public interface TabAction {
    @Invoker("writeClientAction")
    void parallelCheck$action(int action, Consumer<FriendlyByteBuf> writer);
}
