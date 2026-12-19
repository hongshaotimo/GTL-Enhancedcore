package com.gtl.enhancedcore.mixin.gtladditions;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.machine.NanoForgeUpgradePayment;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native tier advancement with a preflight that forbids partial or destructive item debits. */
@Mixin(value=StructureTierTrait.class,remap=false)
public abstract class NanoForgeSeriesUpgradeGuardMixin {
    @Shadow private int unlockedTier;
    @Shadow private long[] payment;
    @Unique private boolean enhanced$nanoPaying;
    @Unique private static final String NANO_FAILED="gui.gtl_enhancedcore.nano_forge_series.payment_failed";

    @WrapMethod(method="unlock")
    private List<Component> enhanced$nanoAtomicItemUnlock(Player player,Operation<List<Component>> original) {
        var self=(StructureTierTrait)(Object)this;
        if (!(self.getMachine() instanceof NanoForgeSeriesMachine n)) return original.call(player);
        if (!(player instanceof ServerPlayer) || player instanceof FakePlayer)
            return List.of(Component.translatable("gtladditions.structure_tier.not_formed"));
        var blocker=n.unlockBlocker(player);
        if (blocker!=null) return List.of(blocker);
        if (unlockedTier>=4) return original.call(player);
        // The current product has never accepted partial payments. Refuse unexpected old/edited
        // ledgers rather than treating stored credits as transferable materials or double-charging.
        if (enhanced$nanoPaying || !player.isCreative() && Arrays.stream(payment).anyMatch(credit -> credit!=0))
            return List.of(Component.translatable(NANO_FAILED));
        enhanced$nanoPaying=true;
        int previous=unlockedTier;
        long[] prior=Arrays.copyOf(payment, payment.length);
        try {
            int target=previous+1;
            var req=self.requirement(target);
            if (req==null || !req.getConditions().stream().allMatch(condition -> condition.test(n)))
                return List.of(Component.translatable(NANO_FAILED));
            var plan=player.isCreative() ? null : NanoForgeUpgradePayment.plan(player,target);
            if (plan!=null && plan.failure()!=null) return List.of(plan.failure());
            var inv=plan==null ? null : plan.inventory();
            if (inv!=null && !inv.unchanged()) return List.of(Component.translatable(NANO_FAILED));
            boolean accepted=false;
            try {
                var reply=original.call(player);
                accepted=unlockedTier==target && payment.length==0 && (inv==null || inv.debited())
                        && n.technologyTier()==previous && n.operational();
                return accepted ? reply : List.of(Component.translatable(NANO_FAILED));
            } catch (RuntimeException denied) {
                GTLEnhancedcore.LOGGER.warn("Nano Forge item upgrade aborted before publication",denied);
                return List.of(Component.translatable(NANO_FAILED));
            } finally {
                if (!accepted) {
                    unlockedTier=previous;
                    payment=prior;
                    if (inv!=null) inv.rollback();
                    self.onChanged();
                }
            }
        } finally {
            enhanced$nanoPaying=false;
        }
    }

    @Inject(method="activate",at=@At("HEAD"),cancellable=true,require=1)
    private void enhanced$nanoCheckBeforeActivation(BlockPos origin,CallbackInfoReturnable<StructureTierTrait.Activation> result) {
        if (((StructureTierTrait)(Object)this).getMachine() instanceof NanoForgeSeriesMachine n) {
            var reason=n.activationBlocker();
            if (reason!=null) result.setReturnValue(new StructureTierTrait.Activation(List.of(reason),List.of(),List.of()));
        }
    }

    @ModifyVariable(method="scan",at=@At("HEAD"),index=2,argsOnly=true,require=1)
    private int enhanced$nanoSafeUpperBound(int requested) {
        return ((StructureTierTrait)(Object)this).getMachine() instanceof NanoForgeSeriesMachine n && requested>=4
                ? n.capNativeScan(requested) : requested;
    }
}

