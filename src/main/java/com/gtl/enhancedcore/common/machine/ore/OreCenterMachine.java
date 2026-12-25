package com.gtl.enhancedcore.common.machine.ore;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.gui.fancy.TabsWidget;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.*;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.utils.GTUtil;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import com.gtladd.gtladditions.api.machine.feature.TierRequirement;
import com.gtladd.gtladditions.api.machine.gui.StructureTierPage;
import com.gtladd.gtladditions.common.machine.hatch.OreProcessorHatch;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import java.util.*;
import kotlin.Unit;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import static com.gtl.enhancedcore.common.machine.ore.OreWorks.msg;

public final class OreCenterMachine extends WorkableElectricMultiblockMachine
        implements IStructureTierMachine, IDropSaveMachine, IMachineLife {
    private static final ManagedFieldHolder FIELDS=new ManagedFieldHolder(OreCenterMachine.class,WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);
    final OreBook book=new OreBook();
    final OreLink link=new OreLink();
    final OreEngine engine=new OreEngine(this);
    UUID owner;
    private final StructureTierTrait tiers;
    private TickableSubscription pulse;
    private long lastTick=Long.MIN_VALUE;
    @DescSynced private int visible;
    @DescSynced private long activeUntil;
    @DescSynced private long activeSince;
    @DescSynced private double travelOrigin;
    public OreCenterMachine(IMachineBlockEntity holder) {
        super(holder);
        tiers=new StructureTierTrait(this,OreWorks.Plan.LAYOUT,null,Set.of(),range->{
            changedTier();return Unit.INSTANCE;
        });
    }
    @Override public ManagedFieldHolder getFieldHolder(){return FIELDS;}
    @Override public StructureTierTrait getStructureTierTrait(){return tiers;}
    @Override public TierRequirement tierRequirement(int s){return OreWorks.SPEC.requirement(s);}
    @Override public void attachSideTabs(TabsWidget tabs){super.attachSideTabs(tabs);tabs.attachSubTab(new StructureTierPage(this));}
    @Override public ModularUI createUI(Player player){return OrePanel.open(this,player);}
    public int visualTier(){return visible;}
    public OreMotion motion(long gameTick, float partial){
        return OreMotion.sample(gameTick + (double)partial,activeSince,activeUntil,travelOrigin);
    }
    private void drive(long tick){
        if(activeUntil >= tick + 48) return;
        if(activeUntil < tick + 20) {
            // Preserve angular position even when an isolated 1t batch arrives during coast-down.
            travelOrigin=OreMotion.travel(tick,activeSince,activeUntil,travelOrigin)%3600.0;
            activeSince=tick;
        }
        activeUntil=tick+OreMotion.TRAIL;
    }
    public int liveStage(){
        if(tiers==null||!isFormed()||getMultiblockState().hasError())return 0;
        int s=tiers.getStructureTier();
        return s>0&&s<=tiers.getUnlockedTier()&&tiers.getUnlockedTier()<=5?s:0;
    }
    public OreWorks.Limits limits(){return OreWorks.limits(liveStage(),effectiveTier());}
    int effectiveTier(){
        int s=liveStage();
        if(s>=3&&book.wireless)return s==5?GTValues.MAX:s==4?GTValues.UXV:GTValues.UHV;
        return Math.min(switch(s){case 5->GTValues.MAX;case 4->GTValues.UXV;case 3->GTValues.UIV;
            case 2->GTValues.UV;default->GTValues.IV;},GTUtil.getFloorTierByVoltage(getMaxVoltage()));
    }
    boolean tuned(){return getParts().stream().anyMatch(p->p instanceof OreProcessorHatch h&&h.getMatchAll());}
    @Override public void onMachinePlaced(LivingEntity placer,ItemStack stack) {
        if(placer!=null&&!isRemote()){owner=placer.getUUID();markDirty();}
    }
    @Override public void onMachineRemoved(){tiers.onMachineRemoved();}
    @Override public boolean checkPattern(){return tiers.getUnlockedTier()>=1 && tiers.getUnlockedTier()<=5 && tiers.checkPattern();}
    private void changedTier(){
        if(!(getLevel() instanceof ServerLevel))return;
        visible=liveStage();engine.wake();onChanged();
    }
    @Override public void onStructureFormed(){
        super.onStructureFormed();
        if(!isRemote()){
            tiers.onStructureFormed();changedTier();
            if(pulse==null)pulse=subscribeServerTick(this::tick);
        }
    }
    private void stopPulse(){
        if(pulse!=null){pulse.unsubscribe();pulse=null;}
        visible=0;activeUntil=activeSince=0;travelOrigin=0;
    }
    @Override public void onStructureInvalid(){stopPulse();tiers.onStructureInvalid();super.onStructureInvalid();}
    @Override public void onPartUnload(){stopPulse();super.onPartUnload();}
    @Override public void onLoad(){
        super.onLoad();
        if(getLevel() instanceof DraconicVolumes.Access)DraconicVolumes.of(getLevel()).track(this);
    }
    @Override public void onUnload(){
        if(getLevel() instanceof DraconicVolumes.Access)DraconicVolumes.of(getLevel()).untrack(this);
        stopPulse();super.onUnload();
    }
    @Override public void saveCustomPersistedData(CompoundTag tag,boolean forDrop){
        super.saveCustomPersistedData(tag,forDrop);
        tag.put("oreBook",book.save());
        if(!forDrop){
            link.write(tag);
            if(owner!=null)tag.putUUID("oreOwner",owner);
        }
    }
    @Override public void loadCustomPersistedData(CompoundTag tag){
        super.loadCustomPersistedData(tag);
        if(tag.contains("oreBook",Tag.TAG_COMPOUND))book.load(tag.getCompound("oreBook"));
        if(tag.hasUUID("oreOwner"))owner=tag.getUUID("oreOwner");
        link.read(tag);
    }
    @Override public boolean saveBreak(){return true;}
    @Override public boolean savePickClone(){return false;}
    @Override public void saveToItem(CompoundTag tag){
        tiers.saveCustomPersistedData(tag,true);tag.put("oreBook",book.save());
    }
    @Override public void loadFromItem(CompoundTag tag){
        if(tag.contains("oreBook",Tag.TAG_COMPOUND))book.load(tag.getCompound("oreBook"));
        int unlocked=tag.getCompound("gtladditionsStructureTier").getInt("unlocked");
        if(unlocked>=1&&unlocked<=5)tiers.loadCustomPersistedData(tag);
    }
    @Override public void addDisplayText(List<Component> lines) {
        lines.add(msg("level",OreWorks.tier(visible),limits().parallel(),limits().threads()));
        lines.add(msg("state."+book.status));
    }
    @Override public RecipeLogic createRecipeLogic(Object... args){return new Indication(this);}
    private void tick(){
        if(!(getLevel() instanceof ServerLevel level)||liveStage()==0||lastTick==level.getGameTime())return;
        lastTick=level.getGameTime();
        boolean ran=engine.tick(level);
        if(ran)drive(lastTick);
        ((Indication)recipeLogic).update(ran,book);
    }
    // GT status drives the face, Jade and redstone. Native recipe search must never consume the upgrade bus.
    private static final class Indication extends RecipeLogic {
        private static final ManagedFieldHolder FIELDS=new ManagedFieldHolder(Indication.class,RecipeLogic.MANAGED_FIELD_HOLDER);
        Indication(OreCenterMachine m){super(m);}
        @Override public ManagedFieldHolder getFieldHolder(){return FIELDS;}
        @Override public void updateTickSubscription(){}
        @Override public void serverTick(){}
        @Override public void findAndHandleRecipe(){}
        @Override public void onRecipeFinish(){}
        void update(boolean ran,OreBook b){
            progress=ran?b.length-b.remaining:0; duration=ran?b.length:0;
            if(!isWorkingEnabled())return;
            var status=ran?Status.WORKING:Status.IDLE;
            if(getStatus()!=status)setStatus(status);
        }
    }
}
