package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.PatternQuery.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.Section;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import java.util.*;
import net.minecraft.resources.ResourceLocation;

/** A GT pattern may promise an integral multiple, but setup requirements are never multiplied. */
final class PatternIdentity {
    record Match(Why basis, Why issue, boolean doubtful) {
        static Match verify(Why reason) { return new Match(reason,reason,true); }
    }
    private final ReviewIndex index;
    private final RecipeReview recipe;
    private final ResourceLocation type;
    private final Key key;

    PatternIdentity(ReviewIndex index, GTRecipe gt) {
        this.index=index;
        recipe=index.parse(gt);
        type=gt.recipeType.registryName;
        key=Key.gt(gt);
    }

    Map<AEKey,Long> outputs() { return recipe.outputs(); }
    Why unsafe() {
        if (recipe.unsupported() || outputs().isEmpty() || recipe.consumesCircuit()
                || !recipe.recipe.ingredientActions.isEmpty() || !recipe.recipe.tickOutputs.isEmpty()
                || recipe.recipe.tickInputs.keySet().stream().anyMatch(c->c!=com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability.CAP)
                || recipe.lines().stream().noneMatch(l->l.section()==Section.INPUT))
            return Why.SPECIAL;
        if (recipe.uncertain()) return Why.CHANCE;
        if (recipe.fixed().stream().filter(l->IvBuffers.isCircuit(l.key())).count()>1) return Why.CIRCUIT;
        if (index.ambiguous(key)) return Why.AMBIGUOUS;
        return null;
    }
    Why ifAbsent() {
        if (!index.complete(type)) return Why.INCOMPLETE;
        if (recipe.alternatives()) return Why.ALTERNATIVES;
        return unsafe();
    }

    Match test(PatternRead p, ReviewAccess.Source source) {
        if (!p.processing || !p.types.isEmpty() && !p.types.contains(type)) return null;
        boolean marked=key.id().equals(String.valueOf(p.recipeId)) && p.types.equals(Set.of(type));
        if (p.recipeId!=null && !marked && p.types.size()==1) {
            // A different, still valid ID cannot be claimed through its output.
            var other=index.resolve(new Key(Kind.GT,type.toString(),p.recipeId.toString()));
            if (other!=null) {
                var verified=new PatternIdentity(index,other).test(p,source);
                if (verified!=null && verified.basis()==Why.MARKED && !verified.doubtful()) return null;
            }
        }
        if (p.broken || p.special) return Match.verify(Why.SPECIAL);
        var result=recipe.match(p);
        if (result==RecipeReview.Match.NONE) return marked ? Match.verify(Why.STALE) : null;
        if (result==RecipeReview.Match.UNSUPPORTED)
            return marked || recipe.unsupported() ? Match.verify(Why.SPECIAL) : null;
        if (recipe.omitsOutputs(p)) return Match.verify(Why.PARTIAL);
        if (unsafe()!=null) return Match.verify(unsafe());
        if (p.recipeId!=null && !marked) return Match.verify(Why.STALE);

        var fixed=recipe.fixed();
        var expected=fixed.stream().filter(l->IvBuffers.isCircuit(l.key())).map(RecipeReview.Line::key).findFirst().orElse(null);
        var circuits=new HashSet<AEKey>();
        for (var stock:List.of(p.inputs,p.virtual,p.local,p.shared))
            for (var k:stock.keySet()) if (IvBuffers.isCircuit(k)) circuits.add(k);
        if (circuits.size()>1) return Match.verify(Why.CIRCUIT);
        if (!circuits.isEmpty() && !circuits.contains(expected)) return marked ? Match.verify(Why.STALE) : null;

        long scale=p.amount()/outputs().get(p.primary);
        var required=new HashMap<AEKey,Long>();
        var setup=new HashMap<AEKey,Long>();
        for (var line:recipe.lines()) {
            if (line.section()==Section.OUTPUT) continue;
            AEKey chosen=line.key();
            if (line.alternatives()) {
                if (!marked) return Match.verify(Why.ALTERNATIVES);
                var actual=line.provided(p.inputs);
                // The generator encodes the canonical stack. Ingredient.test alone may ignore an NBT difference.
                if (actual!=null && !chosen.equals(actual)) return Match.verify(Why.ALTERNATIVES);
            }
            if (line.section()==Section.INPUT) required.merge(chosen,Math.multiplyExact(line.amount(),scale),Math::addExact);
            else setup.merge(chosen,line.amount(),Math::addExact);
        }
        // Ingredient.test alone can ignore NBT. The physical keys and all quantities must agree as well.
        boolean billed=false;
        for (var entry:required.entrySet()) if (p.inputs.getOrDefault(entry.getKey(),0L)<entry.getValue())
            return marked ? Match.verify(Why.STALE) : null;
        for (var entry:p.inputs.entrySet()) {
            long extra=entry.getValue()-required.getOrDefault(entry.getKey(),0L);
            if (extra==0) continue;
            long n=setup.getOrDefault(entry.getKey(),0L);
            if (n==0 || extra!=n && (n>Long.MAX_VALUE/scale || extra!=n*scale)) return Match.verify(Why.AMBIGUOUS);
            if (!IvBuffers.isCircuit(entry.getKey())) billed=true;
        }
        if (!setup.keySet().containsAll(p.virtual.keySet())) return Match.verify(Why.AMBIGUOUS);
        if (!marked) {
            boolean missing=result==RecipeReview.Match.CHECK;
            for (var other:index.producing(p.primary)) {
                if (other==recipe.recipe || !p.types.isEmpty() && !p.types.contains(other.recipeType.registryName)) continue;
                if (p.types.isEmpty() && source.owner() instanceof org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine buffer
                        && buffer.getBoundProxyPositions().isEmpty() && source.machines().containsKey(type)
                        && !source.machines().containsKey(other.recipeType.registryName)) continue;
                var alt=index.parse(other);
                if (alt.unsupported() || alt.omitsOutputs(p)) continue;
                var test=alt.match(p);
                if (test==RecipeReview.Match.EXACT && missing) return null;
                if (test==RecipeReview.Match.EXACT || missing && test==RecipeReview.Match.CHECK) return Match.verify(Why.AMBIGUOUS);
            }
        }
        if (expected!=null && circuits.isEmpty()) return Match.verify(Why.CIRCUIT);
        Why basis=marked ? Why.MARKED : index.converted(key) ? Why.PROXY : Why.CONTENT;
        if (billed) return new Match(basis,Why.BILLED,false);
        return new Match(basis,result==RecipeReview.Match.CHECK ? Why.CATALYST : null,false);
    }
}
