package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.SortData.*;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferProxyPartMachine;
import com.gtl.enhancedcore.mixin.processreview.*;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** Stable permutation of the unlocked seats. Empty source slots participate in the bijection. */
final class SortPlan {
    private static final String MULTIPLE="*", UNKNOWN="?";
    private final MESuperPatternBufferPartMachine buffer;
    private final ReviewAccess.Source source;
    private final ReviewIndex index;
    private final BitSet pinned;
    private final int revision;
    private final Map<ResourceLocation,Set<String>> machines=new HashMap<>();
    private final Map<ResourceLocation,Set<String>> attached=new HashMap<>();
    private boolean uncertainHost;
    boolean indexing;
    private final List<SortSlot> before=new ArrayList<>();
    private final List<ReviewData.IconKey> icons=new ArrayList<>();
    private final List<String> groups=new ArrayList<>();
    private final List<Lock> locks=new ArrayList<>();
    private final int[] destinations;
    final BufferSorting.Options options;
    int moving,locked;
    final long topology;
    final appeng.api.networking.IGrid grid;

    SortPlan(BufferSorting state,BufferSorting.Options options) {
        this.options=options.copy();
        buffer=state.buffer;
        int size=state.size();
        destinations=new int[size];
        var level=(ServerLevel)buffer.getLevel();
        grid=buffer.getMainNode().getGrid();
        topology=grid==null?0:GridGeneration.of(grid).enhancedcore$topology();
        var book=RouteBook.get(level.getServer());
        pinned=book.protectedSlots(level.dimension().location().toString(),buffer.getPos(),size);
        revision=book.revision();
        index=options.mode==Mode.PRODUCT ? null : ReviewScanner.index(level.getServer());
        source=new ReviewAccess.Source(buffer.getMainNode().getNode(),buffer,level,buffer.getPos(),-1,
                "",buffer.getTerminalPatternInventory(),Map.of());
        if (options.mode==Mode.MACHINE) {
            findHosts(level,buffer);
            for (var pos:buffer.getBoundProxyPositions()) {
                if (ReviewAccess.machine(level,pos) instanceof MEPatternBufferProxyPartMachine proxy
                        && buffer.getPos().equals(proxy.getBufferPos())) findHosts(level,proxy);
                else uncertainHost=true;
            }
            for(var def:GTRegistries.MACHINES) {
                var types=def.getRecipeTypes();
                if (types==null) continue;
                for (var type:types) if (type!=null && type.registryName!=null)
                    machines.computeIfAbsent(type.registryName,k->new HashSet<>()).add(def.getId().toString());
            }
        }
        for (int i=0;i<size;i++) describe(i);
        arrange();
    }

    private void findHosts(ServerLevel level,Object part) {
        for (var pos:((MultiblockPartControllerPositionsAccessor)part).enhancedcore$getControllerPositions()) {
            if (ReviewAccess.machine(level,pos) instanceof WorkableMultiblockMachine machine && machine.isFormed()
                    && machine.getParts().contains(part)) {
                ReviewAccess.types(machine).forEach((type,id)->attached.computeIfAbsent(type,k->new HashSet<>()).add(id));
            } else uncertainHost=true;
        }
    }

    private void describe(int slot) {
        Lock lock=pinned.get(slot)?Lock.ROUTE:Lock.NONE;
        ReviewData.IconKey icon=null;
        String group=UNKNOWN;
        SortSlot image=null;
        try {
            image=SortSlot.read(buffer,slot);
            Object[] slots=buffer.getInternalInventory();
            if (SortSlot.busy(slots[slot])) lock=Lock.STOCK;
            else if (image.empty()) {
                if (image.preset()) lock=Lock.PRESET;
            } else {
                var actual=buffer.getPatternInventory().getStackInSlot(slot);
                var p=PatternRead.read(source,slot,actual);
                if (p.broken || actual.getCount()!=1 || !image.fits(buffer,slot)
                        || ((BufferRouteAccess)(Object)buffer).enhancedcore$patternsBySlot().get(slot)==null)
                    lock=Lock.FAULT;
                icon=PatternRead.icon(p.primary);
                group=group(p);
            }
        } catch (RuntimeException invalid) { lock=Lock.FAULT; }
        if (lock==Lock.NONE && options.locked.get(slot)) lock=Lock.MANUAL;
        before.add(image);icons.add(icon);groups.add(group);locks.add(lock);destinations[slot]=slot;
        if (lock!=Lock.NONE) locked++;
    }
    private String group(PatternRead p) {
        if (p.broken) return UNKNOWN;
        // Registry names are invariant across server/client language and resource packs.
        if (options.mode==Mode.PRODUCT) return p.primary.getId().toString();
        if (p.craftingId!=null) return options.mode==Mode.TYPE?"minecraft:crafting":"ae2:molecular_assembler";
        var types=p.types;
        if (types.isEmpty() && p.processing && !index.ready()) { indexing=true;return UNKNOWN; }
        if (types.isEmpty() && index.ready()) {
            var finding=index.analyze(p,source,ReviewIndex.Options.EMPTY);
            if (finding.state()==ReviewData.State.MATCH && finding.current()!=null)
                types=Set.of(finding.current().recipeType.registryName);
        }
        Set<String> keys=new HashSet<>();
        for (var type:types) {
            if (options.mode==Mode.TYPE) keys.add(type.toString());
            else if (!uncertainHost && attached.containsKey(type)) keys.addAll(attached.get(type));
            else keys.addAll(machines.getOrDefault(type,Set.of()));
        }
        return keys.isEmpty()?UNKNOWN:keys.size()>1?MULTIPLE:keys.iterator().next();
    }
    private static int rank(String group) { return UNKNOWN.equals(group)?2:MULTIPLE.equals(group)?1:0; }
    private void arrange() {
        var sources=new ArrayList<Integer>();
        var space=new ArrayList<Integer>();
        var blanks=new ArrayList<Integer>();
        for (int i=0;i<destinations.length;i++) if (locks.get(i)==Lock.NONE) {
            if (before.get(i).empty()) {
                if (options.compact) { space.add(i);blanks.add(i); }
            } else { sources.add(i);space.add(i); }
        }
        sources.sort((a,b)->{
            String x=groups.get(a), y=groups.get(b);
            int rank=Integer.compare(rank(x),rank(y));
            if (rank!=0) return rank;
            return options.descending?y.compareTo(x):x.compareTo(y);
        });
        sources.addAll(blanks);
        for (int i=0;i<sources.size();i++) {
            int from=sources.get(i),to=space.get(i);
            destinations[from]=to;
            if (to!=from && !before.get(from).empty()) moving++;
        }
        var check=new BitSet(destinations.length);
        for(int dest:destinations) check.set(dest);
        if (check.cardinality()!=destinations.length) throw new IllegalStateException("Sort requires a permutation");
    }
    Page page(long token,int number,Result status,boolean pending) {
        int n=Math.max(0,Math.min((before.size()-1)/PAGE,number));
        var rows=new ArrayList<Row>();
        for(int i=n*PAGE;i<Math.min((n+1)*PAGE,before.size());i++) {
            var image=before.get(i);
            rows.add(new Row(i,destinations[i],locks.get(i),options.locked.get(i),icons.get(i),
                    PatternLocations.trim(groups.get(i),512),image==null?-1:image.program(),image==null?0:image.fixed()));
        }
        return new Page(token,options.mode,options.descending,options.compact,options.auto,pending,status,
                n,before.size(),moving,locked,rows);
    }
    boolean same(SortPlan other) {
        return !indexing && !other.indexing && grid==other.grid && topology==other.topology && revision==other.revision && index==other.index
                && before.equals(other.before) && locks.equals(other.locks) && groups.equals(other.groups)
                && Arrays.equals(destinations,other.destinations);
    }
    Map<Integer,SortSlot> moves(boolean original) {
        var map=new LinkedHashMap<Integer,SortSlot>();
        for (int i=0;i<destinations.length;i++) if (destinations[i]!=i)
            map.put(original?i:destinations[i],before.get(i));
        return map;
    }
}
