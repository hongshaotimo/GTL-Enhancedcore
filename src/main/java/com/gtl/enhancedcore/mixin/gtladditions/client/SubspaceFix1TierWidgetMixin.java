package com.gtl.enhancedcore.mixin.gtladditions.client;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gtl.enhancedcore.client.preview.SubspaceTierView;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import com.gtladd.gtladditions.api.pattern.StructureTierLayout;
import com.gtladd.gtladditions.client.gui.StructureTierPreview;
import com.lowdragmc.lowdraglib.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import kotlin.ranges.IntRange;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import org.gtlcore.gtlcore.client.preview.PreviewControls;
import org.gtlcore.gtlcore.client.preview.PreviewHeight;
import org.gtlcore.gtlcore.integration.ae2.pattern.MultiblockPatternEncoding;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.Supplier;

@Mixin(value=PatternPreviewWidget.class,remap=false)
public abstract class SubspaceFix1TierWidgetMixin {
    private static final String SCENE="setupScene(Lorg/gtlcore/gtlcore/api/gui/PatternPreviewWidget$MBPattern;Z)V";
    @Shadow private int index;
    @Shadow @Final private MultiblockMachineDefinition controllerDefinition;
    @Shadow @Final private Map<BlockPos,AEItemKey> materialReplacements;
    @Shadow @Final private BitSet selectedModules;
    @Shadow private boolean includeHost;
    @Shadow public abstract void setPage(int page,ClickData click);
    @Shadow public abstract int moduleCount();
    @Shadow private IGuiTexture controlTexture(Supplier<String> label){throw new AssertionError();}
    @Shadow private PreviewControls previewControls;
    // Keep the official per-widget field identity for other Enhancedcore tier renderers.
    @Unique private IntRange gtladditions$shown;
    @Unique private StructureTierLayout ec$layout;
    @Unique private boolean ec$delta;
    @Unique private SubspaceTierView ec$view;
    @Unique private ButtonWidget ec$tierButton,ec$deltaButton;
    @Inject(method=SCENE,at=@At("HEAD"))
    private void ec$active(@Coerce Object raw,boolean preserve,CallbackInfo ci){
        var p=(SubspaceFix1PatternAccess)raw;
        var ctrl=p.ec$getTierController();
        var layout=ctrl instanceof IStructureTierMachine m?m.getStructureTierTrait().getLayout():null;
        if(layout!=ec$layout){ec$layout=layout;ec$delta=false;gtladditions$shown=layout==null?null:new IntRange(0,layout.getMinTier());}
        if(layout==null || (gtladditions$shown.getFirst()==0 && gtladditions$shown.getLast()==layout.getMaxTier())) {
            ec$view=null;
        } else if(ec$view==null||ec$view.pattern!=p||!ec$view.range.equals(gtladditions$shown)){
            ec$view=new SubspaceTierView(p,layout,gtladditions$shown);
        }
        if(previewControls!=null)ec$syncButtons();
    }
    @Inject(method="ensurePreview",at=@At(value="FIELD",target="Lorg/gtlcore/gtlcore/api/gui/PatternPreviewWidget;previewControls:Lorg/gtlcore/gtlcore/client/preview/PreviewControls;",opcode=Opcodes.PUTFIELD,shift=At.Shift.AFTER),require=1,allow=1)
    private void ec$buildButtons(CallbackInfo ci){ec$syncButtons();}
    @Unique private void ec$syncButtons(){
        if(ec$layout!=null && ec$tierButton==null){
            int y=moduleCount()>0?90:70;
            ec$tierButton=new ButtonWidget(138,y,18,18,controlTexture(()->gtladditions$shown==null?"":"T:"+gtladditions$shown.getLast()),click->{
                if(ec$layout==null)return;int old=gtladditions$shown.getLast();
                ec$changeTier(click.isShiftClick||old>=ec$layout.getMaxTier()?ec$layout.getMinTier():old+1);
            });ec$tierButton.setHoverBorderTexture(1,-1).setHoverTooltips(Component.translatable("gtladditions.structure_tier.preview"));
            ec$deltaButton=new ButtonWidget(138,y+20,18,18,controlTexture(()->ec$layout==null?"":StructureTierPreview.INSTANCE.upgradeLabel(ec$layout,gtladditions$shown)),click->{
                if(ec$layout==null||gtladditions$shown.getLast()==ec$layout.getMinTier())return;
                ec$delta=!ec$delta;ec$changeTier(gtladditions$shown.getLast());
            });ec$deltaButton.setHoverBorderTexture(1,-1);
            var group=(WidgetGroup)(Object)this;group.addWidget(ec$tierButton);group.addWidget(ec$deltaButton);
        }
        if(ec$tierButton!=null){
            boolean active=ec$layout!=null;
            ec$tierButton.setVisible(active);ec$tierButton.setActive(active);
            ec$deltaButton.setVisible(active);ec$deltaButton.setActive(active);
            if(active)ec$deltaButton.setHoverTooltips(StructureTierPreview.INSTANCE.upgradeTooltips(ec$layout,gtladditions$shown));
        }
    }
    @Unique private void ec$changeTier(int tier){
        gtladditions$shown=StructureTierPreview.INSTANCE.shown(ec$layout,tier,ec$delta);
        // Native setPage -> setupScene(false) -> sceneChanged(true) invalidates the
        // minimap texture and rebuilds the material/plan panel even if the page index is unchanged.
        setPage(index,null);
    }
    @ModifyArg(method=SCENE,at=@At(value="INVOKE",target="Lorg/gtlcore/gtlcore/client/preview/PreviewScenes;configure(Lcom/lowdragmc/lowdraglib/gui/widget/SceneWidget;Lcom/gregtechceu/gtceu/api/machine/MultiblockMachineDefinition;IIZZ)V"),index=3)
    private int ec$tierCacheKey(int layer){return gtladditions$shown==null?layer:(layer*16+gtladditions$shown.getFirst())*16+gtladditions$shown.getLast();}
    @ModifyArg(method=SCENE,at=@At(value="INVOKE",target="Ljava/util/stream/Stream;filter(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;",ordinal=0),index=0)
    private Predicate<BlockPos> ec$filterView(Predicate<BlockPos> visible){return ec$view==null?visible:visible.and(ec$view::shown);}
    @Redirect(method=SCENE,at=@At(value="INVOKE",target="Lorg/gtlcore/gtlcore/client/preview/PreviewHeight;bottom()I"))
    private int ec$layerOrigin(PreviewHeight h){return ec$view==null?h.bottom():ec$view.bounds.bottom();}
    @Inject(method="previewHeight",at=@At("HEAD"),cancellable=true)
    private void ec$tierBounds(CallbackInfoReturnable<PreviewHeight> cir){if(ec$view!=null)cir.setReturnValue(ec$view.bounds);}
    // The fix1 top-down map allocates its pixels from previewHeight(), but enumerates
    // positions and samples each vertical column through separate widget APIs. Keep all
    // three on the same tier/module subset (including transparent holes between layers).
    // No coordinate rebasing: PreviewMinimap subtracts the bounds' actual minX/minZ.
    @ModifyVariable(method="forEachPreviewPosition(Ljava/util/function/Consumer;)V",at=@At("HEAD"),argsOnly=true,index=1,require=1,allow=1)
    private java.util.function.Consumer<BlockPos> ec$mapPositions(java.util.function.Consumer<BlockPos> visitor){
        var view=ec$view;
        return view==null?visitor:pos->{if(view.shown(pos))visitor.accept(pos);};
    }
    @Inject(method="previewBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",at=@At("HEAD"),cancellable=true,require=1,allow=1)
    private void ec$mapState(BlockPos pos,CallbackInfoReturnable<net.minecraft.world.level.block.state.BlockState> cir){
        if(ec$view!=null&&!ec$view.shown(pos))cir.setReturnValue(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
    }
    @Inject(method="controllerHeight",at=@At("HEAD"),cancellable=true)
    private void ec$tierControllerHeight(CallbackInfoReturnable<Integer> cir){if(ec$view!=null)cir.setReturnValue(ec$view.controllerHeight());}
    @Inject(method="patternIngredients(Z)Ljava/util/List;",at=@At("RETURN"),cancellable=true)
    private void ec$materials(boolean defaults,CallbackInfoReturnable<List<List<GenericStack>>> cir){
        if(ec$view!=null)cir.setReturnValue(ec$view.ingredients(cir.getReturnValue(),materialReplacements));
    }
    // Only enabled for the exact 3.6.10 SubSpace pair by SubspacePreviewGate.
    // The 3.6.12 compile dependency no longer declares the three-argument overload.
    @Unique
    @SuppressWarnings("unchecked")
    private List<GenericStack> ec$legacyOutputs() {
        try {
            var outputs = StructureTierPreview.class.getMethod("outputs",
                    MultiblockMachineDefinition.class, StructureTierLayout.class, IntRange.class);
            return (List<GenericStack>) outputs.invoke(StructureTierPreview.INSTANCE,
                    controllerDefinition, ec$layout, gtladditions$shown);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Missing SubSpace 3.6.10 tier preview output API", e);
        }
    }

    @Inject(method="patternOutputs",at=@At("RETURN"),cancellable=true)
    private void ec$outputs(CallbackInfoReturnable<List<GenericStack>> cir){
        if(ec$view==null||!includeHost)return;
        var outputs=new ArrayList<>(ec$legacyOutputs());
        if(!selectedModules.isEmpty())outputs.addAll(MultiblockPatternEncoding.outputs(controllerDefinition,false,selectedModules));
        cir.setReturnValue(outputs);
    }
}