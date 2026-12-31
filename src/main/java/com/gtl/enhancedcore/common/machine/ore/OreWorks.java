package com.gtl.enhancedcore.common.machine.ore;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.gtl.enhancedcore.common.util.MachineTooltips;
import com.gtladd.gtladditions.api.machine.feature.*;
import com.gtladd.gtladditions.api.pattern.StructureTierLayout;
import java.util.*;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import static com.gtl.enhancedcore.common.registration.MachineRegistrationSupport.requiredBlockBlock;

/** A single unchanging apron feeds five additive physical expansions. */
public final class OreWorks {
    public static final String NAME = "me_ore_processing_center";
    public static final ResourceLocation ID = GTLEnhancedcore.id(NAME);
    static final String UI = "gui.gtl_enhancedcore.ore_center.";
    static Component msg(String s, Object... args) { return Component.translatable(UI+s, args); }
    private static final String RES = "/data/gtl_enhancedcore/structures/"+NAME+".pattern.gz";
    private static final String[] SYMBOLS = {"abcd","ijklmn","qrstuvw","ABCDEFG","IJKLMNOP"};
    // Disjoint material sets keep the earlier processing stations intact on every expansion.
    private static final String[][] CASINGS = {
            {
                "gtceu:solid_machine_casing", "gtceu:steel_pipe_casing",
                "gtceu:frostproof_machine_casing", "gtceu:mv_machine_casing"
            },
            {
                "gtceu:robust_machine_casing", "gtlcore:iridium_casing",
                "gtceu:computer_heat_vent", "gtceu:high_power_casing",
                "gtceu:superconducting_coil", "gtceu:clean_machine_casing"
            },
            {
                "gtlcore:molecular_casing", "gtlcore:advanced_fusion_coil",
                "gtlcore:fusion_casing_mk4", "kubejs:containment_field_generator",
                "gtlcore:stellar_containment_casing", "gtlcore:degenerate_rhenium_constrained_casing",
                "gtlcore:enhance_hyper_mechanical_casing"
            },
            {
                "gtlcore:dimensionally_transcendent_casing", "gtladditions:gravity_stabilization_casing",
                "gtlcore:graviton_field_constraint_casing", "gtlcore:qft_coil",
                "kubejs:dimensional_bridge_casing", "gtlcore:advanced_stellar_containment_casing",
                "gtlcore:sps_casing"
            },
            {
                "gtlcore:dimension_connection_casing", "gtladditions:suprachronal_magnetic_confinement_casing",
                "gtladditions:temporal_anchor_field_casing", "kubejs:spacetime_compression_field_generator",
                "kubejs:dimension_creation_casing", "kubejs:dimensional_stability_casing",
                "gtlcore:ultimate_stellar_containment_casing", "gtladditions:nanochip_casing"
            }
    };
    private static final String[] VOLT = {"","MV","LuV","UHV","UXV","MAX"};
    private static final String[] FACTORIES = {"","","","gtceu:integrated_ore_processor",
            "gtceu:advanced_integrated_ore_processor","gtladditions:space_infinity_integrated_ore_processor"};
    public record Limits(int parallel,int threads,int time,int power,int fluid,int yieldPercent) {}
    static final Limits[] LIMITS = {null,new Limits(1280,20,40,100,100,100),
            new Limits(8192,320,20,80,75,100),new Limits(262144,640,10,60,50,110),
            new Limits(16777216,1280,5,40,25,125),new Limits(Integer.MAX_VALUE,Integer.MAX_VALUE,1,25,10,150)};
    static Limits limits(int stage,int voltage) {
        if (stage>=2) return LIMITS[stage];
        int n=Math.clamp(voltage-GTValues.MV,0,GTValues.IV-GTValues.MV);
        var mv=LIMITS[1];
        return n==0?mv:new Limits(mv.parallel+2000*n,mv.threads+80*n,mv.time,mv.power,mv.fluid,mv.yieldPercent);
    }
    public static String tier(int s) {return VOLT[Math.clamp(s,0,5)];}
    private record Previous(int stage) implements TierCondition {
        @Override public boolean test(IStructureTierMachine target) {
            return target instanceof OreCenterMachine machine && machine.liveStage()==stage && !machine.book.busy();
        }
        @Override public Component describe(IStructureTierMachine target) {return describeRequirement();}
        @Override public Component describeRequirement() {return msg("previous",tier(stage));}
    }
    private static TierRequirement requirement(int s) {
        List<TierCost> cost=new ArrayList<>();
        if (s>=3) cost.add(TierCost.Companion.of(FACTORIES[s],s==5 ? 1L : 4L));
        String v=VOLT[s].toLowerCase(Locale.ROOT);
        cost.add(TierCost.Companion.of(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                new ResourceLocation("gtceu","circuits/"+v)),Math.min(64,4L<<s)));
        String prefix=(s==5?"gtlcore:":"gtceu:")+v+"_";
        cost.add(TierCost.Companion.of(prefix+(s==4?"sensor":"robot_arm"),Math.min(32,2L<<s)));
        if (s==2) cost.add(TierCost.Companion.of(prefix+"sensor",8L));
        cost.add(TierCost.Companion.of(prefix+(s==2?"electric_pump":"field_generator"),switch(s){case 2->8L;case 3->4L;case 4->16L;default->32L;}));
        return new TierRequirement(cost,List.of(new Previous(s-1)));
    }
    public static final StructureTierSpec SPEC = new StructureTierSpec(1,5,
            IntStream.rangeClosed(2,5).mapToObj(OreWorks::requirement).toList());
    static final class Plan {
        static final StructureTierLayout LAYOUT=
                com.gtl.enhancedcore.common.structure.OreTierLayout.create(RES,c->stage((char)c));
        static int stage(char cell) {
            if(cell==' '||cell=='S'||cell=='#')return 0;
            for(int i=0;i<5;i++) if(cell=='1'+i||SYMBOLS[i].indexOf(cell)>=0)return i==0?0:i+1;
            throw new IllegalArgumentException("Unknown ore works cell "+cell);
        }
    }
    private static BlockPattern blueprint(MultiblockMachineDefinition definition) {
        var factory=StructurePatterns.start(RES);
        var mv=com.gregtechceu.gtceu.common.data.GTMachines.ENERGY_INPUT_HATCH[GTValues.MV].getBlock();
        var power=PartAbility.INPUT_ENERGY.getAllBlocks().stream()
                .sorted(Comparator.comparing(block->block!=mv))
                .toArray(net.minecraft.world.level.block.Block[]::new);
        for(int i=0;i<5;i++){
            for(int k=0;k<CASINGS[i].length;k++)
                factory.where(SYMBOLS[i].charAt(k),Predicates.blocks(requiredBlockBlock(CASINGS[i][k])));
            factory.where((char)('1'+i),Predicates.air());
        }
        return factory.where('S',Predicates.controller(Predicates.blocks(new IMachineBlock[]{definition.get()})))
                .where('#',Predicates.blocks(requiredBlockBlock("gtceu:solid_machine_casing"))
                        .or(Predicates.blocks(power).setMinGlobalLimited(1).setMaxGlobalLimited(2).setPreviewCount(1))
                        .or(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setPreviewCount(1))
                        .or(Predicates.abilities(PartAbility.IMPORT_ITEMS).setPreviewCount(1))
                        .or(Predicates.blocks(requiredBlockBlock("gtladditions:spectral_analysis_hatch"))
                                .setPreviewCount(0))).build();
    }
    public static MultiblockMachineDefinition register() {
        return GTLEnhancedcore.REGISTRATE.multiblock(NAME,OreCenterMachine::new)
                .langValue("ME 矿石处理中心").rotationState(RotationState.NON_Y_AXIS).allowExtendedFacing(false)
                .appearanceBlock(()->requiredBlockBlock("gtceu:solid_machine_casing"))
                .recipeTypes(GTLRecipeTypes.INTEGRATED_ORE_PROCESSOR)
                .pattern(OreWorks::blueprint)
                .tooltipBuilder(MachineTooltips.create("ore_center", Map.of(
                        UI + "tip.5", new Object[]{LIMITS[1].parallel, LIMITS[1].threads,
                                limits(1, GTValues.IV).parallel, limits(1, GTValues.IV).threads}),
                        GTLRecipeTypes.INTEGRATED_ORE_PROCESSOR))
                .workableCasingRenderer(new ResourceLocation("gtceu","block/casings/solid/machine_casing_solid_steel"),
                        GTLEnhancedcore.id("block/multiblock/"+NAME)).register();
    }
    private OreWorks() {}
}
