package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.PatternQuery.*;

import appeng.api.networking.IGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.helpers.patternprovider.PatternContainer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.CraftingRecipe;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Server-thread snapshot of visible physical slots, scoped to one actor, access path and grid generation. */
final class PatternScan {
    record Slot(ReviewAccess.Source source,int slot,AEItemKey pattern) {}
    record Page(Result result,int page,List<Location> locations) {
        Page(Status state,Why why) { this(Result.empty(state,why),0,List.of()); }
    }
    private record Inventory(ReviewAccess.Source source, AEItemKey[] keys, Object state, Map<Integer,Map<AEKey,Long>> setup) {}
    private record Unavailable(IGridNode node,boolean active,boolean visible) {}
    private final ServerPlayer player;
    private final PatternNetworks.Link link;
    private final ReviewIndex recipes;
    private final long generation;
    private final int routes;
    final long version;
    private final Set<Object> seen=Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Object> providers=Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Inventory> sources=new ArrayList<>();
    private final List<Unavailable> unavailable=new ArrayList<>();
    private final Map<AEKey,List<Slot>> products=new HashMap<>();
    private final Map<ResourceLocation,List<Slot>> crafting=new HashMap<>();
    private final Map<ResourceLocation,List<Slot>> marked=new HashMap<>();
    private Iterator<IGridNode> nodes;
    private int source,slot,checkSource,checkSlot,checkHidden,nextWatch;
    private boolean complete,invalid,incomplete;
    int lastUse;

    PatternScan(ServerPlayer player, PatternNetworks.Link link,long version) {
        this.player=player;
        this.link=link;
        this.version=version;
        this.recipes=ReviewScanner.index(player.server);
        this.generation=GridGeneration.of(link.grid()).enhancedcore$patterns();
        this.routes=RouteBook.get(player.server).revision();
        lastUse=player.server.getTickCount();
    }

    boolean current(PatternNetworks.Link current) {
        if (invalid || !current.valid() || current.info().ticket()!=link.info().ticket() || current.grid()!=link.grid()) return false;
        var counter=GridGeneration.of(link.grid());
        return counter.enhancedcore$topology()==link.topology() && counter.enhancedcore$patterns()==generation
                && routes==RouteBook.get(player.server).revision() && recipes==ReviewScanner.index(player.server);
    }
    boolean ready() { return complete && !invalid; }
    boolean partial() { return incomplete; }
    boolean includes(Object provider) { return ready() && sources.stream().anyMatch(i->i.source.owner()==provider); }
    void invalidate() { invalid=true; }
    private boolean readable(ReviewAccess.Source src) {
        return src.readable(player,link.hand(),link.grid()) && src.owner().getTerminalPatternInventory()==src.inventory();
    }
    void advance(long end) {
        if (invalid || !link.node().isActive() || link.node().getGrid()!=link.grid() || !current(link)) { invalid=true; return; }
        if (complete) { watch(end); return; }
        int steps=0;
        do {
            if (!recipes.ready()) { recipes.advance(); continue; }
            if (nodes==null) nodes=link.grid().getNodes().iterator();
            if (nodes.hasNext()) {
                var node=nodes.next();
                if (!(node.getOwner() instanceof PatternContainer owner) || !providers.add(owner)) continue;
                if (owner.getClass().getName().equals("com.extendedae_plus.content.ae2.MirrorPatternProviderBlockEntity"))
                    continue; // The remote mirror exposes no independently owned physical slots.
                boolean active=node.isActive(),visible=owner.isVisibleInTerminal();
                var src=active && visible ? ReviewAccess.inspect(player,link.hand(),node) : null;
                if (src==null || src.inventory()==null) {
                    unavailable.add(new Unavailable(node,active,visible));
                    if (visible) incomplete=true;
                    continue;
                }
                if (!seen.add(src.inventory())) continue;
                if (src.inventory().size()>65536) { incomplete=true; continue; }
                sources.add(new Inventory(src,new AEItemKey[src.inventory().size()],
                        new PatternLocations(player,link,src).state(),new HashMap<>()));
                continue;
            }
            if (source>=sources.size()) {
                complete=true; nodes=null; seen.clear();
                return;
            }
            var inv=sources.get(source);
            var src=inv.source();
            if ((slot==0 || steps==0) && !readable(src)) { invalid=true;return; }
            if (slot>=inv.keys.length) { ++source; slot=0;continue; }
            int i=slot++;
            var stack=src.inventory().getStackInSlot(i);
            if (stack.isEmpty()) continue;
            var physical=new Slot(src,i,inv.keys[i]=AEItemKey.of(stack.copy()));
            try {
                var p=PatternRead.read(src,i,stack);
                if (p.processing && src.owner() instanceof MEPatternBufferPartMachine b)
                    inv.setup.put(i,PatternRead.slotSupplies(b,i).local);
                if (p.broken || stack.getCount()!=1) { incomplete=true; continue; }
                if (p.processing) {
                    products.computeIfAbsent(p.primary,k->new ArrayList<>()).add(physical);
                    if (p.recipeId!=null) marked.computeIfAbsent(p.recipeId,k->new ArrayList<>()).add(physical);
                } else if (p.craftingId!=null) crafting.computeIfAbsent(p.craftingId,k->new ArrayList<>()).add(physical);
                else if (p.primary!=null) products.computeIfAbsent(p.primary,k->new ArrayList<>()).add(physical);
            } catch (RuntimeException malformed) {
                incomplete=true;
                GTLEnhancedcore.LOGGER.debug("Undecodable network pattern at {} / {}",src.pos(),i,malformed);
            }
        } while (++steps<4096 && System.nanoTime()<end);
    }

    /** Cover even inventories whose author omitted the AE provider update. No whole-grid poll. */
    private boolean excluded(Unavailable entry) {
        var node=entry.node();
        if (!(node.getOwner() instanceof PatternContainer owner) || node.getGrid()!=link.grid()
                || node.isActive()!=entry.active() || owner.isVisibleInTerminal()!=entry.visible()) return false;
        if (!entry.active() || !entry.visible()) return true;
        var src=ReviewAccess.inspect(player,link.hand(),node);
        return src==null || src.inventory()==null;
    }
    private boolean unchanged(Inventory inv) {
        return readable(inv.source) && inv.source.inventory().size()==inv.keys.length
                && inv.state.equals(new PatternLocations(player,link,inv.source).state());
    }
    private void watch(long end) {
        int now=player.server.getTickCount();
        if (!unavailable.isEmpty()) {
            if (!excluded(unavailable.get(checkHidden))) { invalid=true; return; }
            checkHidden=(checkHidden+1)%unavailable.size();
        }
        if (sources.isEmpty() || now<nextWatch) return;
        int budget=64;
        do {
            var inv=sources.get(checkSource);
            if ((checkSlot==0 || budget==64) && !unchanged(inv)) { invalid=true; return; }
            if (checkSlot<inv.keys.length) {
                int i=checkSlot++;
                if (!same(inv,i) || inv.setup.containsKey(i) && !inv.setup.get(i).equals(PatternRead.slotSupplies(
                        (MEPatternBufferPartMachine)inv.source.owner(),i).local)) { invalid=true;return; }
            }
            if (checkSlot>=inv.keys.length) {
                checkSlot=0;
                if (++checkSource>=sources.size()) { checkSource=0;nextWatch=now+8;return; }
            }
        } while (--budget>0 && System.nanoTime()<end);
    }
    private boolean same(Inventory inv,int i) {
        var stack=inv.source.inventory().getStackInSlot(i);
        var saved=inv.keys[i];
        return saved==null ? stack.isEmpty() : stack.getCount()==1 && saved.matches(stack);
    }
    boolean commitReady() {
        if (!ready() || incomplete || !current(link)) return false;
        for (var entry:unavailable) if (!excluded(entry)) { invalid=true;return false; }
        for (var inv:sources) {
            if (!unchanged(inv)) { invalid=true;return false; }
            for(int i=0;i<inv.keys.length;i++) if (!same(inv,i)) { invalid=true;return false; }
        }
        return true;
    }

    Page query(Key key,int page) {
        if (key.kind()==Kind.UNKNOWN) return new Page(Status.UNKNOWN,Why.UNSUPPORTED);
        if (!ready()) return new Page(Status.SCANNING,Why.NETWORK);
        var id=ResourceLocation.tryParse(key.id());
        if (id==null) return new Page(Status.UNKNOWN,Why.UNSUPPORTED);
        var slots=new LinkedHashSet<Slot>();
        PatternIdentity gt=null;
        if (key.kind()==Kind.CRAFT) {
            if (!(player.server.getRecipeManager().byKey(id).orElse(null) instanceof CraftingRecipe recipe)
                    || recipe.isSpecial() || !key.type().equals("minecraft:crafting")
                    || recipe.getResultItem(player.serverLevel().registryAccess()).isEmpty()) return new Page(Status.UNKNOWN,Why.UNSUPPORTED);
            slots.addAll(crafting.getOrDefault(id,List.of()));
        } else {
            if (recipes.ambiguous(key)) return new Page(Status.VERIFY,Why.AMBIGUOUS);
            var recipe=recipes.resolve(key);
            if (recipe==null) return new Page(Status.UNKNOWN,Why.STALE);
            gt=new PatternIdentity(recipes,recipe);
            for (var product:gt.outputs().keySet()) slots.addAll(products.getOrDefault(product,List.of()));
            slots.addAll(marked.getOrDefault(id,List.of()));
        }
        var result=new ArrayList<Location>();
        var uncertain=new ArrayList<Location>();
        var hosts=new IdentityHashMap<ReviewAccess.Source,PatternLocations>();
        for (var at:slots) {
            var src=at.source;
            if (!readable(src)) { invalid=true;return new Page(Status.CHANGED,Why.NETWORK); }
            var stack=src.inventory().getStackInSlot(at.slot);
            if (stack.getCount()!=1 || !at.pattern.matches(stack)) { invalid=true;return new Page(Status.CHANGED,Why.NETWORK); }
            var p=PatternRead.read(src,at.slot,stack);
            var match=gt!=null ? gt.test(p,src) : id.equals(p.craftingId) ? new PatternIdentity.Match(Why.CRAFT,null,false) : null;
            if (match==null) continue;
            var locator=hosts.computeIfAbsent(src,s->new PatternLocations(player,link,s));
            (match.doubtful()?uncertain:result).add(locator.locate(key,at.slot,match));
        }
        boolean doubtful=result.isEmpty() && !uncertain.isEmpty();
        if (doubtful) result=uncertain;
        if (result.isEmpty()) {
            if (incomplete) return new Page(Status.INCOMPLETE,Why.INCOMPLETE);
            var reason=gt==null ? null : gt.ifAbsent();
            if (reason!=null) return new Page(reason==Why.INCOMPLETE ? Status.INCOMPLETE :
                    reason==Why.SPECIAL ? Status.UNKNOWN : Status.VERIFY,reason);
            return new Page(Status.ABSENT,gt==null ? Why.CRAFT : Why.CONTENT);
        }
        int n=result.size();
        int usable=(int)result.stream().filter(Location::available).count();
        var best=result.stream().filter(Location::available).findFirst().orElse(result.getFirst());
        var status=doubtful ? Status.VERIFY : usable>0 ? Status.PRESENT : Status.STORED;
        var summary=new Result(status,best.basis(),best.use(),n,usable,incomplete);
        if (page<0) return new Page(summary,0,List.of());
        int actual=Math.min(page,(n-1)/PAGE);
        return new Page(summary,actual,List.copyOf(result.subList(actual*PAGE,Math.min(n,(actual+1)*PAGE))));
    }
}
