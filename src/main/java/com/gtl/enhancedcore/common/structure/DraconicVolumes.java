// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.ForeignStructureBoundary;
import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.machine.WeatherAnchorMachine;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import com.gtl.enhancedcore.common.machine.ore.OreWorks;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell.Spec;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntBiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.registries.ForgeRegistries;

@EventBusSubscriber(
    modid = "gtl_enhancedcore"
)
public final class DraconicVolumes {
    private final IdentityHashMap<MultiblockControllerMachine, DraconicVolumes.Entry> controllers = new IdentityHashMap<>();
    private final Set<MultiblockControllerMachine> clientOwners = Collections.newSetFromMap(new IdentityHashMap<>());
    private volatile AggregationShell[] looms = new AggregationShell[0];
    private volatile StellarShell[] stations = new StellarShell[0];
    private volatile CausalityShell[] terminals = new CausalityShell[0];
    private volatile ImpulseShell[] presses = new ImpulseShell[0];
    private volatile MeridianShell[] meridians = new MeridianShell[0];
    private volatile AstrographShell[] charts = new AstrographShell[0];
    private volatile OreCenterShell[] oreCenters = new OreCenterShell[0];
    private volatile HarmonyShell[] eyes = new HarmonyShell[0];
    private volatile ThroneShell[] thrones = new ThroneShell[0];
    private volatile GateShell[] gates = new GateShell[0];
    private volatile WeatherAnchorShell[] weatherAnchors = new WeatherAnchorShell[0];
    private volatile OrbitalMachineShell[] orbital = new OrbitalMachineShell[0];
    private volatile WorkableMultiblockMachine[] factoryAttachments = new WorkableMultiblockMachine[0];
    private final LongOpenHashSet pressDirty = new LongOpenHashSet();
    final ShellAudience views = new ShellAudience();
    private volatile DraconicVolumes.Snapshot snapshot;
    private boolean dirty;
    private volatile RiftSite[] rifts = new RiftSite[0];
    private volatile Te1Site[] te1s = new Te1Site[0];
    public final Te1Views te1Views = new Te1Views();
    private volatile Dt3Site[] dt3s = new Dt3Site[0];
    public final Dt3Views dt3Views = new Dt3Views();
    private volatile Macro3Site[] macro3s = new Macro3Site[0];
    private volatile Culture1Site[] culture1s = new Culture1Site[0];
    private volatile Bagua2Site[] bagua2s = new Bagua2Site[0];
    private volatile NeutronAna2Site[] neutronAna2s = new NeutronAna2Site[0];
    private volatile Elevator22Site[] elevator22s = new Elevator22Site[0];
    private volatile Mixer1Site[] mixer1s = new Mixer1Site[0];
    private volatile Syphon1Site[] syphon1s = new Syphon1Site[0];
    private volatile Aep1Site[] aep1s = new Aep1Site[0];
    private volatile Spc21Site[] spc21s = new Spc21Site[0];
    private volatile Mass1Site[] mass1s = new Mass1Site[0];
    private volatile Stellar2Site[] stellar2s = new Stellar2Site[0];
    private volatile Quantum2Site[] quantum2s = new Quantum2Site[0];
    private volatile Scaling2Site[] scaling2s = new Scaling2Site[0];
    private volatile ElementCopySite[] copies = new ElementCopySite[0];

    public static DraconicVolumes of(Level level) {
        return ((DraconicVolumes.Access)level).enhancedcore$draconicVolumes();
    }

    public AstrographShell[] charts() {
        return this.charts;
    }

    public HarmonyShell[] eyes() {
        return this.eyes;
    }

    public ThroneShell[] thrones() {
        return this.thrones;
    }

    public GateShell[] gates() {
        return this.gates;
    }

    public OrbitalMachineShell[] orbital() {
        return this.orbital;
    }

    public WorkableMultiblockMachine[] factoryAttachments() {
        return this.factoryAttachments;
    }

    private static boolean isFactoryAttachment(MultiblockControllerMachine machine) {
        ResourceLocation id = machine.getDefinition().getId();
        return OreWorks.ID.equals(id)
            || NanoForgeSeriesMachine.ID.equals(id)
            || FactoryPresentation.targets(id)
            || NeutronActivatorY1.ID.equals(id)
            || EicV1Structure.target(id) && EicV1Structure.enabled();
    }

    public MeridianShell[] meridians() {
        return this.meridians;
    }

    public WeatherAnchorShell[] weatherAnchors() {
        return this.weatherAnchors;
    }

    public ImpulseShell[] presses() {
        return this.presses;
    }

    public AggregationShell[] looms() {
        return this.looms;
    }

    public StellarShell[] stations() {
        return this.stations;
    }

    public CausalityShell[] terminals() {
        return this.terminals;
    }

    public RiftSite[] rifts() {
        return this.rifts;
    }

    public Te1Site[] te1s() {
        return this.te1s;
    }

    public Dt3Site[] dt3s() {
        return this.dt3s;
    }

    public Macro3Site[] macro3s() {
        return this.macro3s;
    }

    public Culture1Site[] culture1s() {
        return this.culture1s;
    }

    public Bagua2Site[] bagua2s() {
        return this.bagua2s;
    }

    public NeutronAna2Site[] neutronAna2s() {
        return this.neutronAna2s;
    }

    public Elevator22Site[] elevator22s() {
        return this.elevator22s;
    }

    public Mixer1Site[] mixer1s() {
        return this.mixer1s;
    }

    public Syphon1Site[] syphon1s() {
        return this.syphon1s;
    }

    public Aep1Site[] aep1s() {
        return this.aep1s;
    }

    public Spc21Site[] spc21s() {
        return this.spc21s;
    }

    public Mass1Site[] mass1s() {
        return this.mass1s;
    }

    public Stellar2Site[] stellar2s() {
        return this.stellar2s;
    }

    public Quantum2Site[] quantum2s() {
        return this.quantum2s;
    }

    public Scaling2Site[] scaling2s() {
        return this.scaling2s;
    }

    public ElementCopySite[] copies() {
        return this.copies;
    }

    public void track(MultiblockControllerMachine machine) {
        if (ForeignStructureBoundary.allowMachine(machine)) {
            if (machine instanceof WorkableMultiblockMachine m && RiftSite.ID.equals(m.getDefinition().getId())) {
                boolean found = false;

                for (RiftSite s : this.rifts) {
                    if (s.machine == m) {
                        found = true;
                    }
                }

                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                if (!found) {
                    RiftSite[] a = Arrays.copyOf(this.rifts, this.rifts.length + 1);
                    a[a.length - 1] = new RiftSite(m);
                    this.rifts = a;
                }
            }

            if (machine instanceof WorkableMultiblockMachine m && Te1Site.ID.equals(m.getDefinition().getId())) {
                boolean found = false;

                for (Te1Site site : this.te1s) {
                    if (site.machine == m) {
                        found = true;
                    }
                }

                if (!found) {
                    Te1Site[] next = Arrays.copyOf(this.te1s, this.te1s.length + 1);
                    next[next.length - 1] = new Te1Site(m);
                    this.te1s = next;
                }
            }

            if (machine instanceof WorkableMultiblockMachine m && Dt3Site.ID.equals(m.getDefinition().getId())) {
                boolean found = false;

                for (Dt3Site sitex : this.dt3s) {
                    if (sitex.machine == m) {
                        found = true;
                    }
                }

                if (!found) {
                    Dt3Site[] next = Arrays.copyOf(this.dt3s, this.dt3s.length + 1);
                    next[next.length - 1] = new Dt3Site(m);
                    this.dt3s = next;
                }
            }

            if (machine instanceof WorkableMultiblockMachine m && Macro3Site.ID.equals(m.getDefinition().getId())) {
                boolean found = false;

                for (Macro3Site sitexx : this.macro3s) {
                    if (sitexx.machine == m) {
                        found = true;
                    }
                }

                if (!found) {
                    Macro3Site[] next = Arrays.copyOf(this.macro3s, this.macro3s.length + 1);
                    next[next.length - 1] = new Macro3Site(m);
                    this.macro3s = next;
                }
            }

            if (machine instanceof WorkableMultiblockMachine m && Culture1Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (Culture1Site sx : this.culture1s) {
                    if (sx.machine == m) {
                        return;
                    }
                }

                Culture1Site[] next = Arrays.copyOf(this.culture1s, this.culture1s.length + 1);
                next[next.length - 1] = new Culture1Site(m);
                this.culture1s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && Bagua2Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (Bagua2Site sxx : this.bagua2s) {
                    if (sxx.machine == m) {
                        return;
                    }
                }

                Bagua2Site[] next = Arrays.copyOf(this.bagua2s, this.bagua2s.length + 1);
                next[next.length - 1] = new Bagua2Site(m);
                this.bagua2s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && NeutronAna2Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (NeutronAna2Site sxxx : this.neutronAna2s) {
                    if (sxxx.machine == m) {
                        return;
                    }
                }

                NeutronAna2Site[] next = Arrays.copyOf(this.neutronAna2s, this.neutronAna2s.length + 1);
                next[next.length - 1] = new NeutronAna2Site(m);
                this.neutronAna2s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && Elevator22Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (Elevator22Site sxxxx : this.elevator22s) {
                    if (sxxxx.machine == m) {
                        return;
                    }
                }

                Elevator22Site[] next = Arrays.copyOf(this.elevator22s, this.elevator22s.length + 1);
                next[next.length - 1] = new Elevator22Site(m);
                this.elevator22s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && Mixer1Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (Mixer1Site sxxxxx : this.mixer1s) {
                    if (sxxxxx.machine == m) {
                        return;
                    }
                }

                Mixer1Site[] next = Arrays.copyOf(this.mixer1s, this.mixer1s.length + 1);
                next[next.length - 1] = new Mixer1Site(m);
                this.mixer1s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && Syphon1Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (Syphon1Site sxxxxxx : this.syphon1s) {
                    if (sxxxxxx.machine == m) {
                        return;
                    }
                }

                Syphon1Site[] next = Arrays.copyOf(this.syphon1s, this.syphon1s.length + 1);
                next[next.length - 1] = new Syphon1Site(m);
                this.syphon1s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && Aep1Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (Aep1Site sxxxxxxx : this.aep1s) {
                    if (sxxxxxxx.machine == m) {
                        return;
                    }
                }

                Aep1Site[] next = Arrays.copyOf(this.aep1s, this.aep1s.length + 1);
                next[next.length - 1] = new Aep1Site(m);
                this.aep1s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && Spc21Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (Spc21Site sxxxxxxxx : this.spc21s) {
                    if (sxxxxxxxx.machine == m) {
                        return;
                    }
                }

                Spc21Site[] next = Arrays.copyOf(this.spc21s, this.spc21s.length + 1);
                next[next.length - 1] = new Spc21Site(m);
                this.spc21s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && Mass1Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (Mass1Site sxxxxxxxxx : this.mass1s) {
                    if (sxxxxxxxxx.machine == m) {
                        return;
                    }
                }

                Mass1Site[] next = Arrays.copyOf(this.mass1s, this.mass1s.length + 1);
                next[next.length - 1] = new Mass1Site(m);
                this.mass1s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && Stellar2Site.ID.equals(m.getDefinition().getId())) {
                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                for (Stellar2Site sxxxxxxxxxx : this.stellar2s) {
                    if (sxxxxxxxxxx.machine == m) {
                        return;
                    }
                }

                Stellar2Site[] next = Arrays.copyOf(this.stellar2s, this.stellar2s.length + 1);
                next[next.length - 1] = new Stellar2Site(m);
                this.stellar2s = next;
            }

            if (machine instanceof WorkableMultiblockMachine m && Quantum2Site.ID.equals(m.getDefinition().getId())) {
                boolean found = false;

                for (Quantum2Site sitexxx : this.quantum2s) {
                    if (sitexxx.machine == m) {
                        found = true;
                    }
                }

                if (!found) {
                    Quantum2Site[] next = Arrays.copyOf(this.quantum2s, this.quantum2s.length + 1);
                    next[next.length - 1] = new Quantum2Site(m);
                    this.quantum2s = next;
                }
            }

            if (machine instanceof WorkableMultiblockMachine m && Scaling2Site.ID.equals(m.getDefinition().getId())) {
                boolean found = false;

                for (Scaling2Site sitexxxx : this.scaling2s) {
                    if (sitexxxx.machine == m) {
                        found = true;
                    }
                }

                if (!found) {
                    Scaling2Site[] next = Arrays.copyOf(this.scaling2s, this.scaling2s.length + 1);
                    next[next.length - 1] = new Scaling2Site(m);
                    this.scaling2s = next;
                }
            }

            if (machine instanceof WorkableMultiblockMachine m && ElementCopySite.ID.equals(m.getDefinition().getId())) {
                boolean found = false;

                for (ElementCopySite sxxxxxxxxxxx : this.copies) {
                    if (sxxxxxxxxxxx.machine == m) {
                        found = true;
                    }
                }

                if (machine.getLevel().isClientSide) {
                    this.clientOwners.add(machine);
                }

                if (!found) {
                    ElementCopySite[] a = Arrays.copyOf(this.copies, this.copies.length + 1);
                    a[a.length - 1] = new ElementCopySite(m);
                    this.copies = a;
                }
            }

            if (machine instanceof OreCenterMachine center) {
                for (OreCenterShell shell : this.oreCenters) {
                    if (shell.machine == machine) {
                        return;
                    }
                }

                OreCenterShell[] next = Arrays.copyOf(this.oreCenters, this.oreCenters.length + 1);
                next[this.oreCenters.length] = new OreCenterShell(center);
                this.oreCenters = next;
            }

            Spec spec = OrbitalMachineShell.spec(machine);
            if (spec != null) {
                for (OrbitalMachineShell shellx : this.orbital) {
                    if (shellx.machine == machine) {
                        return;
                    }
                }

                OrbitalMachineShell[] next = Arrays.copyOf(this.orbital, this.orbital.length + 1);
                next[this.orbital.length] = new OrbitalMachineShell(machine, spec);
                this.orbital = next;
            } else if (machine.getLevel().isClientSide && machine instanceof WorkableMultiblockMachine factory && isFactoryAttachment(machine)) {
                for (WorkableMultiblockMachine existing : this.factoryAttachments) {
                    if (existing == factory) {
                        return;
                    }
                }

                WorkableMultiblockMachine[] next = Arrays.copyOf(this.factoryAttachments, this.factoryAttachments.length + 1);
                next[this.factoryAttachments.length] = factory;
                this.factoryAttachments = next;
            } else if (DraconicModel.ID.equals(machine.getDefinition().getId())) {
                this.controllers.putIfAbsent(machine, null);
            } else if (MeridianShell.ID.equals(machine.getDefinition().getId())) {
                for (MeridianShell shellxx : this.meridians) {
                    if (shellxx.machine == machine) {
                        return;
                    }
                }

                MeridianShell[] next = Arrays.copyOf(this.meridians, this.meridians.length + 1);
                next[this.meridians.length] = new MeridianShell(machine);
                this.meridians = next;
            } else if (machine instanceof WorkableMultiblockMachine chart
                && AstrographShell.ID.equals(machine.getDefinition().getId())
                && AstrographShell.enabled()) {
                for (AstrographShell shellxxx : this.charts) {
                    if (shellxxx.machine == chart) {
                        return;
                    }
                }

                AstrographShell[] next = Arrays.copyOf(this.charts, this.charts.length + 1);
                next[this.charts.length] = new AstrographShell(chart);
                this.charts = next;
            } else if (machine instanceof WorkableMultiblockMachine eye && HarmonyShell.ID.equals(machine.getDefinition().getId()) && HarmonyShell.enabled()) {
                for (HarmonyShell shellxxxx : this.eyes) {
                    if (shellxxxx.machine == eye) {
                        return;
                    }
                }

                HarmonyShell[] next = Arrays.copyOf(this.eyes, this.eyes.length + 1);
                next[this.eyes.length] = new HarmonyShell(eye);
                this.eyes = next;
            } else if (machine instanceof ThroneHooks.Access && ThroneHooks.enabled() && ThroneHooks.kind(machine) >= 0) {
                for (ThroneShell shellxxxxx : this.thrones) {
                    if (shellxxxxx.machine == machine) {
                        return;
                    }
                }

                ThroneShell[] next = Arrays.copyOf(this.thrones, this.thrones.length + 1);
                next[this.thrones.length] = new ThroneShell(machine, ThroneHooks.kind(machine));
                this.thrones = next;
            } else if (machine instanceof WorkableMultiblockMachine gate && GateShell.ID.equals(machine.getDefinition().getId()) && GateShell.enabled()) {
                for (GateShell shellxxxxxx : this.gates) {
                    if (shellxxxxxx.machine == gate) {
                        return;
                    }
                }

                GateShell[] next = Arrays.copyOf(this.gates, this.gates.length + 1);
                next[this.gates.length] = new GateShell(gate);
                this.gates = next;
            } else if (machine instanceof WeatherAnchorMachine weather) {
                for (WeatherAnchorShell shellxxxxxxx : this.weatherAnchors) {
                    if (shellxxxxxxx.machine == weather) {
                        return;
                    }
                }

                WeatherAnchorShell[] next = Arrays.copyOf(this.weatherAnchors, this.weatherAnchors.length + 1);
                next[this.weatherAnchors.length] = new WeatherAnchorShell(weather);
                this.weatherAnchors = next;
            } else if (machine instanceof InfinitySingularityCompressorMachine press) {
                for (ImpulseShell shellxxxxxxxx : this.presses) {
                    if (shellxxxxxxxx.machine == press) {
                        return;
                    }
                }

                ImpulseShell[] next = Arrays.copyOf(this.presses, this.presses.length + 1);
                next[this.presses.length] = new ImpulseShell(press);
                this.presses = next;
            } else if (machine instanceof CausalityTerminalMachine terminal) {
                for (CausalityShell shellxxxxxxxxx : this.terminals) {
                    if (shellxxxxxxxxx.machine == terminal) {
                        return;
                    }
                }

                CausalityShell[] next = Arrays.copyOf(this.terminals, this.terminals.length + 1);
                next[this.terminals.length] = new CausalityShell(terminal);
                this.terminals = next;
            } else if (machine instanceof StellarVortexSpaceStationMachine station) {
                for (StellarShell shellxxxxxxxxxx : this.stations) {
                    if (shellxxxxxxxxxx.machine == machine) {
                        return;
                    }
                }

                StellarShell[] next = Arrays.copyOf(this.stations, this.stations.length + 1);
                next[this.stations.length] = new StellarShell(station);
                this.stations = next;
            } else {
                if (!(machine instanceof WorkableMultiblockMachine loom)
                    || !CreateAggregation.ID.equals(machine.getDefinition().getId())
                    || !CreateAggregation.enabled()) {
                    return;
                }

                for (AggregationShell shellxxxxxxxxxxx : this.looms) {
                    if (shellxxxxxxxxxxx.machine == machine) {
                        return;
                    }
                }

                AggregationShell[] next = Arrays.copyOf(this.looms, this.looms.length + 1);
                next[this.looms.length] = new AggregationShell(loom);
                this.looms = next;
            }

            if (machine.getLevel().isClientSide) {
                this.clientOwners.add(machine);
            }
        }
    }

    public void visualPartChanged(BlockPos pos, BlockState before, BlockState after) {
        if (ShellBridge.ENABLED) {
            this.views.partChanged(pos, before, after);
        }
    }

    public void untrack(MultiblockControllerMachine machine) {
        if (ShellBridge.ENABLED && machine.getLevel() instanceof ServerLevel level && level.getServer().isSameThread()) {
            this.views.detach(machine);
        }

        if (!this.clientOwners.isEmpty()) {
            this.clientOwners.remove(machine);
        }

        this.removeShell(machine);
    }

    private void removeShell(MultiblockControllerMachine machine) {
        if (this.te1s.length != 0 && Te1Site.ID.equals(machine.getDefinition().getId())) {
            for (Te1Site d : this.te1s) {
                if (d.machine == machine) {
                    d.detach();
                }
            }

            this.te1s = Arrays.stream(this.te1s).filter(dx -> dx.machine != machine).toArray(Te1Site[]::new);
        }

        if (this.dt3s.length != 0 && Dt3Site.ID.equals(machine.getDefinition().getId())) {
            for (Dt3Site dx : this.dt3s) {
                if (dx.machine == machine) {
                    dx.detach();
                }
            }

            this.dt3s = Arrays.stream(this.dt3s).filter(dxx -> dxx.machine != machine).toArray(Dt3Site[]::new);
        }

        if (this.macro3s.length != 0 && Macro3Site.ID.equals(machine.getDefinition().getId())) {
            this.macro3s = Arrays.stream(this.macro3s).filter(site -> site.machine != machine).toArray(Macro3Site[]::new);
        }

        if (this.culture1s.length != 0 && Culture1Site.ID.equals(machine.getDefinition().getId())) {
            this.culture1s = Arrays.stream(this.culture1s).filter(s -> s.machine != machine).toArray(Culture1Site[]::new);
        }

        if (this.bagua2s.length != 0 && Bagua2Site.ID.equals(machine.getDefinition().getId())) {
            this.bagua2s = Arrays.stream(this.bagua2s).filter(s -> s.machine != machine).toArray(Bagua2Site[]::new);
        }

        if (this.neutronAna2s.length != 0 && NeutronAna2Site.ID.equals(machine.getDefinition().getId())) {
            this.neutronAna2s = Arrays.stream(this.neutronAna2s).filter(s -> s.machine != machine).toArray(NeutronAna2Site[]::new);
        }

        if (this.elevator22s.length != 0 && Elevator22Site.ID.equals(machine.getDefinition().getId())) {
            this.elevator22s = Arrays.stream(this.elevator22s).filter(s -> s.machine != machine).toArray(Elevator22Site[]::new);
        }

        if (this.mixer1s.length != 0 && Mixer1Site.ID.equals(machine.getDefinition().getId())) {
            this.mixer1s = Arrays.stream(this.mixer1s).filter(s -> s.machine != machine).toArray(Mixer1Site[]::new);
        }

        if (this.syphon1s.length != 0 && Syphon1Site.ID.equals(machine.getDefinition().getId())) {
            this.syphon1s = Arrays.stream(this.syphon1s).filter(s -> s.machine != machine).toArray(Syphon1Site[]::new);
        }

        if (this.aep1s.length != 0 && Aep1Site.ID.equals(machine.getDefinition().getId())) {
            this.aep1s = Arrays.stream(this.aep1s).filter(s -> s.machine != machine).toArray(Aep1Site[]::new);
        }

        if (this.spc21s.length != 0 && Spc21Site.ID.equals(machine.getDefinition().getId())) {
            this.spc21s = Arrays.stream(this.spc21s).filter(s -> s.machine != machine).toArray(Spc21Site[]::new);
        }

        if (this.mass1s.length != 0 && Mass1Site.ID.equals(machine.getDefinition().getId())) {
            this.mass1s = Arrays.stream(this.mass1s).filter(s -> s.machine != machine).toArray(Mass1Site[]::new);
        }

        if (this.stellar2s.length != 0 && Stellar2Site.ID.equals(machine.getDefinition().getId())) {
            this.stellar2s = Arrays.stream(this.stellar2s).filter(s -> s.machine != machine).toArray(Stellar2Site[]::new);
        }

        if (this.quantum2s.length != 0 && Quantum2Site.ID.equals(machine.getDefinition().getId())) {
            this.quantum2s = Arrays.stream(this.quantum2s).filter(site -> site.machine != machine).toArray(Quantum2Site[]::new);
        }

        if (this.scaling2s.length != 0 && Scaling2Site.ID.equals(machine.getDefinition().getId())) {
            this.scaling2s = Arrays.stream(this.scaling2s).filter(site -> site.machine != machine).toArray(Scaling2Site[]::new);
        }

        if (this.copies.length != 0 && ElementCopySite.ID.equals(machine.getDefinition().getId())) {
            this.copies = Arrays.stream(this.copies).filter(s -> s.machine != machine).toArray(ElementCopySite[]::new);
        }

        if (this.rifts.length != 0 && RiftSite.ID.equals(machine.getDefinition().getId())) {
            this.rifts = Arrays.stream(this.rifts).filter(s -> s.machine != machine).toArray(RiftSite[]::new);
        }

        if (this.oreCenters.length != 0 && machine instanceof OreCenterMachine) {
            this.oreCenters = Arrays.stream(this.oreCenters).filter(s -> s.machine != machine).toArray(OreCenterShell[]::new);
        }

        this.dirty = this.dirty | this.controllers.remove(machine) != null;
        if (OrbitalMachineShell.spec(machine) != null) {
            this.orbital = Arrays.stream(this.orbital).filter(s -> s.machine != machine).toArray(OrbitalMachineShell[]::new);
        }

        if (this.factoryAttachments.length != 0 && isFactoryAttachment(machine)) {
            this.factoryAttachments = Arrays.stream(this.factoryAttachments).filter(s -> s != machine).toArray(WorkableMultiblockMachine[]::new);
        }

        if (MeridianShell.ID.equals(machine.getDefinition().getId())) {
            this.meridians = Arrays.stream(this.meridians).filter(s -> s.machine != machine).toArray(MeridianShell[]::new);
        }

        if (AstrographShell.ID.equals(machine.getDefinition().getId())) {
            this.charts = Arrays.stream(this.charts).filter(s -> s.machine != machine).toArray(AstrographShell[]::new);
        }

        if (HarmonyShell.ID.equals(machine.getDefinition().getId())) {
            this.eyes = Arrays.stream(this.eyes).filter(s -> s.machine != machine).toArray(HarmonyShell[]::new);
        }

        if (machine instanceof ThroneHooks.Access) {
            this.thrones = Arrays.stream(this.thrones).filter(s -> s.machine != machine).toArray(ThroneShell[]::new);
        }

        if (GateShell.ID.equals(machine.getDefinition().getId())) {
            this.gates = Arrays.stream(this.gates).filter(s -> s.machine != machine).toArray(GateShell[]::new);
        }

        if (machine instanceof WeatherAnchorMachine) {
            this.weatherAnchors = Arrays.stream(this.weatherAnchors).filter(s -> s.machine != machine).toArray(WeatherAnchorShell[]::new);
        }

        if (machine instanceof InfinitySingularityCompressorMachine) {
            for (ImpulseShell shell : this.presses) {
                if (shell.machine == machine) {
                    shell.remove(this.pressDirty);
                }
            }

            this.presses = Arrays.stream(this.presses).filter(s -> s.machine != machine).toArray(ImpulseShell[]::new);
        }

        if (machine instanceof CausalityTerminalMachine) {
            this.terminals = Arrays.stream(this.terminals).filter(s -> s.machine != machine).toArray(CausalityShell[]::new);
        }

        if (machine instanceof StellarVortexSpaceStationMachine) {
            this.stations = Arrays.stream(this.stations).filter(s -> s.machine != machine).toArray(StellarShell[]::new);
        }

        if (this.looms.length != 0 && CreateAggregation.ID.equals(machine.getDefinition().getId())) {
            this.looms = Arrays.stream(this.looms).filter(s -> s.machine != machine).toArray(AggregationShell[]::new);
        }
    }

    @SubscribeEvent
    public static void tickLevel(LevelTickEvent event) {
        if (event.phase == Phase.END) {
            for (RiftSite s : of(event.level).rifts) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END) {
            if (event.level.isClientSide) {
                of(event.level).dt3Views.prune(event.level.getGameTime());
                of(event.level).te1Views.prune(event.level.getGameTime());
            } else {
                for (Dt3Site site : of(event.level).dt3s) {
                    site.tick(event.level.getGameTime());
                }
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Te1Site d : of(event.level).te1s) {
                d.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END) {
            for (Macro3Site s : of(event.level).macro3s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Culture1Site s : of(event.level).culture1s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Bagua2Site s : of(event.level).bagua2s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (NeutronAna2Site s : of(event.level).neutronAna2s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Elevator22Site s : of(event.level).elevator22s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Mixer1Site s : of(event.level).mixer1s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Syphon1Site s : of(event.level).syphon1s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Aep1Site s : of(event.level).aep1s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Spc21Site s : of(event.level).spc21s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Mass1Site s : of(event.level).mass1s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END && !event.level.isClientSide) {
            for (Stellar2Site s : of(event.level).stellar2s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END) {
            for (Quantum2Site s : of(event.level).quantum2s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END) {
            for (Scaling2Site s : of(event.level).scaling2s) {
                s.tick(event.level.getGameTime());
            }
        }

        if (event.phase == Phase.END) {
            for (ElementCopySite s : of(event.level).copies) {
                s.tick(event.level.getGameTime());
            }
        }

        if (!event.level.isClientSide) {
            DraconicVolumes volumes = of(event.level);
            if (event.phase == Phase.START) {
                volumes.update();
            } else {
                long time = event.level.getGameTime();

                for (ImpulseShell shell : volumes.presses) {
                    shell.machine.updatePressClock(time);
                }

                for (AstrographShell shell : volumes.charts) {
                    shell.clock.sample(time);
                }

                for (MeridianShell shell : volumes.meridians) {
                    shell.clock.update(time);
                }

                for (GateShell shell : volumes.gates) {
                    shell.serverTick(time);
                }

                for (ThroneShell shell : volumes.thrones) {
                    shell.serverTick(time);
                }

                if (ShellBridge.ENABLED && event.level instanceof ServerLevel server) {
                    volumes.views.begin();
                    if (!volumes.controllers.isEmpty()) {
                        volumes.controllers.forEach((machine, entry) -> {
                            if (entry != null) {
                                volumes.views.collapse(machine, entry.placement(), entry.bounds());
                            }
                        });
                    }

                    volumes.views.finish(server, volumes);
                }
            }
        }
    }

    private void pruneDetachedOwners() {
        Iterator<MultiblockControllerMachine> owners = this.clientOwners.iterator();

        while (owners.hasNext()) {
            MultiblockControllerMachine machine = owners.next();
            BlockPos pos = machine.getPos();
            LevelChunk chunk = machine.getLevel().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            BlockEntity holder = machine.getHolder().self();
            if (chunk == null || holder.isRemoved() || chunk.getBlockEntities().get(pos) != holder) {
                owners.remove();
                this.removeShell(machine);
            }
        }
    }

    public long[] update() {
        if (!this.clientOwners.isEmpty()) {
            this.pruneDetachedOwners();
        }

        for (RiftSite r : this.rifts) {
            if (r.machine.getLevel().isClientSide) {
                r.tick(r.machine.getLevel().getGameTime());
            }
        }

        for (Macro3Site rx : this.macro3s) {
            if (rx.machine.getLevel().isClientSide) {
                rx.tick(rx.machine.getLevel().getGameTime());
            }
        }

        for (Quantum2Site rxx : this.quantum2s) {
            if (rxx.machine.getLevel().isClientSide) {
                rxx.tick(rxx.machine.getLevel().getGameTime());
            }
        }

        for (Scaling2Site rxxx : this.scaling2s) {
            if (rxxx.machine.getLevel().isClientSide) {
                rxxx.tick(rxxx.machine.getLevel().getGameTime());
            }
        }

        for (ElementCopySite rxxxx : this.copies) {
            if (rxxxx.machine.getLevel().isClientSide) {
                rxxxx.tick(rxxxx.machine.getLevel().getGameTime());
            }
        }

        for (ImpulseShell shell : this.presses) {
            shell.update(this.pressDirty);
        }

        long[] pressSections = this.pressDirty.isEmpty() ? null : this.pressDirty.toLongArray();
        this.pressDirty.clear();

        for (MeridianShell shell : this.meridians) {
            shell.update();
        }

        for (AstrographShell shell : this.charts) {
            shell.update();
        }

        for (OreCenterShell shell : this.oreCenters) {
            shell.update();
        }

        for (HarmonyShell shell : this.eyes) {
            shell.update();
        }

        for (GateShell shell : this.gates) {
            shell.update();
        }

        for (WeatherAnchorShell shell : this.weatherAnchors) {
            shell.update();
        }

        for (ThroneShell shell : this.thrones) {
            shell.update();
        }

        for (OrbitalMachineShell shell : this.orbital) {
            shell.update();
        }

        for (CausalityShell shell : this.terminals) {
            shell.update();
        }

        for (AggregationShell shell : this.looms) {
            shell.update();
        }

        for (StellarShell shell : this.stations) {
            shell.update();
        }

        this.controllers.replaceAll((machine, entryx) -> {
            if (machine.isFormed() && !machine.getHolder().self().isRemoved()) {
                DraconicVolumes.Facing facing = new DraconicVolumes.Facing(machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped());
                if (entryx != null && entryx.facing.equals(facing)) {
                    return entryx;
                } else {
                    this.dirty = true;
                    return entry(machine, facing);
                }
            } else {
                this.dirty |= entryx != null;
                return null;
            }
        });
        if (!this.dirty) {
            return pressSections;
        } else {
            this.dirty = false;
            DraconicVolumes.Snapshot old = this.snapshot;
            ArrayList<AABB> bounds = new ArrayList<>();
            DraconicVolumes.Entry first = null;

            for (DraconicVolumes.Entry entry : this.controllers.values()) {
                if (entry != null) {
                    if (first == null) {
                        first = entry;
                    }

                    bounds.add(entry.bounds);
                }
            }

            Long2ByteOpenHashMap solid = bounds.size() == 1 ? first.solid : new Long2ByteOpenHashMap();
            Long2ObjectOpenHashMap<Block> hidden = bounds.size() == 1 ? first.hidden : new Long2ObjectOpenHashMap<>();
            if (bounds.size() > 1) {
                for (DraconicVolumes.Entry entryx : this.controllers.values()) {
                    if (entryx != null) {
                        entryx.solid.long2ByteEntrySet().fastForEach(e -> solid.mergeByte(e.getLongKey(), e.getByteValue(), (a, b) -> (byte)(a | b)));
                        hidden.putAll(entryx.hidden);
                    }
                }
            }

            this.snapshot = solid.isEmpty() ? null : new DraconicVolumes.Snapshot(solid, hidden, bounds);
            LongOpenHashSet sections = pressSections == null ? new LongOpenHashSet() : new LongOpenHashSet(pressSections);
            if (old != null) {
                old.hidden.long2ObjectEntrySet().fastForEach(e -> {
                    if (hidden.get(e.getLongKey()) != e.getValue()) {
                        sections.add(section(e.getLongKey()));
                    }
                });
            }

            hidden.long2ObjectEntrySet().fastForEach(e -> {
                if (old == null || old.hidden.get(e.getLongKey()) != e.getValue()) {
                    sections.add(section(e.getLongKey()));
                }
            });
            return sections.toLongArray();
        }
    }

    public boolean intersects(AABB box) {
        for (Dt3Site d : this.dt3s) {
            if (d.intersects(box)) {
                return true;
            }
        }

        for (Te1Site dx : this.te1s) {
            if (dx.intersects(box)) {
                return true;
            }
        }

        for (ImpulseShell shell : this.presses) {
            if (shell.intersects(box)) {
                return true;
            }
        }

        for (MeridianShell shellx : this.meridians) {
            if (shellx.intersects(box)) {
                return true;
            }
        }

        for (AstrographShell shellxx : this.charts) {
            if (shellxx.intersects(box)) {
                return true;
            }
        }

        for (OreCenterShell shellxxx : this.oreCenters) {
            if (shellxxx.intersects(box)) {
                return true;
            }
        }

        for (HarmonyShell shellxxxx : this.eyes) {
            if (shellxxxx.intersects(box)) {
                return true;
            }
        }

        for (GateShell shellxxxxx : this.gates) {
            if (shellxxxxx.intersects(box)) {
                return true;
            }
        }

        for (WeatherAnchorShell shellxxxxxx : this.weatherAnchors) {
            if (shellxxxxxx.intersects(box)) {
                return true;
            }
        }

        for (ThroneShell shellxxxxxxx : this.thrones) {
            if (shellxxxxxxx.intersects(box)) {
                return true;
            }
        }

        for (OrbitalMachineShell shellxxxxxxxx : this.orbital) {
            if (shellxxxxxxxx.intersects(box)) {
                return true;
            }
        }

        for (CausalityShell shellxxxxxxxxx : this.terminals) {
            if (shellxxxxxxxxx.intersects(box)) {
                return true;
            }
        }

        for (StellarShell shellxxxxxxxxxx : this.stations) {
            if (shellxxxxxxxxxx.intersects(box)) {
                return true;
            }
        }

        for (AggregationShell shellxxxxxxxxxxx : this.looms) {
            if (shellxxxxxxxxxxx.formed && shellxxxxxxxxxxx.bounds.intersects(box)) {
                return true;
            }
        }

        DraconicVolumes.Snapshot index = this.snapshot;
        if (index == null) {
            return false;
        } else {
            for (AABB bounds : index.bounds) {
                if (bounds.intersects(box)) {
                    return true;
                }
            }

            return false;
        }
    }

    public boolean hidden(long pos, BlockState state) {
        DraconicVolumes.Snapshot index = this.snapshot;
        if (index != null && index.hidden.get(pos) == state.getBlock()) {
            return true;
        } else {
            for (ImpulseShell shell : this.presses) {
                if (shell.hidden(pos, state)) {
                    return true;
                }
            }

            return false;
        }
    }

    Vec3 captureCenter(BlockPos cell, Vec3 position) {
        Vec3 nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;

        for (Map.Entry<MultiblockControllerMachine, DraconicVolumes.Entry> controller : this.controllers.entrySet()) {
            MultiblockControllerMachine machine = controller.getKey();
            DraconicVolumes.Entry entry = controller.getValue();
            if (entry != null && machine.isFormed() && !machine.getHolder().self().isRemoved()) {
                Placement placement = entry.placement();
                Vec3 center = placement.center();
                double distance = center.distanceToSqr(position);
                if (distance < nearestDistance && DraconicVolumes.Model.GEOMETRY.cavity().contains(placement.localCell(cell))) {
                    nearest = center;
                    nearestDistance = distance;
                }
            }
        }

        return nearest;
    }

    public VoxelShape collision(BlockPos pos, BlockState state) {
        if (this.rifts.length != 0 && state.isAir()) {
            for (RiftSite s : this.rifts) {
                VoxelShape sh = s.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.te1s.length != 0 && state.isAir()) {
            for (Te1Site d : this.te1s) {
                VoxelShape v = d.collision(pos);
                if (v != null) {
                    return v;
                }
            }
        }

        if (this.dt3s.length != 0 && state.isAir()) {
            for (Dt3Site dx : this.dt3s) {
                VoxelShape v = dx.collision(pos);
                if (v != null) {
                    return v;
                }
            }
        }

        if (this.macro3s.length != 0 && state.isAir()) {
            for (Macro3Site sx : this.macro3s) {
                VoxelShape sh = sx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.culture1s.length != 0 && state.isAir()) {
            for (Culture1Site sxx : this.culture1s) {
                VoxelShape sh = sxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.bagua2s.length != 0 && state.isAir()) {
            for (Bagua2Site sxxx : this.bagua2s) {
                VoxelShape sh = sxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.neutronAna2s.length != 0 && state.isAir()) {
            for (NeutronAna2Site sxxxx : this.neutronAna2s) {
                VoxelShape sh = sxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.elevator22s.length != 0 && state.isAir()) {
            for (Elevator22Site sxxxxx : this.elevator22s) {
                VoxelShape sh = sxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.mixer1s.length != 0 && state.isAir()) {
            for (Mixer1Site sxxxxxx : this.mixer1s) {
                VoxelShape sh = sxxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.syphon1s.length != 0 && state.isAir()) {
            for (Syphon1Site sxxxxxxx : this.syphon1s) {
                VoxelShape sh = sxxxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.aep1s.length != 0 && state.isAir()) {
            for (Aep1Site sxxxxxxxx : this.aep1s) {
                VoxelShape sh = sxxxxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.spc21s.length != 0 && state.isAir()) {
            for (Spc21Site sxxxxxxxxx : this.spc21s) {
                VoxelShape sh = sxxxxxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.mass1s.length != 0 && state.isAir()) {
            for (Mass1Site sxxxxxxxxxx : this.mass1s) {
                VoxelShape sh = sxxxxxxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.stellar2s.length != 0 && state.isAir()) {
            for (Stellar2Site sxxxxxxxxxxx : this.stellar2s) {
                VoxelShape sh = sxxxxxxxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.quantum2s.length != 0 && state.isAir()) {
            for (Quantum2Site sxxxxxxxxxxxx : this.quantum2s) {
                VoxelShape sh = sxxxxxxxxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.scaling2s.length != 0 && state.isAir()) {
            for (Scaling2Site sxxxxxxxxxxxxx : this.scaling2s) {
                VoxelShape sh = sxxxxxxxxxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        if (this.copies.length != 0 && state.isAir()) {
            for (ElementCopySite sxxxxxxxxxxxxxx : this.copies) {
                VoxelShape sh = sxxxxxxxxxxxxxx.collision(pos);
                if (sh != null) {
                    return sh;
                }
            }
        }

        return this.shape(pos, state, true);
    }

    public VoxelShape outline(BlockPos pos, BlockState state) {
        return this.shape(pos, state, false);
    }

    private VoxelShape shape(BlockPos pos, BlockState state, boolean includeModelInAir) {
        DraconicVolumes.Snapshot index = this.snapshot;
        ImpulseShell[] activePresses = this.presses;
        if (index == null && activePresses.length == 0 && !includeModelInAir) {
            return null;
        } else {
            int pressMask = -1;

            for (ImpulseShell shell : activePresses) {
                int candidate = shell.shape(pos, state, includeModelInAir);
                if (candidate >= 0) {
                    pressMask = Math.max(0, pressMask) | candidate;
                }
            }

            if (pressMask >= 0 && !state.isAir()) {
                return DraconicVolumes.Masks.SHAPES[pressMask];
            } else {
                AggregationShell[] shells = this.looms;
                StellarShell[] sites = this.stations;
                CausalityShell[] ct = this.terminals;
                MeridianShell[] ore = this.meridians;
                WeatherAnchorShell[] weather = this.weatherAnchors;
                ThroneShell[] forges = this.thrones;
                OrbitalMachineShell[] orbitals = this.orbital;
                if (index == null
                    && shells.length == 0
                    && sites.length == 0
                    && ct.length == 0
                    && ore.length == 0
                    && this.charts.length == 0
                    && this.oreCenters.length == 0
                    && this.eyes.length == 0
                    && this.gates.length == 0
                    && weather.length == 0
                    && forges.length == 0
                    && orbitals.length == 0
                    && pressMask < 0) {
                    return null;
                } else {
                    long key = index == null ? 0L : pos.asLong();
                    if (index != null && index.hidden.get(key) == state.getBlock()) {
                        return DraconicVolumes.Masks.SHAPES[Byte.toUnsignedInt(index.solid.get(key))];
                    } else if (includeModelInAir && state.isAir()) {
                        int mask = index == null ? 0 : Byte.toUnsignedInt(index.solid.get(key));
                        mask |= Math.max(0, pressMask);
                        mask = mergeMasks(mask, pos, shells, AggregationShell::mask);
                        mask = mergeMasks(mask, pos, sites, StellarShell::mask);
                        mask = mergeMasks(mask, pos, ct, CausalityShell::mask);
                        mask = mergeMasks(mask, pos, ore, MeridianShell::mask);
                        mask = mergeMasks(mask, pos, this.charts, AstrographShell::mask);
                        mask = mergeMasks(mask, pos, this.oreCenters, OreCenterShell::mask);
                        mask = mergeMasks(mask, pos, this.eyes, HarmonyShell::mask);
                        mask = mergeMasks(mask, pos, this.gates, GateShell::mask);
                        mask = mergeMasks(mask, pos, weather, WeatherAnchorShell::mask);
                        mask = mergeMasks(mask, pos, forges, ThroneShell::mask);
                        mask = mergeMasks(mask, pos, orbitals, OrbitalMachineShell::mask);
                        return mask == 0 ? null : DraconicVolumes.Masks.SHAPES[mask];
                    } else {
                        return null;
                    }
                }
            }
        }
    }

    private static <T> int mergeMasks(int mask, BlockPos pos, T[] shells, ToIntBiFunction<T, BlockPos> sample) {
        for (int i = 0; i < shells.length && mask != 255; i++) {
            mask |= sample.applyAsInt(shells[i], pos);
        }

        return mask;
    }

    private static DraconicVolumes.Entry entry(MultiblockControllerMachine machine, DraconicVolumes.Facing facing) {
        Placement p = Placement.of(machine, facing.front, facing.up, facing.flipped);
        Long2ByteOpenHashMap solid = new Long2ByteOpenHashMap(DraconicVoxelModel.CELLS.size());
        Long2ObjectOpenHashMap<Block> hidden = new Long2ObjectOpenHashMap<>(DraconicVolumes.Model.GEOMETRY.hidden().size());
        int[] bitMap = new int[8];

        for (int b = 0; b < 8; b++) {
            int x = (b & 1) * 2 - 1;
            int y = (b >> 1 & 1) * 2 - 1;
            int z = (b >> 2) * 2 - 1;
            int a = p.x().getX() * x + p.y().getX() * y + p.z().getX() * z;
            int c = p.x().getY() * x + p.y().getY() * y + p.z().getY() * z;
            int d = p.x().getZ() * x + p.y().getZ() * y + p.z().getZ() * z;
            bitMap[b] = 1 << ((a + 1) / 2 | c + 1 | (d + 1) * 2);
        }

        DraconicVoxelModel.CELLS.long2ByteEntrySet().fastForEach(e -> {
            long key = e.getLongKey();
            int mask = Byte.toUnsignedInt(e.getByteValue());
            int rotated = 0;

            for (int i = 0; i < 8; i++) {
                if ((mask & 1 << i) != 0) {
                    rotated |= bitMap[i];
                }
            }

            solid.put(p.pos(BlockPos.getX(key), BlockPos.getY(key), BlockPos.getZ(key)), (byte)rotated);
        });

        for (DraconicVolumes.SourceCell cell : DraconicVolumes.Model.GEOMETRY.hidden()) {
            hidden.put(p.pos(cell.x, cell.y, cell.z), cell.block);
        }

        double size = 122.0;
        return new DraconicVolumes.Entry(facing, p, solid, hidden, AABB.ofSize(p.center(), size, size, size));
    }

    private static long section(long pos) {
        return SectionPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getY(pos) >> 4, BlockPos.getZ(pos) >> 4);
    }

    private static DraconicVolumes.Geometry geometry() {
        ArrayList<DraconicVolumes.SourceCell> source = new ArrayList<>();
        LongOpenHashSet cavity = new LongOpenHashSet();
        Block dragon = block("gtlcore:dragon_strength_tritanium_casing");
        Block hyper = block("gtlcore:hyper_mechanical_casing");
        Block lamp = block("gtceu:red_lamp");

        try {
            int[] aisle = new int[]{0};
            StructureData.read(StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/draconic_collapse_core.pattern.gz"))
                .forEachAisle(rows -> {
                    int z = 33 - aisle[0]++;

                    for (int y = 0; y < rows.length; y++) {
                        for (int x = 0; x < rows[y].length(); x++) {
                            char symbol = rows[y].charAt(x);
                            int localX = 33 - x;
                            int localY = y - 40;
                            long cell = BlockPos.asLong(localX, localY, z);
                            if (symbol == 'V') {
                                cavity.add(cell);
                            } else if (symbol == 'E') {
                                source.add(new DraconicVolumes.SourceCell(localX, localY, z, lamp));
                            } else if ((symbol == 'A' || symbol == 'B') && !DraconicModel.nativeJoint(localX, localY, z)) {
                                source.add(new DraconicVolumes.SourceCell(localX, localY, z, symbol == 'A' ? dragon : hyper));
                            }
                        }
                    }
                });
        } catch (IOException var6) {
            throw new UncheckedIOException(var6);
        }

        return new DraconicVolumes.Geometry(List.copyOf(source), cavity);
    }

    private static Block block(String id) {
        return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
    }

    private static VoxelShape[] shapes() {
        VoxelShape[] shapes = new VoxelShape[256];
        shapes[0] = Shapes.empty();

        for (int mask = 1; mask < 256; mask++) {
            int bit = Integer.numberOfTrailingZeros(mask);
            double x = (bit & 1) * 0.5;
            double y = (bit >> 1 & 1) * 0.5;
            double z = (bit >> 2) * 0.5;
            shapes[mask] = Shapes.join(shapes[mask & mask - 1], Shapes.box(x, y, z, x + 0.5, y + 0.5, z + 0.5), BooleanOp.OR);
        }

        return shapes;
    }

    public interface Access {
        DraconicVolumes enhancedcore$draconicVolumes();
    }

    private record Entry(DraconicVolumes.Facing facing, Placement placement, Long2ByteOpenHashMap solid, Long2ObjectOpenHashMap<Block> hidden, AABB bounds) {
    }

    private record Facing(Direction front, Direction up, boolean flipped) {
    }

    private record Geometry(List<DraconicVolumes.SourceCell> hidden, LongOpenHashSet cavity) {
    }

    private static final class Masks {
        static final VoxelShape[] SHAPES = DraconicVolumes.shapes();
    }

    private static final class Model {
        static final DraconicVolumes.Geometry GEOMETRY = DraconicVolumes.geometry();
    }

    private record Snapshot(Long2ByteOpenHashMap solid, Long2ObjectOpenHashMap<Block> hidden, List<AABB> bounds) {
    }

    private record SourceCell(int x, int y, int z, Block block) {
    }
}
