package com.gtl.enhancedcore.mixin.gtladditions;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gtl.enhancedcore.integration.ae2.WidePendingOutputs;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperExtendedOutputPartMachine;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.function.BiConsumer;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedOutputPartMachine;
import org.gtlcore.gtlcore.utils.datastructure.Int128;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = MESuperExtendedOutputPartMachine.class, remap = false)
public abstract class SuperOutputViewMixin extends MEExtendedOutputPartMachine {
    protected SuperOutputViewMixin(IMachineBlockEntity holder) {
        super(holder);
    }

    @Shadow public abstract Object2ObjectOpenHashMap<AEKey, Int128> widePending();

    /**
     * @author GTL Enhancedcore
     * @reason Core fix2 made its output grid final and removed the DisplaySlot superclass used by ADD.
     * Replace the incompatible construction entirely, including the verifier's reference to the old widget.
     */
    @Overwrite
    public Widget createUIWidget() {
        return super.createUIWidget();
    }

    @Override
    public void forEachPending(BiConsumer<AEKey, Int128> consumer) {
        var scratch = new Int128();
        for (var it = widePending().object2ObjectEntrySet().fastIterator(); it.hasNext();) {
            var entry = it.next();
            if (entry.getValue().isPositive()) consumer.accept(entry.getKey(), scratch.set(entry.getValue()));
        }
    }

    @Override
    public boolean isOutputBlocked() {
        return widePending() instanceof WidePendingOutputs outputs && outputs.blocked();
    }
}
