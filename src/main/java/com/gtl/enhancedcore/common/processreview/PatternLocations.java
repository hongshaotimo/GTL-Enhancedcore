package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.PatternQuery.*;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import com.gtl.enhancedcore.mixin.processreview.BufferRouteAccess;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferProxyPartMachine;

/** Location and availability are observations at query time. Unknown hosts never inherit a nearby name. */
final class PatternLocations {
    private static final Method NAME=names();
    private static Method names() {
        try {
            return Class.forName("com.gtl.enhancedcore.common.grid.GridInsights",false,PatternLocations.class.getClassLoader())
                    .getMethod("customName",MetaMachine.class);
        } catch (ReflectiveOperationException absent) { return null; }
    }
    private static String custom(MetaMachine machine) {
        if (machine!=null && NAME!=null) try {
            if (NAME.invoke(null,machine) instanceof String name) return trim(name,160);
        } catch (ReflectiveOperationException unavailable) { return ""; }
        return "";
    }
    static String trim(String name,int n) { return name==null ? "" : name.substring(0,Math.min(n,name.length())); }

    private final ServerPlayer player;
    private final PatternNetworks.Link link;
    private final ReviewAccess.Source src;
    private final Map<MetaMachine,BlockPos> confirmed=new LinkedHashMap<>();
    private boolean uncertain;
    private BlockPos proxy;

    PatternLocations(ServerPlayer player, PatternNetworks.Link link, ReviewAccess.Source source) {
        this.player=player;
        this.link=link;
        this.src=source;
        if (src.owner() instanceof MEPatternBufferPartMachine b) {
            controllers(b,null);
            for (var pos:b.getBoundProxyPositions()) {
                if (read(pos) instanceof MEPatternBufferProxyPartMachine part && b.getPos().equals(part.getBufferPos())) {
                    if (proxy==null) proxy=pos;
                    controllers(part,pos);
                } else uncertain=true;
            }
        } else if (src.owner() instanceof PatternProviderLogicHost provider) {
            for (var side:provider.getTargets()) {
                var machine=read(src.pos().relative(side));
                if (machine==null) continue;
                if (machine instanceof MultiblockPartControllerPositionsAccessor part) controllers(part,null);
                else if (!(machine instanceof WorkableMultiblockMachine work) || work.isFormed()) {
                    if (!ReviewAccess.types(machine).isEmpty()) confirmed.put(machine,null);
                }
            }
        }
    }
    private record Host(MetaMachine machine,BlockPos proxy,boolean enabled,Object mode) {}
    private record State(List<Host> hosts,boolean incomplete,boolean isolated,boolean accepting,Map<?,?> shared) {}

    /** These changes need not cause an AE publication, but they affect the generator's cached counts. */
    Object state() {
        var hosts=new ArrayList<Host>();
        confirmed.forEach((machine,via)->{
            if (machine instanceof WorkableMultiblockMachine m)
                hosts.add(new Host(m,via,m.getRecipeLogic().isWorkingEnabled(),m.getRecipeType()));
            else hosts.add(new Host(machine,via,true,null));
        });
        if (src.owner() instanceof MEPatternBufferPartMachine b) {
            var contents=new PatternRead();
            contents.readShared(b);
            boolean isolated=IvBuffers.isolated(b);
            var state=isolated ? IvBuffers.state(b) : null;
            return new State(hosts,uncertain,isolated,state!=null && state.healthy() && state.accepting && state.dedicated(),contents.shared);
        }
        return new State(hosts,uncertain,false,false,Map.of());
    }

    private MetaMachine read(BlockPos pos) {
        return ReviewAccess.mayRead(player,link.hand(),src.level(),pos) ? ReviewAccess.machine(src.level(),pos) : null;
    }
    private void controllers(Object part,BlockPos via) {
        var attached=((MultiblockPartControllerPositionsAccessor)part).enhancedcore$getControllerPositions();
        for (var pos:attached) {
            if (read(pos) instanceof WorkableMultiblockMachine m && m.isFormed() && m.getParts().contains(part)) {
                if (!confirmed.containsKey(m)) confirmed.put(m,via);
            } else uncertain=true;
        }
    }
    Location locate(Key key,int slot, PatternIdentity.Match match) {
        var stack=src.inventory().getStackInSlot(slot);
        var machine=!uncertain && confirmed.size()==1 ? confirmed.keySet().iterator().next() : null;
        var level=src.level().dimension().location().toString();
        var at=new RouteSite.Address(level,src.pos(),src.side(),slot);
        var book=RouteBook.get(player.server);
        Why route=book.routing(at,src,stack);
        boolean billed=match.issue()==Why.BILLED;
        Why why=billed ? null : match.issue();
        String name=src.name();
        boolean assembly=src.owner() instanceof MEPatternBufferPartMachine;
        IPatternDetails details;
        if (src.owner() instanceof MEPatternBufferPartMachine b) {
            if (b.getCustomName()!=null && !b.getCustomName().isBlank()) name=b.getCustomName();
            details=((BufferRouteAccess)b).enhancedcore$patternsBySlot().get(slot);
            if (BufferSorting.blocked(b)) why=Why.PAUSED;
            if (why==null && machine==null) why=uncertain || !confirmed.isEmpty() ? Why.MULTIPLE : Why.UNFORMED;
            if (why==null && IvBuffers.isolated(b)) {
                var state=IvBuffers.state(b);
                if (state==null || !state.healthy() || !state.accepting || !state.dedicated()) why=Why.PAUSED;
            }
        } else {
            details=PatternDetailsHelper.decodePattern(stack.copy(),src.level(),false);
            if (details!=null && src.owner() instanceof PatternProviderLogicHost host
                    && !host.getLogic().getAvailablePatterns().contains(details)) details=null;
        }
        // An omnidirectional provider can serve unrelated machines. Its one nearby GT machine
        // cannot explain every card. Only a compatible destination is evidence for this recipe.
        if (machine!=null && (key.kind()!=Kind.GT
                || ReviewAccess.types(machine).keySet().stream().noneMatch(t->t.toString().equals(key.type())))) {
            if (!assembly) machine=null;
            else if (why==null) why=Why.MODE;
        }
        if (why==null && machine instanceof WorkableMultiblockMachine host) {
            if (!host.getRecipeLogic().isWorkingEnabled()) why=Why.PAUSED;
            else if (assembly && !IvBuffers.isolated((MEPatternBufferPartMachine)src.owner()) && key.kind()==Kind.GT
                    && !key.type().equals(host.getRecipeType().registryName.toString())) why=Why.MODE;
        }
        if (why==null) {
            var service=link.grid().getCraftingService();
            if (details==null || details.getPrimaryOutput()==null) why=Why.UNPUBLISHED;
            else {
                var product=details.getPrimaryOutput().what();
                var patterns=service.getCraftingFor(product);
                if (!patterns.contains(details)) why=Why.UNPUBLISHED;
                else if (!RoutePlans.select(service,product,patterns).contains(details)) why=Why.RETIRED;
                else if (route!=null) why=Why.FALLBACK;
            }
        }
        boolean usable=why==null || why==Why.FALLBACK;
        if (why==null && billed) why=Why.BILLED;
        if (why==null) why=machine==null ? confirmed.size()>1 ? Why.MULTIPLE : Why.NO_HOST : Why.READY;
        return new Location(trim(name,160),level,src.pos(),src.side(),slot,
                machine==null ? "" : machine.getDefinition().getId().toString(),custom(machine),
                machine==null ? null : machine.getPos(),machine==null ? proxy : confirmed.get(machine),
                match.basis(),why,usable);
    }
}
