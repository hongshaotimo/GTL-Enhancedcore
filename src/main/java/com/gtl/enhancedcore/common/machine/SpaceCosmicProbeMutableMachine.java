package com.gtl.enhancedcore.common.machine;
import com.gregtechceu.gtceu.api.machine.*;import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gtladd.gtladditions.api.machine.logic.MutableRecipesLogic;import com.gtladd.gtladditions.api.machine.mutable.MutableElectricMultiblockMachine;
import net.minecraft.core.BlockPos;import net.minecraft.network.chat.Component;
import org.gtlcore.gtlcore.api.recipe.RecipeResult;import org.gtlcore.gtlcore.common.data.GTLMaterials;
/** ADD-native 5 lanes; preserve the upstream cosmic receiver's actual four sky checks. */
public final class SpaceCosmicProbeMutableMachine extends AddThreadMutableMachine{
 public static final int CROSS_RECIPE_THREADS=5;
 private BlockPos checkPos;private boolean previousSky;private TickableSubscription skyWatch;
 public SpaceCosmicProbeMutableMachine(IMachineBlockEntity h,Object... args){super(h,"space_cosmic_probe_receivers",args);}
 @Override protected int threadBaseline(){return CROSS_RECIPE_THREADS;}
 // This is an inherent machine capability: native ADD otherwise gates its independent scheduler
 // on an optional physical thread part, which would silently leave the requested five lanes disabled.
 @Override public boolean supportsConcurrentMode(){return com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().enhanceOriginalMachines();}
 @Override public boolean isConcurrentEnabled(){return supportsConcurrentMode();}

 @Override protected RecipeLogic createRecipeLogic(Object... args){return new ProbeLogic(this);}
 private BlockPos findTopBlock(){var l=getLevel();if(l==null)return null;var p=getPos();var frame=ChemicalHelper.getBlock(TagPrefix.frameGt,GTLMaterials.Vibranium);
  for(var q:new BlockPos[]{p.offset(9,20,0),p.offset(-9,20,0),p.offset(0,20,9),p.offset(0,20,-9)})if(l.getBlockState(q).is(frame))return q.above();return null;}
 public boolean openSky(){var l=getLevel();return l!=null&&checkPos!=null&&l.canSeeSky(checkPos);}
 private boolean skyGate(){boolean open=openSky();if(!open)RecipeResult.of(this,RecipeResult.fail(Component.translatable("gtceu.recipe.fail.block")));return open;}
 @Override public void onStructureFormed(){checkPos=findTopBlock();previousSky=openSky();super.onStructureFormed();if(!isRemote()){getRecipeLogic().getConcurrentEngine().onConcurrentStateChanged();skyWatch=subscribeServerTick(skyWatch,this::checkSkyChange);}}
 private void checkSkyChange(){if(!isFormed()||getOffsetTimer()%20!=0)return;boolean open=openSky();
  // ADD may stop lookup after a failed sky gate. Restore lookup on a real sky transition, not every tick.
  if(open&&!previousSky){var logic=(ProbeLogic)getRecipeLogic();logic.getConcurrentEngine().markLookupPending();logic.updateTickSubscription();}previousSky=open;}
 private void stopSkyWatch(){if(skyWatch!=null){skyWatch.unsubscribe();skyWatch=null;}checkPos=null;}
 @Override public void onStructureInvalid(){stopSkyWatch();super.onStructureInvalid();}
 @Override public void onUnload(){stopSkyWatch();super.onUnload();}
 @Override public boolean beforeWorking(GTRecipe r){return skyGate()&&super.beforeWorking(r);}
 public static final class ProbeLogic extends MutableRecipesLogic<MutableElectricMultiblockMachine>{
  private final SpaceCosmicProbeMutableMachine owner;
  ProbeLogic(SpaceCosmicProbeMutableMachine m){super(m);owner=m;}
  @Override public int getMultipleThreads(){long n=(long)CROSS_RECIPE_THREADS+Math.max(0,owner.getAdditionalThread());int base=(int)Math.min(Integer.MAX_VALUE,n);return com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks.active(owner)?com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks.threads(owner,base):base;}
  // ADD 3.6.12's wired powered-batch planner clamps only the first (input) value.
  // The second value is not consulted for positive EU recipes. A non-consumed probe therefore
  // otherwise bypasses the installed parallel hatch and can reserve all power in one lane.
  @Override public it.unimi.dsi.fastutil.longs.LongLongPair getConcurrentParallels(GTRecipe recipe){
   long laneLimit=Math.max(1,owner.getMaxParallel());
   long possible=org.gtlcore.gtlcore.api.recipe.IParallelLogic.getMaxParallel(owner,recipe,laneLimit);
   return it.unimi.dsi.fastutil.longs.LongLongPair.of(Math.max(0,Math.min(laneLimit,possible)),laneLimit);
  }
  @Override public boolean canStartConcurrent(){return owner.skyGate();}
  @Override protected boolean checkBeforeWorking(){return owner.skyGate()&&super.checkBeforeWorking();}
 }
}