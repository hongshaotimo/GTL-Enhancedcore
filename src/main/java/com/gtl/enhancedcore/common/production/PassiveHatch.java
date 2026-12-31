package com.gtl.enhancedcore.common.production;

import appeng.api.networking.*;
import appeng.api.networking.security.IActionSource;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.multiblock.*;
import com.gregtechceu.gtceu.api.machine.multiblock.part.TieredPartMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.feature.IGridConnectedMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.trait.GridNodeHolder;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import com.lowdragmc.lowdraglib.syncdata.annotation.*;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

public final class PassiveHatch extends TieredPartMachine implements IGridConnectedMachine, IMachineLife {
    public static final PartAbility ABILITY=new PartAbility("me_passive_production");
    private static final ManagedFieldHolder FIELDS=new ManagedFieldHolder(PassiveHatch.class,TieredPartMachine.MANAGED_FIELD_HOLDER);
    static final int CAPACITY=32;
    final List<StockRule> rules=new ArrayList<>();
    final StockFence fence=new StockFence();
    UUID identity=UUID.randomUUID(),owner;
    long revision;
    int cursor;
    String state="offline";
    private CompoundTag invalid;
    @Persisted private final GridNodeHolder nodeHolder;
    @DescSynced private boolean online;
    private TickableSubscription pulse;
    private long next;
    private int idle;

    public PassiveHatch(IMachineBlockEntity holder){
        super(holder,GTValues.IV);
        nodeHolder=new GridNodeHolder(this);
    }
    @Override public ManagedFieldHolder getFieldHolder(){return FIELDS;}
    @Override public boolean canShared(){return false;}
    @Override public IManagedGridNode getMainNode(){return nodeHolder.getMainNode();}
    @Override public boolean isOnline(){return online;}
    @Override public void setOnline(boolean value){online=value;}
    @Override public void onMainNodeStateChanged(IGridNodeListener.State reason){
        online=getMainNode().isActive(); wake();
    }
    @Override public void onMachinePlaced(LivingEntity entity,ItemStack stack){
        if(entity instanceof Player player){owner=player.getUUID();getMainNode().setOwningPlayer(player);}
    }
    @Override public void onLoad(){
        super.onLoad();
        getMainNode().setExposedOnSides(EnumSet.allOf(Direction.class));
        if(!isRemote()){
            StockControl.attach(this);
            pulse=subscribeServerTick(this::tick);
        }
    }
    @Override public void onUnload(){
        if(pulse!=null){pulse.unsubscribe();pulse=null;}
        if(!isRemote())StockControl.detach(this);
        super.onUnload();
    }
    void wake(){next=0;idle=0;}
    void changed(){revision++;wake();markDirty();}
    boolean owns(Player player){return invalid==null&&owner!=null&&owner.equals(player.getUUID());}
    // The automation also runs while the placer is offline. Read claims by their own dimension.
    private boolean allowed(MetaMachine target){
        if(owner==null||!(target.getLevel() instanceof ServerLevel level)||target.getHolder().getSelf().isRemoved())return false;
        var pos=target.getPos();
        if(!level.getWorldBorder().isWithinBounds(pos)||level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)return false;
        var api=dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
        if(!api.isManagerLoaded())return false;
        var manager=api.getManager();
        var claim=manager.getChunk(new dev.ftb.mods.ftblibrary.math.ChunkDimPos(level,pos));
        return claim==null||claim.getTeamData().getTeam().getMembers().contains(owner);
    }
    boolean authorised(WorkableMultiblockMachine machine){return allowed(this)&&allowed(machine);}
    IGrid network(){
        var n=getMainNode().getNode();
        return n!=null&&n.isActive()&&owner!=null&&owner.equals(n.getOwningPlayerProfileId())?n.getGrid():null;
    }
    WorkableMultiblockMachine controller(){
        if(!(getLevel() instanceof ServerLevel level))return null;
        var positions=((MultiblockPartControllerPositionsAccessor)(Object)this).enhancedcore$getControllerPositions();
        if(positions.size()!=1)return null;
        var pos=positions.iterator().next();
        var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null||!(MetaMachine.getMachine(chunk,pos) instanceof WorkableMultiblockMachine m)
                ||!m.isFormed()||!m.getParts().contains(this))return null;
        return m;
    }
    boolean connected(MEPatternBufferPartMachine buffer){
        var node=buffer.getMainNode().getNode();
        return owner!=null&&node!=null&&node.isActive()&&allowed(buffer)&&owner.equals(node.getOwningPlayerProfileId())
                &&node.getGrid()==network();
    }
    private void tick(){
        if(!(getLevel() instanceof ServerLevel level)||level.getGameTime()<next)return;
        boolean started=StockControl.poll(this);
        idle=started?0:Math.min(idle+1,4);
        next=level.getGameTime()+(started?5:5L<<idle);
    }
    @Override public void saveCustomPersistedData(CompoundTag root,boolean forDrop){
        super.saveCustomPersistedData(root,forDrop);
        if(forDrop)return;
        if(invalid!=null){root.put("stockControl",invalid.copy());return;}
        var data=new CompoundTag();
        data.putUUID("id",identity);if(owner!=null)data.putUUID("owner",owner);
        data.putInt("cursor",cursor);data.put("peers",fence.save());
        var list=new ListTag();for(var rule:rules)list.add(rule.save());
        data.put("rules",list);root.put("stockControl",data);
    }
    @Override public void loadCustomPersistedData(CompoundTag root){
        super.loadCustomPersistedData(root);
        if(!root.contains("stockControl"))return;
        var data=root.getCompound("stockControl");
        rules.clear();
        try {
            identity=data.getUUID("id");owner=data.hasUUID("owner")?data.getUUID("owner"):null;
            cursor=data.getInt("cursor");fence.restore(data.getList("peers",Tag.TAG_COMPOUND));
            var entries=data.getList("rules",Tag.TAG_COMPOUND);
            if(entries.size()>CAPACITY)throw new IllegalArgumentException("Oversized stock rules");
            for(int i=0;i<entries.size();i++)rules.add(StockRule.load(entries.getCompound(i)));
            invalid=null;
        }catch(IllegalArgumentException|IllegalStateException bad){
            rules.clear();invalid=data.copy();state="corrupt";
        }
    }
}
