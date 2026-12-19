package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.block.ICoilType;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

/** Source/visual contracts for the four checked blueprints; no recipes or ability re-declarations. */
public final class FourthBatchPatterns {
    public static final ResourceLocation MABS = new ResourceLocation("gtceu", "mega_alloy_blast_smelter");
    public static final ResourceLocation MBF = new ResourceLocation("gtceu", "mega_blast_furnace");
    public static final ResourceLocation DECAY = new ResourceLocation("gtceu", "decay_hastener");
    public static final ResourceLocation NCF = new ResourceLocation("gtl_enhancedcore", "neutron_control_factory");
    public static final String NCF_RESOURCE = "/data/gtl_enhancedcore/structures/neutron_control_factory_sq1.pattern.gz";
    private static final String LEGACY_NCF = "/data/gtl_enhancedcore/structures/zzkzgc.pattern.gz";
    private static final RelativeDirection[] DIR = {RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT};

    private FourthBatchPatterns() {}

    public static boolean targets(ResourceLocation id) {
        return MABS.equals(id) || MBF.equals(id) || DECAY.equals(id) || NCF.equals(id);
    }

    public static boolean neutronSelected() {
        // Startup rollback to the original own-namespace geometry, not an in-world conversion.
        return MachineOverrideConfig.current().replaceOriginalStructures();
    }

    static String neutronResource() { return neutronSelected() ? NCF_RESOURCE : LEGACY_NCF; }

    public static FactoryBlockPattern neutronBuilder() {
        if (!StructurePatterns.data(NCF_RESOURCE).dimensions(23, 21, 21))
            throw new IllegalStateException("Invalid NCF-SQ1.1 geometry");
        return StructurePatterns.start(NCF_RESOURCE);
    }

    public static boolean selected(MultiblockControllerMachine machine) {
        var def = machine.getDefinition();
        var id = def.getId();
        if (NCF.equals(id)) return neutronSelected();
        return targets(id) && StructurePatterns.usesReplacement(def);
    }

    public static boolean matches(MultiblockControllerMachine machine, int w, int h, int d, int x, int y, int z) {
        if (!selected(machine)) return false;
        var bp = machine.getPattern();
        if (bp == null || !Arrays.equals(bp.structureDir, DIR) || bp.aisleRepetitions.length != d) return false;
        var access = (BlockPatternAccessor) bp;
        var grid = access.gtlEnhancedcore$getBlockMatches();
        var center = access.enhanced$getCenterOffset();
        return grid.length == d && grid[0].length == h && grid[0][0].length == w
                && center[0] == x && center[1] == y && center[2] == z && grid[z][y][x].isController;
    }

    /**
     * GTL's native MBF preview exposes every registered coil in tier order.
     * Keep that sequence but use the actually selected replacement grid, not its old 13x17x13 shape.
     */
    public static List<MultiblockShapeInfo> megaBlastPreviews(BlockPattern pattern) {
        var grid = pattern.getPreview(NativeStructureHollowing.minimumRepetitions(pattern.aisleRepetitions));
        var types = GTCEuAPI.HEATING_COILS.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<ICoilType, ?> e) -> e.getKey().getTier())).toList();
        var coils = new HashSet<Block>();
        for (var type : types) coils.add(type.getValue().get());
        var places = new ArrayList<int[]>();
        for (int a = 0; a < grid.length; a++)
            for (int b = 0; b < grid[a].length; b++)
                for (int c = 0; c < grid[a][b].length; c++) {
                    var source = grid[a][b][c];
                    if (source != null && coils.contains(source.getBlockState().getBlock())) places.add(new int[]{a, b, c});
                }
        // A resource-pack/GTCEu disagreement must not silently create partially substituted coils.
        if (places.size() != 96) return List.of(new MultiblockShapeInfo(grid));
        var shapes = new ArrayList<MultiblockShapeInfo>(types.size());
        for (var type : types) {
            var next = grid.clone();
            BlockInfo coil = BlockInfo.fromBlockState(type.getValue().get().defaultBlockState());
            for (var p : places) {
                if (next[p[0]] == grid[p[0]]) next[p[0]] = grid[p[0]].clone();
                if (next[p[0]][p[1]] == grid[p[0]][p[1]]) next[p[0]][p[1]] = grid[p[0]][p[1]].clone();
                next[p[0]][p[1]][p[2]] = coil;
            }
            shapes.add(new MultiblockShapeInfo(next));
        }
        return List.copyOf(shapes);
    }
}
