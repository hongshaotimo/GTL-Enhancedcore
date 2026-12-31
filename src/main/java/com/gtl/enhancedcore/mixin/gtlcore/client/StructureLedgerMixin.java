package com.gtl.enhancedcore.mixin.gtlcore.client;
import appeng.api.stacks.*;import com.gtl.enhancedcore.client.preview.*;import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;import com.lowdragmc.lowdraglib.gui.widget.SlotWidget;
import java.lang.reflect.Field;import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.network.chat.Component;import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;import org.gtlcore.gtlcore.integration.ae2.pattern.MultiblockPatternEncoding;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.gen.Invoker;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
/** Apply only after native page selection, tier filtering and per-position material replacements. */
@Mixin(value=PatternPreviewWidget.class,remap=false)
public abstract class StructureLedgerMixin {
 @Shadow @Final private Map<BlockPos,AEItemKey> materialReplacements;
 @Shadow @Final private List<SlotWidget> slotWidgets;
 @Shadow private MultiblockMachineDefinition controllerDefinition;
 @Invoker("patternIngredients") protected abstract List<List<GenericStack>> g2$rows(boolean encode);
 @Unique private Object g2$lastPattern,g2$lastView;@Unique private Map<BlockPos,AEItemKey> g2$edits;@Unique private StructureMaterialPlan.Plan g2$last;
 @Unique private static final Field g2$active=g2$field("activePattern"),g2$view=g2$field("ec$view"),g2$range=g2$field("gtladditions$shown");
 @Unique private static Field g2$field(String key){for(Field f:PatternPreviewWidget.class.getDeclaredFields())if(f.getName().equals(key)||f.getName().endsWith("$"+key)||key.equals("ec$view")&&f.getType().getName().equals("com.gtl.enhancedcore.client.preview.SubspaceTierView")){f.setAccessible(true);return f;}return null;}
 @Unique private StructureMaterialPlan.Plan g2$plan(List<List<GenericStack>> raw){
   if(g2$active==null||raw.isEmpty())return null;
   try{var a=g2$active.get(this);if(!(a instanceof PreviewMaterialAccess p))return null;
    com.gtl.enhancedcore.client.preview.SubspaceTierView v=g2$view==null?null:(com.gtl.enhancedcore.client.preview.SubspaceTierView)g2$view.get(this);
    if(g2$last!=null&&a==g2$lastPattern&&v==g2$lastView&&materialReplacements.equals(g2$edits))return g2$last;
    int tier=v!=null?v.range.getLast():1;
    // The upstream preview deliberately drops its filtered view for the whole final tier.
    // Read the selected (inclusive) range rather than treating a whole UEV layout as level 1.
    if(g2$range!=null&&g2$range.get(this) instanceof kotlin.ranges.IntRange shown)tier=shown.getLast();
    var plan=StructureMaterialPlan.resolve(p,raw,materialReplacements,v==null?x->true:v::shown,tier,controllerDefinition.getId().toString());
    g2$lastPattern=a;g2$lastView=v;g2$edits=Map.copyOf(materialReplacements);return g2$last=plan;
   }catch(IllegalAccessException e){throw new IllegalStateException(e);}
 }
 @Inject(method="patternIngredients()Ljava/util/List;",at=@At("RETURN"),cancellable=true,require=1)
 private void g2$ui(CallbackInfoReturnable<List<List<GenericStack>>> cir){var p=g2$plan(cir.getReturnValue());if(p!=null)cir.setReturnValue(p.rows());}
 @Inject(method="patternInputs",at=@At("RETURN"),cancellable=true,require=1)
 private void g2$order(CallbackInfoReturnable<List<List<GenericStack>>> cir){
    var nativeRows=g2$rows(false);var p=g2$plan(nativeRows);if(p==null)return;
    var out=new ArrayList<List<GenericStack>>();for(var row:p.rows()){
      if(row.isEmpty())continue;
      if(row.getFirst().what() instanceof AEItemKey k) {
        var note=p.notes().get(k);
        if(note!=null&&note.minimum()>0&&!note.obtainable()&&!p.required().contains(k))continue;
        if(p.required().contains(k)){out.add(row);continue;}
      }
      out.addAll(MultiblockPatternEncoding.inputs(List.of(row)));
    }cir.setReturnValue(out);
 }
 @Inject(method="refreshMaterialSlots",at=@At("TAIL"),require=1)
 private void g2$notes(CallbackInfo ci){if(g2$last==null||g2$last.notes().isEmpty())return;
   for(var slot:slotWidgets){var stack=slot.getHandler().getItem();if(stack.isEmpty())continue;var key=AEItemKey.of(stack);var n=g2$last.notes().get(key);if(n!=null){
      var original=List.copyOf(slot.getAdditionalToolTips(new ArrayList<>())); slot.setOnAddedTooltips((s,tips)->{for(var line:original)if(!tips.contains(line))tips.add(line);tips.add(Component.translatable(n.minimum()==0?"gtl_enhancedcore.structure_list.fill":n.mandatory()?"gtl_enhancedcore.structure_list.fixed":"gtl_enhancedcore.structure_list.min",n.minimum()==0?n.sockets():n.minimum()));
      if(n.minimum()>0&&!n.obtainable())tips.add(Component.translatable("gtl_enhancedcore.structure_list.no_recipe"));});}
   }
 }
}