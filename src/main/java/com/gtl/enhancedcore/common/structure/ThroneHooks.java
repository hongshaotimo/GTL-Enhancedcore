package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.throne.ThronePlan;
import com.gtl.enhancedcore.common.throne.ThronePlan.Offset;
import com.gtladd.gtladditions.common.machine.multiblock.MultiBlockMachine;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ForgeOfTheAntichrist;
import com.gtladd.gtladditions.common.machine.multiblock.controller.module.ForgeOfTheAntichristModuleBase;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.gtlcore.gtlcore.utils.datastructure.ModuleRenderInfo;

public final class ThroneHooks {
    private ThroneHooks() {}
    private static final class Gate {
        static final boolean ENABLED = MachineOverrideConfig.current().replaceOriginalStructures()
                && ThronePlan.TYPES.stream().allMatch(k -> GtlMegastructurePatterns.targets(new ResourceLocation("gtladditions", k)));
    }
    public static boolean enabled() { return Gate.ENABLED; }
    public interface Access {
        ThroneState enhancedcore$throne();
    }
    public static ThroneState state(Object m) { return ((Access) m).enhancedcore$throne(); }
    public static int kind(MultiblockControllerMachine m) {
        if (!(m instanceof ForgeOfTheAntichrist || m instanceof ForgeOfTheAntichristModuleBase)) return -1;
        var id = m.getDefinition().getId();
        if (!"gtladditions".equals(id.getNamespace())) return -1;
        int kind = ThronePlan.TYPES.indexOf(id.getPath());
        if ((kind == 0) != (m instanceof ForgeOfTheAntichrist)) return -1;
        return kind;
    }
    public static DraconicModel.Placement placement(MultiblockControllerMachine m, Offset focus) {
        return DraconicModel.Placement.at(m, m.getFrontFacing(), m.getUpwardsFacing(), m.isFlipped(), focus.y(), focus.z());
    }
    public static DraconicModel.Placement axes(MultiblockControllerMachine m) {
        return placement(m, new Offset(0,0,0));
    }
    static BlockPos at(DraconicModel.Placement p, Offset local) {
        return BlockPos.of(p.pos(-local.x(), local.y(), -local.z()));
    }
    static int seatIndex(DraconicModel.Placement p, BlockPos seat) {
        long xyz = p.localCell(seat);
        return ThronePlan.seatAt(new Offset(-BlockPos.getX(xyz), BlockPos.getY(xyz), -BlockPos.getZ(xyz)));
    }
    static boolean alive(MultiblockControllerMachine m) {
        return m.isFormed() && !m.getHolder().self().isRemoved();
    }
    static boolean aligned(ForgeOfTheAntichrist host, ForgeOfTheAntichristModuleBase module) {
        // The two independent symmetric structures may have opposite flip flags.
        return host.getLevel() == module.getLevel() && alive(host) && alive(module)
            && host.getFrontFacing() == module.getFrontFacing()
            && host.getUpwardsFacing() == module.getUpwardsFacing() && kind(module) > 0;
    }
    public static boolean validHost(ForgeOfTheAntichristModuleBase module, BlockPos pos) {
        return pos != null && module.getLevel() instanceof ServerLevel level && level.hasChunkAt(pos)
            && MetaMachine.getMachine(level, pos) instanceof ForgeOfTheAntichrist host && aligned(host, module)
            && seatIndex(axes(host), module.getPos()) >= 0;
    }
    public static BlockPos[] candidates(MultiblockControllerMachine m, boolean reverse) {
        var axes = axes(m);
        var found = new ArrayList<BlockPos>(16);
        for (int i=0; i<16; i++) {
            Offset seat = ThronePlan.seat(i);
            BlockPos pos = at(axes, reverse ? seat.negate() : seat);
            if (m.getLevel() instanceof ServerLevel level) {
                if (reverse) {
                    if (!validHost((ForgeOfTheAntichristModuleBase)m, pos)) continue;
                } else if (!level.hasChunkAt(pos) ||
                    !(MetaMachine.getMachine(level, pos) instanceof ForgeOfTheAntichristModuleBase module) ||
                    !aligned((ForgeOfTheAntichrist)m, module)) continue;
            }
            found.add(pos);
        }
        return found.toArray(BlockPos[]::new);
    }
    public static List<ModuleRenderInfo> example() {
        var r = MultiBlockMachine.INSTANCE;
        MultiblockMachineDefinition[] defs = {null, r.getHELIOFLARE_POWER_FORGE(),
                r.getHELIOFLUIX_MELTING_CORE(), r.getHELIOFUSION_EXOTICIZER(),
                r.getHELIOTHERMAL_PLASMA_FABRICATOR(), r.getHELIOPHASE_LEYLINE_CRYSTALLIZER()};
        var out = new ArrayList<ModuleRenderInfo>(16);
        for (int j=0; j<16; j++) {
            Offset d = ThronePlan.seat(j);
            out.add(new ModuleRenderInfo(new BlockPos(-d.x(), d.y(), -d.z()), Direction.NORTH, Direction.UP,
                    Direction.NORTH, Direction.UP, defs[ThronePlan.example(j)]));
        }
        return List.copyOf(out);
    }
}
