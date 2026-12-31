package com.gtl.enhancedcore.common.production;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import static com.gtl.enhancedcore.common.production.ProductionRoutes.*;

final class RoutePicker {
    record Choice(GTRecipe recipe,Output output,MEPatternBufferPartMachine buffer,int slot,CompoundTag pattern) {
        boolean valid(ServerPlayer p,InteractionHand hand,WorkableMultiblockMachine m,PassiveHatch part){
            if(resolve(m,recipe.recipeType.registryName.toString(),recipe.id.toString())!=recipe)return false;
            if(buffer==null)return true;
            return m.getParts().contains(buffer)&&Production.permitted(p,hand,buffer.getPos())
                    &&(part==null||part.connected(buffer))&&slot>=0&&slot<buffer.getPatternInventory().getSlots()
                    &&pattern.equals(buffer.getPatternInventory().getStackInSlot(slot).save(new CompoundTag()));
        }
        StockRule rule(){
            var q=new StockRule(recipe.recipeType.registryName.toString(),recipe.id.toString(),output.key());
            q.slot=slot;q.low=q.high=Math.max(1,output.amount());q.limit=1;q.chance=output.chance();
            if(buffer!=null){q.buffer=IvBuffers.state(buffer).identity;q.pattern=pattern.copy();}
            return q;
        }
        CompoundTag encode(){
            CompoundTag n=new CompoundTag();n.putString("id",recipe.id.toString());
            n.putString("type",recipe.recipeType.registryName.toString());
            n.putLong("eu",com.gregtechceu.gtceu.api.recipe.RecipeHelper.getInputEUt(recipe));
            if(output!=null){
                n.put("key",output.key().toTagGeneric());n.putLong("amount",output.amount());n.putBoolean("chance",output.chance());
            }
            if(buffer!=null)n.putString("slot",buffer.getPos().toShortString()+" #"+(slot+1));
            return n;
        }
    }
    private record Slot(MEPatternBufferPartMachine buffer,int slot,IvBuffers.Reference reference,CompoundTag pattern){}
    private final List<Choice> choices=new ArrayList<>();
    private final List<Slot> installed=new ArrayList<>();
    private final WorkableMultiblockMachine m;
    private final boolean passive,slots;
    private final Iterator<GTRecipe> iterator;
    private int cursor;

    RoutePicker(ServerPlayer player,InteractionHand hand,WorkableMultiblockMachine host,PassiveHatch part,boolean slots){
        this.m=host;this.slots=slots;passive=part!=null;
        if(slots)for(var b:IvBuffers.collect(host)){
            if(part!=null&&!part.connected(b)||!Production.permitted(player,hand,b.getPos()))continue;
            var inventory=b.getPatternInventory();
            for(int i=0;i<inventory.getSlots();i++){
                if(inventory.getStackInSlot(i).isEmpty())continue;
                try {
                    var ref=IvBuffers.reference(b,i);
                    if(ref!=null)installed.add(new Slot(b,i,ref,inventory.getStackInSlot(i).save(new CompoundTag())));
                }catch(IllegalArgumentException|ArithmeticException ignored){/* invalid or unresolved pattern */}
            }
        }
        iterator=slots&&installed.isEmpty()?Collections.emptyIterator():Arrays.stream(m.getRecipeTypes()).distinct()
                .flatMap(t->recipes(m,t).values().stream()).iterator();
    }
    private void expand(GTRecipe recipe){
        if((slots||passive)&&!supported(m,recipe))return;
        var out=outputs(recipe);
        if(slots){
            for(var s:installed){
                if(!s.reference.outputs().keySet().stream().allMatch(k->out.stream().anyMatch(o->o.key().equals(k))))continue;
                if(candidate(recipe,s.buffer,s.slot,s.reference)){
                    if(!passive)choices.add(new Choice(recipe,out.isEmpty()?null:out.getFirst(),s.buffer,s.slot,s.pattern));
                    else for(var o:out)choices.add(new Choice(recipe,o,s.buffer,s.slot,s.pattern));
                }
            }
        }else if(passive){
            for(var o:out)choices.add(new Choice(recipe,o,null,-1,null));
        }else choices.add(new Choice(recipe,out.isEmpty()?null:out.getFirst(),null,-1,null));
    }
    Choice get(int index){return index<0||index>=cursor?null:choices.get(index);}
    CompoundTag page(){
        var response=new CompoundTag();var list=new ListTag();response.putInt("start",cursor);
        response.putBoolean("slots",slots);
        long deadline=System.nanoTime()+3_000_000;
        int examined=0;
        while(list.size()<128){
            if(cursor==choices.size()){
                if(!iterator.hasNext()||examined++>512||System.nanoTime()>deadline)break;
                var recipe=iterator.next();
                try{expand(recipe);}catch(IllegalArgumentException|ArithmeticException bad){/* unsupported machine-specific format */}
                continue;
            }
            list.add(choices.get(cursor++).encode());
        }
        response.putBoolean("more",cursor<choices.size()||iterator.hasNext());response.put("rows",list);return response;
    }
}
