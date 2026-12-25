package com.gtl.enhancedcore.client.tooltip;

import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.data.source_tooltip.SourceTooltipComponent;
import org.gtlcore.gtlcore.common.data.source_tooltip.SpecialComponent;

import java.util.*;
import java.util.stream.Collectors;

/** Client-only addition for the six actual space drone items. All upstream text remains untouched. */
@Mod.EventBusSubscriber(modid="gtl_enhancedcore",value=Dist.CLIENT)
public final class DroneFirstProductsTooltip {
    private static RecipeManager source;
    private static DroneFirstProducts.Snapshot snapshot;
    private static boolean dirty=true;
    private static String language="";
    private static int width;
    private static final Map<Integer,SourceTooltipComponent> rendered=new HashMap<>();
    private static final String NO_NEW="tooltip.gtl_enhancedcore.drone.first.none";
    private static final String NOT_SYNCED="tooltip.gtl_enhancedcore.drone.first.unavailable";

    @SubscribeEvent public static void recipes(RecipesUpdatedEvent e){
        source=e.getRecipeManager();snapshot=null;dirty=true;rendered.clear();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){
        source=null;snapshot=null;dirty=true;rendered.clear();
    }
    private static void rebuild(RecipeManager manager){
        source=manager;
        snapshot=manager.getRecipes().isEmpty()?null:DroneFirstProducts.build(manager.getRecipes());
        dirty=snapshot==null;rendered.clear();
    }
    /** Exposed as a read-only snapshot for diagnostics, not a route to mutate the recipes. */
    public static DroneFirstProducts.Snapshot snapshot(){return snapshot;}

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tooltip(ItemTooltipEvent e){
        int tier=DroneFirstProducts.droneTier(e.getItemStack());
        if(tier==0)return;
        var mc=Minecraft.getInstance();
        // JEI background ingredient-search preparation may ask for tooltip text off-thread.
        // The real hover is rendered on the client thread; do not share its font/cache across workers.
        if(!mc.isSameThread())return;
        if(mc.level!=null&&(dirty||source!=mc.level.getRecipeManager()))rebuild(mc.level.getRecipeManager());
        int currentWidth=Math.max(64,mc.getWindow().getGuiScaledWidth()-20);
        String currentLanguage=mc.getLanguageManager().getSelected();
        if(currentWidth!=width||!currentLanguage.equals(language)){
            width=currentWidth;language=currentLanguage;rendered.clear();
        }
        rendered.computeIfAbsent(tier,t->component(t,mc.font,width)).append(e.getToolTip()::add);
    }

    private static SourceTooltipComponent component(int tier,Font font,int maxWidth){
        var defaultLine=SpecialComponent.component_default$custom("Ctrl",
                Component.translatable("gtlcore.source_tooltip.series.world_fragment_collection.default_custom"));
        var lines=SourceTooltipComponent.create$control_down(defaultLine);
        if(snapshot==null)return lines.add(Component.translatable(NOT_SYNCED).withStyle(SpecialComponent.color_circuits));
        var rows=snapshot.at(tier);
        if(rows.isEmpty())return lines.add(Component.translatable(NO_NEW).withStyle(SpecialComponent.color_circuits));
        return lines.add(layout(rows,font,maxWidth));
    }

    private record Circuits(List<Integer> numbers,boolean unnumbered){}
    private static Component name(DroneFirstProducts.Product p){
        if(p.fluid()){
            var f=ForgeRegistries.FLUIDS.getValue(p.id());
            return (f==null?Component.literal(p.id().toString()):FluidStack.create(f,1000).getDisplayName().copy())
                    .withStyle(SpecialComponent.color_fluid);
        }
        var i=ForgeRegistries.ITEMS.getValue(p.id());
        return (i==null?Component.literal(p.id().toString()):new ItemStack(i).getHoverName().copy())
                .withStyle(SpecialComponent.color_item);
    }
    private static MutableComponent circuits(Circuits key){
        if(key.numbers().isEmpty())return Component.empty();
        String text=key.numbers().stream().map(String::valueOf).collect(Collectors.joining(", "));
        var suffix=Component.literal(" [ "+text).withStyle(SpecialComponent.color_circuits);
        if(key.unnumbered())suffix.append(Component.literal(", ")).append(Component.translatable("tooltip.gtl_enhancedcore.drone.first.unnumbered"));
        return suffix.append(Component.literal(" ]"));
    }
    private static List<Component> layout(List<DroneFirstProducts.Row> rows,Font font,int maxWidth){
        Map<ResourceLocation,List<DroneFirstProducts.Row>> types=new LinkedHashMap<>();
        for(var r:rows)types.computeIfAbsent(r.recipeType(),k->new ArrayList<>()).add(r);
        var out=new ArrayList<Component>();var space=Component.literal("  ");
        var comma=Component.literal(", ").withStyle(SpecialComponent.color_circuits);
        for(var t:types.entrySet()){
            String key=t.getKey().getNamespace()+"."+t.getKey().getPath();
            out.add((I18n.exists(key)?Component.translatable(key):Component.literal(t.getKey().toString()))
                    .withStyle(SpecialComponent.color_recipe_type));
            // Combine only products with identical real circuit sets. Keep every numbered route.
            // A long group wraps into additional whole lines, each with its own circuit suffix.
            Map<Circuits,List<Component>> groups=new LinkedHashMap<>();
            for(var r:t.getValue()){
                groups.computeIfAbsent(new Circuits(r.circuits(),r.unnumbered()),k->new ArrayList<>()).add(name(r.product()));
            }
            var line=Component.empty();int lineW=0;
            for(var group:groups.entrySet()){
                var suffix=circuits(group.getKey());int sw=font.width(suffix);
                var part=Component.empty();int partW=0;
                List<Component> chunks=new ArrayList<>();
                for(var n:group.getValue()){
                    int nw=font.width(n),sep=partW==0?0:font.width(comma);
                    if(partW>0&&partW+sep+nw+sw>maxWidth){
                        chunks.add(part.append(suffix));part=Component.empty();partW=0;sep=0;
                    }
                    if(sep!=0)part.append(comma);
                    part.append(n);partW+=sep+nw;
                }
                if(partW>0)chunks.add(part.append(suffix));
                for(var chunk:chunks){
                    int cw=font.width(chunk),sep=lineW==0?0:font.width(space);
                    if(lineW>0&&lineW+sep+cw>maxWidth){
                        out.add(line);line=Component.empty();lineW=0;sep=0;
                    }
                    if(sep!=0)line.append(space);
                    line.append(chunk);lineW+=sep+cw;
                }
            }
            if(lineW>0)out.add(line);
        }
        return List.copyOf(out);
    }
    private DroneFirstProductsTooltip(){}
}
