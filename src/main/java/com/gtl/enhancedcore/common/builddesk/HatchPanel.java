package com.gtl.enhancedcore.common.builddesk;

import com.gtl.enhancedcore.common.builder.BuilderWire;
import net.minecraft.world.item.BlockItem;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.common.detection.DeskGeometry;
import com.gtl.enhancedcore.common.performance.TerminalKit;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;
import java.util.*;
import java.util.stream.Stream;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** Responsive tabbed editor. All list and map actions close over server-side entries. */
final class HatchPanel implements BuildDesk.Panel {
    enum Page { SCAN, START, CATALOG, LIST, MAP, BOOK, NETWORK, CHECK, CONFIRM, PLACE, RESULT }
    private final BuildDesk s;
    private final DeskGeometry geo;
    private final DeskGeometry.Cursor scan;
    private final HatchPlan plan;
    private final TerminalKit kit;
    private final HatchPresets presets;
    private Page page=Page.SCAN;
    private int progress, selectedPreset=-1, group, layer;
    private Block selected;
    private BlockPos focus;
    private Component note;
    private HatchWork work;
    private boolean confirmed, consumed;
    private final boolean useLoadout;

    private final TerminalLoadout loadout;
    private Map<Block,Integer> skipped = Map.of();

    HatchPanel(BuildDesk session, IMultiController c, AutoBuildSetting setting, boolean quick) {
        s=session;
        loadout = new TerminalLoadout(s.tool);
        useLoadout = quick;
        geo=new DeskGeometry(c,setting.getRepeatCount(),null,setting.isFlipped());
        scan=geo.new Cursor();
        plan=new HatchPlan(s.player,geo,setting);
        kit=new TerminalKit(s.player,geo.access,setting);
        presets=new HatchPresets(s.player);
    }

    @Override public boolean valid() {
        return s.player.distanceToSqr(geo.origin.getCenter())<=64 && DeskAccess.same(s.player,geo.controller)
                && (consumed || geo.same());
    }

    @Override public void tick() {
        if (page!=Page.SCAN && page!=Page.CHECK && page!=Page.PLACE) return;
        if (!valid()) { s.fail("stale"); return; }
        if (page==Page.SCAN && scan.step(plan::scan)) {
            if (useLoadout && loadout.total() > 0) applyLoadout();
            else { plan.reset(true); page=Page.START; }
            s.refresh();
        } else if (page==Page.CHECK && work.check()) {
            if (work.verified && confirmed) { page=Page.PLACE; consumed=true; }
            else page=Page.CONFIRM;
            s.refresh();
        } else if (page==Page.PLACE && work.tick()) {
            page=Page.RESULT; s.refresh();
            s.player.sendSystemMessage(result());
        }
        int now=page==Page.SCAN?scan.progress():work==null?0:page==Page.PLACE?100*work.paid/Math.max(1,work.work.size()):work.progress();
        if (progress/10!=now/10) { progress=now; s.refresh(); }
    }

    private Component result() {
        return tr("placed",work.paid-work.ports,work.ports,tr(work.matched?"yes":"no"),tr(work.formed?"yes":"no"),
                work.online,work.adaptive,work.effective,work.warnings);
    }

    private void open(Page p) { page=p; note=null; }
    private void edit(boolean read) {
        skipped = Map.of();
        plan.reset(read);
        selected=null;
        open(read?Page.LIST:Page.CATALOG);
    }

    private void applyLoadout() {
        selected = null;
        open(Page.LIST);
        skipped = loadout.fit(plan,kit);
        if (plan.error != null) return;
        for (var e : plan.wanted.entrySet()) {
            if (e.getValue() > plan.held.getOrDefault(e.getKey(),0) && AdaptivePlacement.slot(e.getKey()) >= 0) {
                var block=e.getKey();
                if (restoreBinding(block)) continue;
                selected = block;
                open(Page.NETWORK);
                return;
            }
        }
        startCheck(false);
    }
    private void solve() { note=null; plan.capacities.clear(); plan.solve(); }
    private void check(boolean confirm) {
        if (!confirm) {
            solve();
            if (plan.error==null) for (var e:plan.wanted.entrySet()) {
                var b=e.getKey();
                if (AdaptivePlacement.slot(b)>=0 && e.getValue()>plan.held.getOrDefault(b,0)
                        && !plan.bindings.containsKey(b) && !restoreBinding(b)) {
                    selected=b; open(Page.NETWORK); return;
                }
            }
        }
        startCheck(confirm);
    }
    private void startCheck(boolean confirm) {
        confirmed=confirm; progress=0;
        work=new HatchWork(plan,kit,confirm);
        open(Page.CHECK);
    }

    @Override public DeskPage view() {
        var v=new DeskPage("hatches",tr("machine",geo.controller.self().getDefinition().getBlock().getName(),
                geo.origin.toShortString(),tr("dir_"+geo.front.getName()),geo.flip?"↔":"",geo.slices(),geo.tier<0?"–":geo.tier));
        if (page==Page.SCAN || page==Page.CHECK || page==Page.PLACE) {
            v.note(page==Page.SCAN?"scanning":page==Page.CHECK?"checking":"placing",progress); return v;
        }
        if (page==Page.START) {
            if (loadout.total() > 0) v.row(null,tr("kit_use"),tr("kit_total",loadout.total()),false,this::applyLoadout);
            v.row(null,tr("blank"),tr("blank_hint"),false,()->edit(false));
            v.row(null,tr("read"),tr("read_hint",plan.held.values().stream().mapToInt(i->i).sum()),false,()->edit(true));
            v.row(null,tr("load"),tr("stored",presets.list().size()),false,()->open(Page.BOOK));
            v.text("note",plan.obstacle==null ? tr("retain") : plan.obstacle);
            return v;
        }
        if (page==Page.RESULT) {
            v.row(null,tr("body_done",work.paid-work.ports,work.ports),tr("formed",tr(work.matched?"yes":"no"),tr(work.formed?"yes":"no")),false,null);
            v.row(null,tr("network"),tr("effects",work.online,work.adaptive,work.effective,work.warnings),false,null);
            work.connections.forEach((block,tally)->{
                var grant=plan.checked.get(block);
                var title=block.getName().copy().append("  ").append(grant.online()?tr("frequency",grant.key().frequency()):tr("unbound"));
                var detail=grant.online()?tr("connected_count",tally[1],tally[0],tally[2]):tr("unbound");
                if (tally[2]>0) detail.append("  ").append(grant.label(AdaptivePlacement.slot(block)));
                v.row(block,title,detail,tally[2]>0,null);
            });
            v.text("note",work.problem==null?tr("retain"):work.problem);
            v.primary("close",()->s.finish(result())); return v;
        }
        if (page==Page.CONFIRM) {
            skipped.forEach((b,n) -> {
                boolean covered = com.gtl.enhancedcore.common.recipe.iv.IvNativeHatches.materials(b)
                        && !HatchCatalog.isolated(b) && plan.wanted.keySet().stream().anyMatch(HatchCatalog::isolated);
                v.row(b,tr("kit_skip",b.getName(),n),tr(covered?"kit_integrated":"auto_skip"),false,null);
            });
            for (var reason:plan.manualReasons) v.row(null,tr("needs_manual"),reason,false,null);
            if (plan.manual>plan.manualReasons.size()) v.row(null,tr("and_more",plan.manual-plan.manualReasons.size()),
                    tr("recheck_manual"),false,null);
            plan.conversions.forEach((old,b)->{
                if (plan.wanted.containsKey(b))
                    v.row(b,tr("equivalent",old.getName(),b.getName()),tr("legacy_hint"),false,null);
            });
            // Keep ports and shortages above the potentially long structural bill.
            var costs = new ArrayList<>(plan.cost.entrySet());
            costs.sort(Comparator.comparingInt(e -> work.missing.containsKey(e.getKey()) ? 0
                    : plan.wanted.containsKey(((BlockItem)e.getKey().getItem()).getBlock()) ? 1 : 2));
            for (var e:costs) {
                var key=e.getKey();
                Block b=((BlockItem)key.getItem()).getBlock();
                int lack=work.missing.getOrDefault(key,0);
                var detail=lack>0?tr("lack",lack):plan.checked.containsKey(b)
                        ? plan.checked.get(b).label(AdaptivePlacement.slot(b)):tr(kit.source());
                if (plan.wanted.containsKey(b)) detail = tr("kit_cost",plan.held.getOrDefault(b,0),plan.wanted.get(b),detail);
                var row = v.row(b,tr(s.player.isCreative()?"free_place":"take",
                        new BuilderWire.Need(key,e.getValue()).label(),e.getValue()),detail,false,null);
                row.putString("bill",lack>0?"missing":"take");
            }
            plan.returns.forEach((key,n)->v.row(((BlockItem)key.getItem()).getBlock(),
                    tr(s.player.isCreative()?"free_replace":"return",new BuilderWire.Need(key,n).label(),n),tr(kit.source()),false,null));
            plan.held.forEach((b,n)->v.row(b,tr("keep",b.getName(),n),tr("kit_kept",
                    Math.max(n,plan.wanted.getOrDefault(b,0))),false,null).putString("bill","kept"));
            v.text("note",work.problem!=null ? work.problem : work.work.isEmpty() ? tr("kit_done")
                    : tr("review",tr(kit.source()),plan.manual,plan.changeCount()).append("  ").append(tr("retain")));
            v.button("back",()->open(Page.LIST));
            v.primary("place",work.verified && !work.work.isEmpty()?()->check(true):null);
            return v;
        }
        if (page==Page.NETWORK) { network(v); return v; }
        if (page==Page.BOOK) { book(v); return v; }
        v.tab("catalog",page==Page.CATALOG,()->open(Page.CATALOG));
        v.tab("list",page==Page.LIST,()->open(Page.LIST));
        v.tab("map",page==Page.MAP,()->open(Page.MAP));
        v.tab("presets",false,()->open(Page.BOOK));
        v.tab("start",false,()->open(Page.START));
        if (page==Page.MAP) map(v,false);
        else {
            if (!plan.sites.isEmpty() && plan.sites.size()<=1536) {
                var filters=new net.minecraft.nbt.ListTag();
                for (int i=0;i<HatchCatalog.GROUPS.length;i++) {
                    String type=HatchCatalog.GROUPS[i];
                    if (!plan.catalog.types.containsValue(type)) continue;
                    int next=i;
                    var item=new net.minecraft.nbt.CompoundTag();
                    item.putString("key",type);
                    item.putBoolean("selected",page==Page.CATALOG && group==i);
                    item.putInt("act",v.run(()->{ group=next;open(Page.CATALOG); }));
                    filters.add(item);
                }
                v.data.put("filters",filters);
                map(v,true);
            }
            if (page==Page.CATALOG) {
                v.search();
                v.data.putString("group",HatchCatalog.GROUPS[group]);
                v.button("category",()->{
                    for(int i=0;i<HatchCatalog.GROUPS.length;i++) {
                        group=(group+1)%HatchCatalog.GROUPS.length;
                        if(plan.catalog.types.containsValue(HatchCatalog.GROUPS[group]))break;
                    }
                });
            }
            Stream<Block> stream=page==Page.CATALOG?plan.catalog.types.keySet().stream():
                    Stream.concat(plan.held.keySet().stream(),plan.wanted.keySet().stream()).distinct();
            stream.sorted(Comparator.comparing(HatchCatalog::id)).forEach(b->line(v,b));
            if (page==Page.LIST) {
                v.button("network",selected!=null && AdaptivePlacement.slot(selected)>=0
                        && plan.wanted.getOrDefault(selected,0)>plan.held.getOrDefault(selected,0)?()->open(Page.NETWORK):null);
                v.button("position",selected==null?null:()->locate(selected));
                if (plan.hasBadLocks()) v.button("release_locks",()->{plan.releaseBadLocks();solve();});
            }
            v.button("auto",()->{
                plan.pins.values().removeIf(port->!port.locked()); solve();
            });
            v.primary("check",()->check(false));
        }
        v.text("note",note!=null?note:plan.error!=null?plan.error:
                page==Page.MAP?tr("map_help"):tr("mode",tr(kit.source()),plan.changeCount(),plan.manual));
        return v;
    }

    private void line(DeskPage v,Block b) {
        int installed=plan.held.getOrDefault(b,0);
        int target=Math.max(installed,plan.wanted.getOrDefault(b,0));
        int add=target-installed;
        int lack=add>0?add-kit.count(new ItemStack(b),add):0;
        int slot=AdaptivePlacement.slot(b);
        var intent=plan.bindings.get(b);
        Component suffix=slot<0?Component.empty():installed>0 && add==0?tr("unchanged_binding"):intent==null ? tr(plan.unboundIntent.contains(b)?"confirm_unbound":"unset")
                :intent.equals(AdaptivePlacement.NONE)?tr("unbound"):tr("frequency",intent.frequency());
        var r=v.row(b,b.getName().copy().append("  ").append(HatchCatalog.variant(b)),
                tr("amounts",installed,target,plan.capacity(b),lack,suffix),selected==b,()->{
                    selected=b; focusOn(b);
                    if (page==Page.LIST && slot>=0 && add>0 && plan.catalog.types.containsKey(b)) open(Page.NETWORK);
                    else if (page==Page.LIST) locate(b);
                    else { note=tr(slot>=0?"adaptive_hint":"choose_hint",b.getName()); }
                });
        r.putString("category",plan.catalog.types.getOrDefault(b,"special"));
        v.adjust(r,add<=0?null:()->adjust(b,target-1),target>=1024 || !plan.catalog.types.containsKey(b)?null:()->adjust(b,target+1));
    }

    private void adjust(Block b,int n) {
        selected=b;
        int keep=Math.max(0,n-plan.held.getOrDefault(b,0));
        var pins=plan.pins.entrySet().stream().filter(e->e.getValue().block()==b)
                .sorted(Comparator.comparing(e->!e.getValue().locked())).toList();
        for (int i=keep;i<pins.size();i++) {
            if (pins.get(i).getValue().locked()) { note=tr("unlock_first",pins.get(i).getKey().toShortString()); return; }
            plan.pins.remove(pins.get(i).getKey());
        }
        if (n==0) { plan.wanted.remove(b); plan.bindings.remove(b); }
        else plan.wanted.put(b,n);
        solve();
        focusOn(b);
        if (AdaptivePlacement.slot(b)>=0 && n>plan.held.getOrDefault(b,0) && !plan.bindings.containsKey(b)
                && !restoreBinding(b)) open(Page.NETWORK);
    }

    private boolean restoreBinding(Block b) {
        if (plan.bindings.containsKey(b)) return true;
        // Imported layouts that request an unbound hatch still require explicit confirmation.
        if (plan.unboundIntent.contains(b)) return false;
        var key=AdaptivePlacement.remembered(s.player,AdaptivePlacement.slot(b));
        if (key==null) return false;
        plan.bindings.put(b,key);
        return true;
    }

    private void network(DeskPage v) {
        int slot=AdaptivePlacement.slot(selected);
        var keys=AdaptivePlacement.sticks(s.player).keySet();
        var preferred=AdaptivePlacement.remembered(s.player,slot);
        for (var key:keys) {
            var grant=AdaptivePlacement.check(s.player,slot,key);
            if (grant==null) continue;
            var r=v.row(null,tr("stick",tr(key.place()),key.slot()==0?"":key.slot(),tr(grant.access()),grant.access().equals("public")?"":grant.name(),key.frequency()),
                    grant.label(slot),key.equals(plan.bindings.get(selected)) || key.equals(preferred),grant.online()?()->{
                        if (!AdaptivePlacement.remember(s.player,slot,key)) {
                            plan.bindings.remove(selected);
                            note=tr("network_changed"); return;
                        }
                        plan.unboundIntent.remove(selected);
                        plan.bindings.put(selected,key); open(Page.LIST);
                    }:null);
            r.putString("item","gtmadvancedhatch:net_data_stick");
        }
        v.text("note",note!=null?note:AdaptivePlacement.hasPreference(s.player,slot) && preferred==null
                ?tr("network_changed"):tr(keys.isEmpty()?"no_flash":keys.size()>1?"many_flash":"choose_flash",selected.getName()));
        v.button("back",()->open(Page.LIST));
        v.button("unbound",()->{
            AdaptivePlacement.forget(s.player,slot);
            plan.bindings.put(selected,AdaptivePlacement.NONE); open(Page.LIST);
        });
        v.primary("refresh",()->{});
    }

    private void book(DeskPage v) {
        var entries=presets.list();
        for (int i=0;i<entries.size();i++) {
            var t=entries.getCompound(i);
            int index=i;
            v.row(null,Component.literal(t.getString("name")),tr(t.getBoolean("off")?"disabled":"enabled",
                    t.getList("ports",10).size()),selectedPreset==index,()->{selectedPreset=index;note=null;});
        }
        boolean chosen=selectedPreset>=0 && selectedPreset<entries.size();
        v.input(chosen?entries.getCompound(selectedPreset).getString("name"):"");
        v.button("back",()->open(Page.LIST));
        v.submit("save",name->{
            if (plan.hasBadLocks()) { note=tr("bad_locks"); return; }
            if (presets.save(plan,name)) { selectedPreset=presets.list().size()-1; note=tr("saved"); }
            else note=tr("bad_name");
        });
        v.submit("rename",chosen?name->note=tr(presets.rename(selectedPreset,name)?"saved":"bad_name"):null);
        v.button(chosen && entries.getCompound(selectedPreset).getBoolean("off")?"enable":"disable",
                chosen?()->presets.toggle(selectedPreset):null);
        v.primary("load",chosen && !entries.getCompound(selectedPreset).getBoolean("off")?()->{
            if (presets.apply(plan,selectedPreset)) { skipped=Map.of(); selected=null; open(Page.LIST); }
            else note=tr("incompatible");
        }:null);
        v.text("note",note==null?tr("privacy"):note);
    }

    private void locate(Block b) {
        open(Page.MAP);
        focusOn(b);
    }

    private void focusOn(Block b) {
        focus=plan.assigned.entrySet().stream().filter(e->e.getValue().block()==b).map(Map.Entry::getKey).findFirst()
                .orElseGet(()->plan.sites.values().stream().filter(site->site.installed()==b || site.fits(b))
                        .map(HatchPlan.Site::local).findFirst().orElse(null));
        if (focus!=null) layer=focus.getY();
    }

    private void map(DeskPage v,boolean preview) {
        var levels=new TreeSet<Integer>();
        for (var pos:plan.sites.keySet()) levels.add(pos.getY());
        if (levels.isEmpty()) { v.note("no_sites"); return; }
        if (!levels.contains(layer)) layer=levels.first();
        var cells=new net.minecraft.nbt.ListTag();
        v.data.put(preview?"preview":"map",cells);
        v.data.putInt("layer",layer);
        v.data.putInt("front",geo.localFace(geo.front));
        for (var site:plan.sites.values()) {
            var at=site.local();
            if (at.getY()!=layer) continue;
            var port=plan.assigned.get(at);
            Block b=port==null?site.installed():port.block();
            var point=new net.minecraft.nbt.CompoundTag();
            point.putInt("x",at.getX()); point.putInt("z",at.getZ());
            point.putInt("state",site.blocked()?4:site.installed()!=null?2:port!=null?3:selected==null || site.fits(selected)?1:0);
            point.putBoolean("selected",b!=null && b==selected);
            point.putBoolean("focus",at.equals(focus));
            point.putBoolean("lock",plan.excluded.contains(at) || port!=null && port.locked());
            point.putInt("face",port==null?geo.localFace(site.facing()):port.face());
            if (b!=null) point.putString("item",HatchCatalog.id(b));
            point.putInt("act",v.run(()->{
                if (preview) { open(Page.MAP);focus=at; if(b!=null)selected=b; }
                else point(site);
            }));
            cells.add(point);
        }
        if (preview) {
            v.data.putInt("down",levels.lower(layer)==null?-1:v.run(()->{layer=levels.lower(layer);focus=null;}));
            v.data.putInt("up",levels.higher(layer)==null?-1:v.run(()->{layer=levels.higher(layer);focus=null;}));
            return;
        }
        var current=focus==null?null:plan.sites.get(focus);
        boolean editable=current!=null && current.free() && focus.getY()==layer;
        var part=plan.assigned.get(focus);
        v.button("lower",levels.lower(layer)==null?null:()->{layer=levels.lower(layer);focus=null;});
        v.button("higher",levels.higher(layer)==null?null:()->{layer=levels.higher(layer);focus=null;});
        v.button("lock",!editable?null:()->{
            if (part==null) { if (!plan.excluded.add(focus)) plan.excluded.remove(focus); }
            else plan.pins.put(focus,new HatchPlan.Port(part.block(),part.face(),!part.locked()));
            solve();
        });
        v.button("rotate",!editable || part==null?null:()->{
            plan.pins.put(focus,new HatchPlan.Port(part.block(),(part.face()+1)%6,true)); solve();
        });
        v.primary("check",()->check(false));
    }

    private void point(HatchPlan.Site site) {
        var old=focus;
        focus=site.local();
        var existing=plan.assigned.get(focus);
        if (existing!=null) { selected=existing.block(); note=tr("move_hint",selected.getName()); return; }
        if (!site.free() || selected==null || !site.fits(selected) || plan.excluded.contains(focus)) {
            note=tr("conflict",site.pos().toShortString()); return;
        }
        var from=plan.assigned.get(old);
        if (from==null || from.block()!=selected || from.locked())
            old=plan.assigned.entrySet().stream().filter(e->e.getValue().block()==selected && !e.getValue().locked())
                    .map(Map.Entry::getKey).findFirst().orElse(null);
        if (old==null) { note=tr("unlock"); return; }
        plan.pins.remove(old);
        plan.pins.put(focus,new HatchPlan.Port(selected,geo.localFace(site.facing()),true));
        solve();
    }
}
