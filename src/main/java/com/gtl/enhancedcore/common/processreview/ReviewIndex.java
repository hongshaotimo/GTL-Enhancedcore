package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeManager;

/** One lazy, incremental reverse index for the active server recipe generation. */
final class ReviewIndex {
    private final RecipeManager manager;
    private final Iterator<ResourceLocation> pending;
    private final Map<AEKey, List<GTRecipe>> outputs = new HashMap<>();
    private final Set<ResourceLocation> incomplete = new HashSet<>();
    private final Set<ResourceLocation> proxyIds = new HashSet<>();
    private final Map<PatternQuery.Key, GTRecipe> converted = new HashMap<>();
    private final Set<PatternQuery.Key> ambiguous = new HashSet<>();
    private final Map<ResourceLocation, RecipeReview> parsed = new LinkedHashMap<>(512, .75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<ResourceLocation, RecipeReview> entry) {
            return size() > 4096;
        }
    };
    int visited, skipped;

    ReviewIndex(RecipeManager manager) {
        this.manager = manager;
        pending = manager.getRecipeIds().iterator();
    }

    private final Iterator<com.gregtechceu.gtceu.api.recipe.GTRecipeType> types =
            com.gregtechceu.gtceu.api.registry.GTRegistries.RECIPE_TYPES.iterator();
    private Iterator<GTRecipe> proxies = Collections.emptyIterator();
    boolean ready() { return !pending.hasNext() && !proxies.hasNext() && !types.hasNext(); }

    void advance() {
        GTRecipe recipe;
        if (pending.hasNext()) {
            var next = manager.byKey(pending.next()).orElse(null);
            if (!(next instanceof GTRecipe gt)) return;
            recipe = gt;
        } else if (!proxies.hasNext()) {
            proxyIds.clear();
            proxies = types.next().getProxyRecipes().values().stream().flatMap(Collection::stream).iterator();
            return;
        } else {
            recipe = proxies.next();
            if (manager.byKey(recipe.id).orElse(null) instanceof GTRecipe direct && direct.recipeType == recipe.recipeType)
                return;
            var key = PatternQuery.Key.gt(recipe);
            var existing = converted.putIfAbsent(key,recipe);
            if (existing != null && existing != recipe) ambiguous.add(key);
            if (!proxyIds.add(recipe.id)) return;
        }
        var id = recipe.id;
        ++visited;
        if (recipe.recipeType.registryName == null) return;
        try {
            for (var key : IvRecipeInputs.outputs(recipe.outputs).keySet())
                outputs.computeIfAbsent(key, ignored -> new ArrayList<>()).add(recipe);
        } catch (RuntimeException unsupported) {
            incomplete.add(recipe.recipeType.registryName);
            if (++skipped == 1) GTLEnhancedcore.LOGGER.warn("Process terminal cannot index recipe {}", id, unsupported);
        }
    }

    RecipeReview parse(GTRecipe recipe) {
        RecipeReview cached = parsed.get(recipe.id);
        if (cached != null && cached.recipe == recipe) return cached;
        RecipeReview review = new RecipeReview(recipe);
        parsed.put(recipe.id, review);
        return review;
    }

    List<GTRecipe> producing(AEKey key) { return outputs.getOrDefault(key, List.of()); }
    boolean complete(ResourceLocation type) { return !incomplete.contains(type); }

    GTRecipe resolve(PatternQuery.Key key) {
        var id=ResourceLocation.tryParse(key.id());
        if (id==null || key.kind()!=PatternQuery.Kind.GT || ambiguous.contains(key)) return null;
        var actual=manager.byKey(id).orElse(null);
        if (actual instanceof GTRecipe gt && key.equals(PatternQuery.Key.gt(gt))) return gt;
        return converted.get(key);
    }
    boolean ambiguous(PatternQuery.Key key) { return ambiguous.contains(key); }
    boolean converted(PatternQuery.Key key) { return converted.containsKey(key); }

    // High-volume byproducts can have thousands of routes. Share one ordering per product in this scan.
    record Options(List<GTRecipe> routes, int connected) {
        static final Options EMPTY = new Options(List.of(), 0);
        int position(GTRecipe current) {
            if (current != null) for (int i=0; i<routes.size(); i++) if (routes.get(i)==current) return i;
            return -1;
        }
    }
    record Finding(State state, GTRecipe current, Options options, int excluded, int catalysts) {
        int size() { return options.routes.size()-(excluded<0 ? 0 : 1); }
        int connected() { return options.connected-(excluded>=0 && excluded<options.connected ? 1 : 0); }
        GTRecipe choice(int index) { return options.routes.get(excluded>=0 && index>=excluded ? index+1 : index); }
    }

    Options options(AEKey product, Map<ResourceLocation, String> machines, Map<ResourceLocation, String> filter) {
        var choices = new ArrayList<GTRecipe>();
        int connected = 0;
        for (var recipe : outputs.getOrDefault(product,List.of())) {
            if (!filter.isEmpty() && !filter.containsKey(recipe.recipeType.registryName)) continue;
            if (machines.containsKey(recipe.recipeType.registryName)) connected++;
            choices.add(recipe);
        }
        choices.sort(Comparator.<GTRecipe, Boolean>comparing(r -> !machines.containsKey(r.recipeType.registryName))
                .thenComparing(r -> r.recipeType.registryName).thenComparing(r -> r.id));
        return new Options(List.copyOf(choices), connected);
    }

    Finding analyze(PatternRead p, ReviewAccess.Source source, Options options) {
        if (p.broken) return new Finding(State.BROKEN, null, Options.EMPTY, -1, 0);
        if (!p.processing) return new Finding(State.STANDARD, null, Options.EMPTY, -1, 0);
        List<GTRecipe> available = outputs.getOrDefault(p.primary, List.of());
        List<GTRecipe> exact = new ArrayList<>(), possible = new ArrayList<>();
        boolean special = p.special;
        for (var r : available) {
            if (!p.types.isEmpty() && !p.types.contains(r.recipeType.registryName)) continue;
            try {
                switch (parse(r).match(p)) {
                    case EXACT -> exact.add(r);
                    case CHECK -> possible.add(r);
                    case UNSUPPORTED -> special = true;
                    default -> {}
                }
            } catch (RuntimeException unsupported) {
                special = true;
            }
        }
        // A marker may disambiguate otherwise identical recipes only after checking the actual slot.
        if (p.recipeId!=null && p.types.size()==1) {
            var key=new PatternQuery.Key(PatternQuery.Kind.GT,p.types.iterator().next().toString(),p.recipeId.toString());
            var marked=resolve(key);
            if (marked!=null && (exact.contains(marked) || possible.contains(marked))) {
                var proof=new PatternIdentity(this,marked).test(p,source);
                if (proof!=null && !proof.doubtful() && proof.basis()==PatternQuery.Why.MARKED) {
                    boolean installed=exact.contains(marked);
                    exact.clear(); possible.clear();
                    (installed?exact:possible).add(marked);
                }
            }
        }
        var best = exact.isEmpty() ? possible : exact;
        if (best.size()>1 && best.stream().anyMatch(r -> !parse(r).omitsOutputs(p)))
            best = best.stream().filter(r -> !parse(r).omitsOutputs(p)).toList();
        boolean dedicated = source.owner() instanceof org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine b
                && !source.machines().isEmpty() && b.getBoundProxyPositions().isEmpty();
        var here = best.stream().filter(r -> source.machines().containsKey(r.recipeType.registryName)).toList();
        if (dedicated && !here.isEmpty()) best = here;
        GTRecipe current = best.size() == 1 ? best.getFirst() : null;
        State state;
        if (best.size() > 1) {
            var common = parse(best.getFirst());
            if (best.stream().skip(1).allMatch(r -> common.sameMaterials(parse(r)))) {
                state = State.COMMON;
                current = best.getFirst();
            } else state = State.MULTIPLE;
        }
        else if (current == null) state = special || !Collections.disjoint(p.types, incomplete) ? State.SPECIAL
                : p.types.isEmpty() ? State.CUSTOM : State.STALE;
        else if (dedicated && here.isEmpty()) state = State.WRONG_HOST;
        else if (exact.isEmpty()) state = State.CATALYST;
        else if (parse(current).uncertain()) state = State.CHANCE;
        else if (parse(current).omitsOutputs(p)) state = State.PARTIAL;
        else state = State.MATCH;

        int catalysts = current == null ? p.virtual.size() : parse(current).catalystCount();
        return new Finding(state, current, options, state==State.COMMON ? -1 : options.position(current), catalysts);
    }
}
