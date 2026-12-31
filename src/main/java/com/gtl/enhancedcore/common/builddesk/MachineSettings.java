package com.gtl.enhancedcore.common.builddesk;

import com.gregtechceu.gtceu.api.capability.IParallelHatch;
import com.gregtechceu.gtceu.api.machine.feature.IOverclockMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.common.cover.MachineControllerCover;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine;
import com.gtl.enhancedcore.mixin.gtceu.DeskParallelAccessor;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import com.gtladd.gtladditions.common.machine.multiblock.part.SuperParallelHatchPartMachine;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.api.machine.trait.IBatchMachine;
import java.util.*;
import java.util.function.*;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** Narrow, typed whitelist of native player configuration. Never apply item or block-entity tags. */
final class MachineSettings {
    record Field(Object holder, Supplier<String> get, Predicate<String> accepts, Consumer<String> write) {}
    final Map<String,Field> fields=new LinkedHashMap<>();
    final IMultiController machine;
    final ServerPlayer player;
    MachineSettings(ServerPlayer player,IMultiController c) {
        this.player=player;
        machine=c;
        if (c instanceof IRecipeLogicMachine m && m.getRecipeTypes().length>1 && m.getRecipeType()!=null) {
            fields.put("recipe",new Field(m,()->m.getRecipeType().registryName.toString(),
                    id->recipe(m,id)>=0,id->m.setActiveRecipeType(recipe(m,id))));
        }
        if (c instanceof IOverclockMachine oc && oc.getMaxOverclockTier()>oc.getMinOverclockTier()) {
            number("overclock",oc,oc::getOverclockTier,oc::setOverclockTier,oc.getMinOverclockTier(),oc.getMaxOverclockTier());
        }
        if (c instanceof IBatchMachine b && b.supportsBatchProcessing() && b.canConfigureBatchProcessing())
            toggle("batch",b,b::isBatchEnabled,b::setBatchEnabled);
        var parallels=c.getParts().stream().map(part->part.self()).filter(IParallelHatch.class::isInstance).toList();
        if (parallels.size()==1 && parallels.getFirst() instanceof MultiblockPartControllerPositionsAccessor access
                && access.enhancedcore$getControllerPositions().equals(Set.of(c.self().getPos()))
                && DeskAccess.allowed(player,parallels.getFirst().getPos(),false)
                && com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(player.serverLevel(),parallels.getFirst().getPos())==parallels.getFirst()) {
            var part=parallels.getFirst();
            if (part instanceof ParallelHatchPartMachine p && p instanceof DeskParallelAccessor max)
                number("parallel",p,p::getCurrentParallel,p::setCurrentParallel,1,max.desk$maxParallel());
            if (part instanceof SuperParallelHatchPartMachine p)
                number("parallel",part,p::getCurrentParallel,p::setCurrentParallel,1,Integer.MAX_VALUE);
        }
        // Native cover setters immediately re-evaluate the signal. Never use them on a manually stopped target.
        var covers=Arrays.stream(Direction.values()).map(c.self().getCoverContainer()::getCoverAtSide)
                .filter(MachineControllerCover.class::isInstance).map(MachineControllerCover.class::cast).toList();
        if (covers.size()==1 && c instanceof IRecipeLogicMachine) {
            var cover=covers.getFirst();
            String mode=cover.getControllerMode().name();
            fields.put("redstone",new Field(cover,()->mode+"/"+cover.getMinRedstoneStrength()+"/"+cover.isInverted(),
                    v->v.startsWith(mode+"/") && Integer.parseInt(v.split("/")[1])>=1 && Integer.parseInt(v.split("/")[1])<=15,
                    v->{
                        var split=v.split("/");
                        int threshold=Integer.parseInt(split[1]);
                        if (threshold!=cover.getMinRedstoneStrength()) cover.setMinRedstoneStrength(threshold);
                        boolean inverted=Boolean.parseBoolean(split[2]);
                        if (inverted!=cover.isInverted()) cover.setInverted(inverted);
                    }));
        }
    }
    private static int recipe(IRecipeLogicMachine m,String id) {
        var types=m.getRecipeTypes();
        int index=-1;
        for (int i=0;i<types.length;i++) if (types[i].registryName.toString().equals(id)) {
            if (index>=0) return -1;
            index=i;
        }
        return index;
    }
    private void toggle(String key,Object target,BooleanSupplier read,Consumer<Boolean> write) {
        fields.put(key,new Field(target,()->Boolean.toString(read.getAsBoolean()),value->true,value->write.accept(Boolean.parseBoolean(value))));
    }
    private void number(String key,Object target,IntSupplier read,IntConsumer write,int min,int max) {
        fields.put(key,new Field(target,()->Integer.toString(read.getAsInt()),value->{
            int n=Integer.parseInt(value);
            return n>=min && n<=max;
        },value->write.accept(Integer.parseInt(value))));
    }
    Map<String,Object> owners() {
        var result=new LinkedHashMap<String,Object>();
        fields.forEach((key,field)->result.put(key,field.holder));
        return result;
    }
    boolean stillOwns(Map<String,Object> expected,Set<String> selected) {
        for (var key:selected) {
            var current=fields.get(key);
            if (current==null || current.holder!=expected.get(key)) return false;
        }
        return true;
    }
    Map<String,String> values() {
        var result=new LinkedHashMap<String,String>();
        fields.forEach((k,f)->result.put(k,f.get.get()));
        return result;
    }
    static Component display(String key,String value) {
        if (value==null) return tr("unavailable_field");
        return switch (key) {
            case "recipe" -> Component.translatableWithFallback(value.replace(':','.'),value);
            case "redstone" -> {
                var parts=value.split("/");
                yield tr("signal",parts[0],parts[1],tr(Boolean.parseBoolean(parts[2])?"yes":"no"));
            }
            case "batch" -> tr(Boolean.parseBoolean(value)?"yes":"no");
            case "overclock" -> Component.literal(AdaptivePlacement.tierName(Integer.parseInt(value)));
            default -> Component.literal(value);
        };
    }

    String reason(Map<String,String> desired) {
        if (!DeskAccess.same(player,machine) || !DeskAccess.allowed(player,machine.self().getPos(),true)) return "denied";
        if (DeskAccess.busy(player,machine)) return "busy";
        for (var e:desired.entrySet()) {
            var f=fields.get(e.getKey());
            if (f==null) return "unsupported";
            if (f.holder instanceof IParallelHatch && f.holder instanceof com.gregtechceu.gtceu.api.machine.MetaMachine part
                    && !DeskAccess.allowed(player,part.getPos(),true)) return "denied";
            if (!f.accepts.test(e.getValue())) return "bounds";
            if (e.getKey().equals("redstone") && machine instanceof IRecipeLogicMachine logic
                    && !logic.isWorkingEnabled() && !e.getValue().equals(f.get.get())) return "stopped_control";
        }
        return "ok";
    }

    String apply(Map<String,String> desired) {
        String reason=reason(desired);
        if (!"ok".equals(reason)) return reason;
        boolean stopped=machine instanceof IRecipeLogicMachine logic && !logic.isWorkingEnabled();
        try {
            for (var e:desired.entrySet()) {
                var setting=fields.get(e.getKey());
                if (setting.get.get().equals(e.getValue())) continue;
                if (!DeskAccess.same(player,machine) || DeskAccess.busy(player,machine)) return "changed_write";
                setting.write.accept(e.getValue());
                if (!setting.get.get().equals(e.getValue())) return "readback";
            }
            machine.self().markDirty();
            if (machine instanceof IRecipeLogicMachine logic) logic.getRecipeLogic().markLastRecipeDirty();
            var actual=new MachineSettings(player,machine).values();
            return actual.entrySet().containsAll(desired.entrySet())?"written":"readback";
        } finally {
            if (stopped && machine instanceof IRecipeLogicMachine logic && logic.isWorkingEnabled())
                logic.setWorkingEnabled(false);
        }
    }
}
