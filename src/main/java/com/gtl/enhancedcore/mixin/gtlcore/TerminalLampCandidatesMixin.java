package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.integration.terminal.LampBuildCandidates;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import com.gtl.enhancedcore.common.registration.RetiredMachines;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import com.hepdd.gtmthings.common.item.AdvancedTerminalBehavior;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.List;

/** Both terminals consume the chosen candidate through their existing inventory/AE paths. */
@Mixin(value = {
        UltimateTerminalBehavior.AutoBuildSetting.class,
        AdvancedTerminalBehavior.AutoBuildSetting.class
}, remap = false)
public abstract class TerminalLampCandidatesMixin {
    @Inject(method = "apply", at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void gtlEnhancedcore$includeLampConfigurations(CallbackInfoReturnable<List<ItemStack>> cir) {
        List<ItemStack> source = cir.getReturnValue();
        // Native terminal paths consume supplier BlockInfo stacks directly, not SimplePredicate.getCandidates().
        // A retired hatch was previously chosen in creative, then correctly rejected by our own place event.
        ArrayList<ItemStack> legal = null;
        for (int i = 0; i < source.size(); i++) {
            ItemStack candidate = source.get(i);
            var id = ForgeRegistries.ITEMS.getKey(candidate.getItem());
            if (id != null && RetiredMachines.hidden(id.toString())) {
                if (legal == null) legal = new ArrayList<>(source.subList(0, i));
                var replacement = GridEnergyHatches.enabled() ? GridEnergyHatches.replacement(id.toString()) : null;
                if (replacement != null) {
                    var item = ForgeRegistries.ITEMS.getValue(replacement);
                    if (item != null && item != Items.AIR && !legal.stream().anyMatch(v -> v.is(item)))
                        legal.add(new ItemStack(item, candidate.getCount()));
                }
            } else if (legal != null && legal.stream().noneMatch(v -> ItemStack.isSameItemSameTags(v, candidate))) {
                legal.add(candidate);
            }
        }
        cir.setReturnValue(LampBuildCandidates.expand(legal == null ? source : legal));
    }
}
