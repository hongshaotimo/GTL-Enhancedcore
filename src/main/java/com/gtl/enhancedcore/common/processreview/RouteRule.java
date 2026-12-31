package com.gtl.enhancedcore.common.processreview;

import appeng.api.stacks.AEKey;
import appeng.me.service.CraftingService;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.iv.IvBufferAccess;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** One published old method and the exact replacement chosen by the player. No item transfer or order mutation. */
final class RouteRule {
    final List<RouteSite> origins;
    final RouteSite target;
    final BlockPos controller;
    final ResourceLocation machine, recipe;
    final int circuit, fixed;
    private final Map<RouteSite,RouteSite.Live> cache = new HashMap<>();
    private FillRecipe prepared;
    private Conditions pinned;
    long created, restored;
    FillData.Reason issue=FillData.Reason.OK;
    int retryAt;

    private record Conditions(Map<AEKey,Long> local,Map<AEKey,Long> shared,Set<AEKey> virtual) {}

    RouteRule(List<RouteSite> origins, RouteSite target, BlockPos controller, ResourceLocation machine,
              ResourceLocation recipe, int circuit, int fixed) {
        this.origins=List.copyOf(origins);
        this.target=target;
        this.controller=controller.immutable();
        this.machine=machine;
        this.recipe=recipe;
        this.circuit=circuit;
        this.fixed=fixed;
    }

    void reset() {
        cache.clear();
        prepared=null;
        pinned=null;
        retryAt=0;
    }

    private RouteSite.Live resolve(MinecraftServer server, RouteSite site) {
        var live=site.resolve(server,cache.get(site));
        if (live==null) cache.remove(site);
        else cache.put(site,live);
        return live;
    }

    RoutePlans.Link check(MinecraftServer server, ReviewIndex index, boolean preview) {
        issue=FillData.Reason.OK;
        var to=resolve(server,target);
        if (to==null || !(to.container() instanceof MEPatternBufferPartMachine buffer)
                || !(to.grid().getCraftingService() instanceof CraftingService service)
                || !(ReviewAccess.machine(to.level(),controller) instanceof WorkableMultiblockMachine host)
                || !host.getDefinition().getId().equals(machine) || !host.getRecipeLogic().isWorkingEnabled()
                || !FillTarget.dedicated(host,buffer) || buffer instanceof IvBufferAccess bridge && bridge.iv$isFoaEnabled())
            return null;
        boolean isolated=IvBuffers.isolated(buffer);
        if (isolated) {
            var state=IvBuffers.state(buffer);
            if (state==null || !state.healthy() || !state.accepting || !state.dedicated()
                    || !state.owner.equals(IvBuffers.ownerKey(host)) || IvBuffers.controller(buffer)!=host) return null;
        }
        var product=to.pattern().getPrimaryOutput().what();
        var available=service.getCraftingFor(product);
        if (!available.contains(to.pattern()) || !RouteSite.allProviders(service,to.pattern(),List.of(to))) return null;
        if (prepared==null) {
            if (!(server.getRecipeManager().byKey(recipe).orElse(null) instanceof GTRecipe current)) return null;
            prepared=new FillRecipe(index,current,product);
        }
        if (prepared.circuit!=circuit || prepared.fixed.size()!=fixed
                || !prepared.published.equals(FillRecipe.Published.read(to.pattern()))) return null;
        issue=prepared.eligible(server,host,buffer);
        if (issue!=FillData.Reason.OK) return null;
        var supplies=PatternRead.supplies(buffer,target.address().slot());
        if (prepared.program!=null && !supplies.local.containsKey(prepared.program)) {
            issue=FillData.Reason.CIRCUIT;
            return null;
        }
        issue=prepared.check(supplies,isolated).reason();
        if (issue!=FillData.Reason.OK) return null;
        var conditions=new Conditions(supplies.local,supplies.shared,supplies.virtualInSlot);
        if (preview) pinned=conditions;
        else if (pinned!=null && !pinned.equals(conditions)) return null;
        var old=new ArrayList<RouteSite.Live>();
        for (var site:origins) {
            var from=resolve(server,site);
            if (from==null || from.grid()!=to.grid()) return null;
            old.add(from);
        }
        var prior=old.getFirst().pattern();
        // Hiding an old recipe must never remove a separately promised co-product.
        if (!prior.getPrimaryOutput().what().equals(product) || prior.getOutputs().length!=1
                || prior.equals(to.pattern()) || !available.contains(prior)
                || !RouteSite.allProviders(service,prior,old)) return null;
        return new RoutePlans.Link(service,prior,to.pattern());
    }

    void committed(long time) { created=time; pinned=null; }

    CompoundTag save() {
        var tag=new CompoundTag();
        var sites=new ListTag();
        for (var site:origins) sites.add(site.save());
        tag.put("origins",sites); tag.put("target",target.save());
        tag.putLong("controller",controller.asLong()); tag.putString("machine",machine.toString());
        tag.putString("recipe",recipe.toString()); tag.putInt("circuit",circuit); tag.putInt("fixed",fixed);
        tag.putLong("created",created); tag.putLong("restored",restored);
        return tag;
    }

    static RouteRule load(CompoundTag data) {
        var list=data.getList("origins",Tag.TAG_COMPOUND);
        if (list.isEmpty() || list.size()>RetireData.MAX_GROUP) throw new IllegalArgumentException("Invalid source count");
        var origins=new ArrayList<RouteSite>();
        for (int i=0;i<list.size();i++) origins.add(RouteSite.load(list.getCompound(i)));
        var rule=new RouteRule(origins,RouteSite.load(data.getCompound("target")),BlockPos.of(data.getLong("controller")),
                new ResourceLocation(data.getString("machine")),new ResourceLocation(data.getString("recipe")),
                data.getInt("circuit"),data.getInt("fixed"));
        rule.created=data.getLong("created"); rule.restored=data.getLong("restored");
        return rule;
    }
}
