package com.gtl.enhancedcore.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AEProcessingPattern;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.machine.ore.OreWorks;
import com.gtladd.gtladditions.api.machine.feature.StructureTierSpec;
import com.gtladd.gtladditions.api.machine.feature.TierCost;
import com.gtladd.gtladditions.common.machine.multiblock.MultiBlockMachine;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ExoticChemicalComplex;
import com.gtladd.gtladditions.common.machine.multiblock.controller.HeartOfTheCosmos;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import java.util.*;

public final class StructureUpgradePatternMarker {
    private static final String MARKER = "gtl_enhancedcore:structure_upgrade_material_list";

    private StructureUpgradePatternMarker() {}

    /** Old unversioned lists stay editable, not executable. */
    public static ItemStack mark(ItemStack output) {
        output.getOrCreateTagElement(MARKER);
        return output;
    }

    /** Produce GTLCore's native terminal-only output. No item, receipt or tier is ever awarded here. */
    public static ItemStack orderBook(MachineDefinition machine, int tier) {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.setHoverName(Component.translatable("gtladditions.structure_tier.xei.output",
                Component.translatable(machine.getDescriptionId()), tier));
        var data = book.getOrCreateTagElement(MARKER);
        data.putInt("version", 1);
        data.putString("machine", machine.getId().toString());
        data.putInt("tier", tier);
        return book;
    }

    public static boolean isMaterialList(IPatternDetails details) {
        if (!(details instanceof AEProcessingPattern pattern)) return false;
        for (GenericStack out : pattern.getSparseOutputs()) {
            if (out != null && out.what() instanceof AEItemKey key && key.hasTag() && key.getTag().contains(MARKER)) return true;
        }
        return false;
    }

    /** Keep the original deny rule except for an exact, single named written-book order. */
    public static boolean isBlockedMaterialList(IPatternDetails details) {
        if (!isMaterialList(details)) return false;
        var pattern = (AEProcessingPattern)details;
        AEItemKey book = null;
        for (var out : pattern.getSparseOutputs()) {
            if (out == null) continue;
            if (book != null || out.amount() != 1 || !(out.what() instanceof AEItemKey key) ||
                    key.getItem() != Items.WRITTEN_BOOK || !key.hasTag() ||
                    !key.getTag().contains(MARKER, Tag.TAG_COMPOUND)) return true;
            book = key;
        }
        if (book == null || !ModList.get().isLoaded("gtladditions")) return true;
        var data = book.getTag().getCompound(MARKER);
        if (data.getInt("version") != 1) return true;
        var id = ResourceLocation.tryParse(data.getString("machine"));
        if (id == null) return true;
        return !Orders.validate(id, data.getInt("tier"), book, pattern);
    }

    /** Only loaded for a marked order, not for ordinary AE2 recipes or installations without ADD. */
    private static final class Orders {
        private static boolean validate(ResourceLocation id, int tier, AEItemKey book, AEProcessingPattern p) {
            MachineDefinition def;
            StructureTierSpec spec;
            if (same(id, def = GTLEnhancedcoreMachines.getOreCenter())) spec = OreWorks.SPEC;
            else if (same(id, def = GTLEnhancedcoreMachines.getNanoForgeSeries())) spec = NanoForgeSeriesMachine.SPEC;
            else if (same(id, def = GTLEnhancedcoreMachines.getFusionReactorSeries())) spec = FusionSeriesMachine.SPEC;
            else if (same(id, def = GTLEnhancedcoreMachines.getCompressedFusionReactorSeries())) spec = CompressedFusionSeriesMachine.SPEC;
            else if (same(id, def = MultiBlockMachine.INSTANCE.getEXOTIC_CHEMICAL_COMPLEX())) spec = ExoticChemicalComplex.Companion.getTIER_SPEC();
            else if (same(id, def = MultiBlockMachine.INSTANCE.getHEART_OF_THE_COSMOS())) spec = HeartOfTheCosmos.Companion.getTIER_SPEC();
            else return false;
            if (tier <= spec.getMinTier() || tier > spec.getMaxTier() || !book.equals(AEItemKey.of(orderBook(def, tier)))) return false;
            var req = spec.requirement(tier);
            return req != null && exactCosts(p.getSparseInputs(), req.getCosts());
        }
        private static boolean same(ResourceLocation id, MachineDefinition def) {
            return def != null && id.equals(def.getId());
        }
    }

    /** Match counts of real item inputs, including split stacks and overlapping tag alternatives, exactly once. */
    private static boolean exactCosts(GenericStack[] sparse, List<TierCost> costs) {
        if (costs.isEmpty() || costs.size() > 81) return false;
        var inputs = new ArrayList<GenericStack>();
        long provided = 0, required = 0;
        try {
            for (var input : sparse) {
                if (input == null) continue;
                if (!(input.what() instanceof AEItemKey) || input.amount() <= 0 || inputs.size() == 81) return false;
                provided = Math.addExact(provided, input.amount());
                inputs.add(input);
            }
            for (var cost : costs) {
                if (cost.getAmount() <= 0) return false;
                required = Math.addExact(required, cost.getAmount());
            }
        } catch (ArithmeticException overflow) { return false; }
        if (provided != required || provided == 0) return false;

        int ni = inputs.size(), nc = costs.size(), sink = ni + nc + 1;
        long[][] cap = new long[sink+1][sink+1];
        for (int i=0;i<ni;i++) {
            var input=inputs.get(i); cap[0][1+i]=input.amount();
            var key=(AEItemKey)input.what();
            for(int j=0;j<nc;j++) if(key.matches(costs.get(j).getIngredient())) cap[1+i][1+ni+j]=input.amount();
        }
        for(int j=0;j<nc;j++) cap[1+ni+j][sink]=costs.get(j).getAmount();
        int[] seen = new int[sink+1], queue = new int[sink+1];
        long remaining=required;
        while(remaining>0) {
            Arrays.fill(seen,-1); seen[0]=0; queue[0]=0;
            for(int h=0,t=1;h<t && seen[sink]<0;h++) {
                int u=queue[h];
                for(int v=1;v<=sink;v++) if (seen[v]<0 && cap[u][v]>0) {
                    seen[v]=u; queue[t++]=v;
                }
            }
            if(seen[sink]<0) return false;
            long delta=remaining;
            for(int v=sink;v!=0;v=seen[v]) delta=Math.min(delta,cap[seen[v]][v]);
            for(int v=sink;v!=0;v=seen[v]) {cap[seen[v]][v]-=delta;cap[v][seen[v]]+=delta;}
            remaining-=delta;
        }
        return true;
    }
}
