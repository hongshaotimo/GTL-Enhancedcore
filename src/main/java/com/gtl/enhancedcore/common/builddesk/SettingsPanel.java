package com.gtl.enhancedcore.common.builddesk;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import java.util.*;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

final class SettingsPanel implements BuildDesk.Panel {
    private static final int MAX=128;
    private final BuildDesk s;
    private final IMultiController source;
    private final Map<String,String> original;
    private final Map<String,Object> originParts;
    private final Map<BlockPos,Map<String,Object>> parts=new HashMap<>();
    private final Map<String,String> selected=new LinkedHashMap<>();
    private final Map<BlockPos,IMultiController> targets=new LinkedHashMap<>();
    private final Map<BlockPos,Map<String,String>> before=new LinkedHashMap<>();
    private final Map<BlockPos,String> result=new LinkedHashMap<>();
    private int tab, unloaded;
    private boolean sameOnly, done;
    private String message="copy_hint";

    SettingsPanel(BuildDesk s,IMultiController source) {
        this.s=s; this.source=source;
        var settings=new MachineSettings(s.player,source);
        original=settings.values();
        originParts=settings.owners();
    }

    @Override public boolean valid() {
        return DeskAccess.same(s.player,source) && s.player.distanceToSqr(source.self().getPos().getCenter())<=128*128;
    }

    private void choose(BlockPos pos) {
        if (targets.size()>=MAX) { message="too_many_targets"; return; }
        if (MetaMachine.getMachine(s.level,pos) instanceof IMultiController target && source!=target)
            targets.put(pos,target);
        else message="controller";
        tab=1;
    }

    private void consecutive(BlockPos pos) {
        tab=1;
        if (!valid() || pos.equals(source.self().getPos())) return;
        choose(pos);
        if (targets.size()>=MAX) { message="too_many_targets"; return; }
        s.pick("choose_more",this::consecutive,true);
        s.player.displayClientMessage(tr("picked_count",targets.size()),true);
    }

    private void area(BlockPos a,BlockPos b) {
        if (Math.abs(a.getX()-b.getX())>96 || Math.abs(a.getZ()-b.getZ())>96 || Math.abs(a.getY()-b.getY())>96) {
            message="area_limit"; return;
        }
        var lo=new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
        var hi=new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));
        unloaded=0;
        for (var cp:ChunkPos.rangeClosed(new ChunkPos(lo),new ChunkPos(hi)).toList()) {
            var chunk=s.level.getChunkSource().getChunkNow(cp.x,cp.z);
            if (chunk==null) { unloaded++; continue; }
            for (var entry:List.copyOf(chunk.getBlockEntities().entrySet())) {
                var at=entry.getKey();
                if (at.getX()<lo.getX() || at.getY()<lo.getY() || at.getZ()<lo.getZ() ||
                        at.getX()>hi.getX() || at.getY()>hi.getY() || at.getZ()>hi.getZ()) continue;
                if (entry.getValue() instanceof IMachineBlockEntity be && be.getMetaMachine() instanceof IMultiController c
                        && c!=source && DeskAccess.allowed(s.player,at,false)) choose(at);
            }
        }
        tab=1;
    }

    private boolean same(IMultiController c) { return c.self().getDefinition().getId().equals(source.self().getDefinition().getId()); }
    private void apply() {
        if (done || selected.isEmpty()) return;
        done=true;
        var liveSource=new MachineSettings(s.player,source);
        if (!liveSource.stillOwns(originParts,selected.keySet()) ||
                !liveSource.values().entrySet().containsAll(selected.entrySet())) {
            message="source_changed"; return;
        }
        for (var e:targets.entrySet()) {
            var c=e.getValue();
            if (!before.containsKey(e.getKey()) || !same(c)) continue;
            if (!valid()) {result.put(e.getKey(),"denied");continue;}
            String status;
            if (!DeskAccess.same(s.player,c)) status="denied";
            else {
                try {
                    var now=new MachineSettings(s.player,c);
                    status=now.stillOwns(parts.get(e.getKey()),selected.keySet())
                            && now.values().equals(before.get(e.getKey()))?now.apply(selected):"changed_write";
                } catch (RuntimeException failure) {
                    com.gtl.enhancedcore.GTLEnhancedcore.LOGGER.warn("Setting change stopped at {}",e.getKey(),failure);
                    status="readback";
                }
            }
            result.put(e.getKey(),status);
        }
        message="complete";
    }

    @Override public DeskPage view() {
        var v=new DeskPage("copy",tr("source",source.self().getDefinition().getBlock().getName(),source.self().getPos().toShortString()));
        if (!done) {
            v.tab("fields",tab==0,()->tab=0);
            v.tab("targets",tab==1,()->tab=1);
            v.tab("review_copy",tab==2,()->tab=2);
        }
        if (tab==0) {
            original.forEach((key,value)->v.row(null,tr(key),MachineSettings.display(key,value),selected.containsKey(key),()->{
                if (selected.remove(key)==null) selected.put(key,value);
            }));
            v.note(original.isEmpty()?"unsupported":"copy_hint");
        } else {
            if (!done) { before.clear();parts.clear(); }
            for (var e:targets.entrySet()) {
                var c=e.getValue();
                var pos=e.getKey();
                if (sameOnly && !same(c)) continue;
                boolean allowed=DeskAccess.same(s.player,c);
                var settings=allowed?new MachineSettings(s.player,c):null;
                String reason=!allowed?"denied":!same(c)?"different":settings.reason(selected);
                if (!done && reason.equals("ok")) { before.put(pos,settings.values());parts.put(pos,settings.owners()); }
                var values=allowed?settings.values():Map.<String,String>of();
                var name=Component.literal(pos.toShortString()+"  ");
                if (allowed) name.append(c.self().getDefinition().getBlock().getName()).append("  ");
                name.append(tr(result.getOrDefault(pos,reason)));
                var detail=Component.empty();
                if (allowed) {
                    for (var v1:selected.entrySet()) {
                        String k=v1.getKey();
                        var prev=done?before.getOrDefault(pos,values):values;
                        detail.append(tr(k)).append(" ").append(MachineSettings.display(k,prev.get(k))).append(" → ")
                                .append(MachineSettings.display(k,v1.getValue())).append("  ");
                        if (done) detail.append("[").append(MachineSettings.display(k,values.get(k))).append("] ");
                    }
                }
                v.row(allowed?c.self().getDefinition().getBlock():null,name,detail,reason.equals("ok"),
                        tab==1?()->targets.remove(pos):null);
            }
            v.note(message.equals("copy_hint")?tab==2?"range_review":"range_info":message,targets.size(),unloaded,before.size());
        }
        if (done) v.button("close",()->s.finish(tr("complete")));
        else if (tab==2) {
            v.button("back",()->tab=1);
            v.primary("write",before.isEmpty() || selected.isEmpty()?null:this::apply);
        } else {
            v.button("pick",()->s.pick("choose_target",this::choose));
            v.button("chain",()->{tab=1;s.pick("choose_more",this::consecutive,true);});
            v.button("area",()->s.pick("first",a->s.pick("second",b->area(a,b))));
            v.button(sameOnly?"all":"same",()->{sameOnly=!sameOnly;tab=1;});
            v.primary("review_copy",selected.isEmpty() || targets.isEmpty()?null:()->tab=2);
        }
        return v;
    }
}
