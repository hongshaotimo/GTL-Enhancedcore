package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Real Forge Create World/RecipeManager regression; only enabled in a marked, isolated instance. */
@Mod("enhancedcore_audit")
public final class SeriesRecipeWorldChecks {
    private static final String WORLD = "gtladd-series-recipe-audit";
    private static final String NANO = "gtl_enhancedcore:nano_forge_series";
    private static final String FUSION = "gtl_enhancedcore:fusion_reactor_series";
    private static final String COMPRESSED = "gtl_enhancedcore:compressed_fusion_reactor_series";
    private static final Set<String> RETIRED = Set.of("gtceu:nano_forge_1","gtceu:nano_forge_2",
            "gtceu:nano_forge_3","gtceu:nano_core","gtceu:luv_fusion_reactor","gtceu:zpm_fusion_reactor",
            "gtceu:uv_fusion_reactor","gtceu:uhv_fusion_reactor","gtceu:uev_fusion_reactor",
            "gtceu:luv_compressed_fusion_reactor","gtceu:zpm_compressed_fusion_reactor",
            "gtceu:uv_compressed_fusion_reactor","gtceu:uhv_compressed_fusion_reactor","gtceu:uev_compressed_fusion_reactor");
    private CompletableFuture<Map<String,Object>> checked;
    private boolean creating, done;
    private int enteredTicks;

    public SeriesRecipeWorldChecks() { MinecraftForge.EVENT_BUS.addListener(this::tick); }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done || !Boolean.getBoolean("gtl.seriesRecipeWorld.audit")) return;
        var mc = Minecraft.getInstance();
        var dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        if (!Files.isRegularFile(dir.resolve("series-recipe-world.marker"))) return;
        try {
            if (!creating) {
                if (mc.getOverlay()!=null || !(mc.screen instanceof TitleScreen)) return;
                if (mc.level!=null || Files.exists(dir.resolve("saves").resolve(WORLD)))
                    throw new IllegalStateException("Fresh audit world required");
                creating=true;
                mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings("GTLAdd recipe compatibility audit",
                        GameType.CREATIVE,false,Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT),
                        new WorldOptions(18122026L,false,false),
                        regs -> regs.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions());
                return;
            }
            if (mc.player==null || mc.getSingleplayerServer()==null || mc.level==null || mc.getOverlay()!=null) return;
            if (++enteredTicks < 60) return;
            var server = mc.getSingleplayerServer();
            if (checked == null) {
                checked = server.submit(() -> verify(server));
                return;
            }
            if (!checked.isDone()) return;
            var result = checked.join();
            try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(dir.resolve("entered-world.png"));
            }
            result.put("status","PASS");
            save(mc, result);
        } catch (Throwable ex) {
            ex.printStackTrace();
            save(mc,Map.of("status","FAIL","clientTicks",enteredTicks,"error",ex.toString()));
        }
    }

    private Map<String,Object> verify(net.minecraft.server.MinecraftServer server) {
        String addVersion=ModList.get().getModContainerById("gtladditions").orElseThrow().getModInfo().getVersion().toString();
        if (!addVersion.equals("3.6.10Custom-fix3")) throw new IllegalStateException("Wrong runtime ADD: "+addVersion);
        Map<String,List<GTRecipe>> found = new LinkedHashMap<>();
        for (String id:List.of(NANO,FUSION,COMPRESSED)) found.put(id,new ArrayList<>());
        List<String> retired = new ArrayList<>();
        for (var recipe:server.getRecipeManager().getRecipes()) {
            if (recipe instanceof GTRecipe gt) {
                for (var out:gt.getOutputContents(ItemRecipeCapability.CAP)) {
                    if (!(out.getContent() instanceof Ingredient ing)) continue;
                    for (var stack:ing.getItems()) {
                        var key=ForgeRegistries.ITEMS.getKey(stack.getItem());
                        if (key==null) continue;
                        var id=key.toString();
                        if (found.containsKey(id) && !found.get(id).contains(gt)) found.get(id).add(gt);
                        if (RETIRED.contains(id)) retired.add(id+" <- "+gt.getId());
                    }
                }
            } else {
                var key=ForgeRegistries.ITEMS.getKey(recipe.getResultItem(server.registryAccess()).getItem());
                if (key!=null && (RETIRED.contains(key.toString()) || found.containsKey(key.toString())))
                    retired.add("unexpected other acquisition: "+key+" <- "+recipe.getId());
            }
        }
        if (!retired.isEmpty()) throw new IllegalStateException("Still independently craftable: "+retired);
        var details=new LinkedHashMap<String,Object>();
        found.forEach((id, recipes) -> {
            if(recipes.size()!=1) throw new IllegalStateException(id+" expected one recipe, found "+recipes.size());
            var recipe=recipes.get(0);
            var type=id.equals(NANO)? GTRecipeTypes.ASSEMBLY_LINE_RECIPES:GTRecipeTypes.ASSEMBLER_RECIPES;
            if(recipe.recipeType!=type) throw new IllegalStateException(id+" wrong type: "+recipe.recipeType);
            List<String> research = new ArrayList<>();
            for (var condition:recipe.conditions) {
                if (!(condition instanceof ResearchCondition nativeResearch)) continue;
                for (var entry:nativeResearch.data) {
                    research.add(entry.getResearchId()+"/"+ForgeRegistries.ITEMS.getKey(entry.getDataItem().getItem()));
                }
            }
            if (id.equals(NANO) && (!research.equals(List.of("1x_gtceu_carbon_nanoswarm/gtceu:data_orb"))
                    || recipe.duration<=0 || recipe.data.getInt("euTier")!=8
                    || !recipe.getId().toString().equals("gtceu:"+type.registryName.getPath()+"/nano_forge_1")))
                throw new IllegalStateException("Changed native Nano acquisition: "+research+" "+recipe.data+" "+recipe.getId()+" ticks="+recipe.duration);
            if(!id.equals(NANO) && !recipe.getId().toString().equals("gtl_enhancedcore:"+type.registryName.getPath()+"/equipment/"+id.split(":")[1]))
                throw new IllegalStateException("Wrong bundled recipe id: "+recipe.getId());
            details.put(id,Map.of("recipe",recipe.getId().toString(),"duration",recipe.duration,
                    "data",recipe.data.toString(),"research",research));
        });
        var result = new LinkedHashMap<String,Object>();
        result.put("add",addVersion); result.put("clientWorldTicks",enteredTicks);
        result.put("serverGameTime",server.overworld().getGameTime());
        result.put("serverPlayers",server.getPlayerList().getPlayers().size());
        result.put("recipes",details); result.put("retiredControllersWithOutput",retired);
        return result;
    }

    private void save(Minecraft mc, Map<String,Object> result) {
        done = true;
        try { Files.writeString(mc.gameDirectory.toPath().resolve("series-recipe-world.json"),
                new GsonBuilder().setPrettyPrinting().create().toJson(result)); }
        catch (Exception ex) { ex.printStackTrace(); }
        mc.stop();
    }
}
