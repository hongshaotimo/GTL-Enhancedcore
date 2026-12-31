package com.gtl.enhancedcore.common.registration;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.client.renderer.machine.OverlayTieredMachineRenderer;
import com.gregtechceu.gtceu.client.renderer.machine.OverlayTieredActiveMachineRenderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.hatch.MEDrivePartMachine;
import com.gtl.enhancedcore.common.machine.hatch.NeutronArrayHatchMachine;
import com.gtl.enhancedcore.common.machine.hatch.QuantumDataAccessHatchMachine;
import com.gtl.enhancedcore.common.machine.hatch.CircuitEncoderHatchMachine;
import com.gtl.enhancedcore.common.machine.hatch.CreativeComputationReceiverHatchMachine;
import com.gtl.enhancedcore.common.util.MachineTooltips;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatchMachine;
import java.util.Locale;
import java.util.Map;

/** Machine builders, invoked only during the GTCEu registration event. */
public final class PartMachineRegistration {
    private PartMachineRegistration() {}

    public static MachineDefinition[] registerThreadHatches() {
        var definitions = new MachineDefinition[GTValues.TIER_COUNT];
        for (int i = GTValues.EV; i <= GTValues.MAX; i++) {
            final int tier = i;
            String id = GTValues.VN[tier].toLowerCase(Locale.ROOT) + "_thread_hatch";
            definitions[tier] = GTLEnhancedcore.REGISTRATE
                    .machine(id, MachineDefinition::createDefinition, holder -> new ThreadHatchMachine(holder, tier),
                            MetaMachineBlock::new, (block, properties) -> new ThreadHatchMachine.ThreadItem(block, properties, tier),
                            MetaMachineBlockEntity::createBlockEntity)
                    .langValue(GTValues.VN[tier] + " Thread Hatch")
                    .rotationState(RotationState.ALL).tier(tier)
                    .abilities(ThreadHatchMachine.THREAD_HATCH)
                    .renderer(() -> new OverlayTieredActiveMachineRenderer(tier,
                            GTLEnhancedcore.id("block/machine/part/thread_hatch"),
                            GTLEnhancedcore.id("block/machine/part/thread_hatch_active")))
                    .tooltipBuilder(MachineTooltips.create("thread_hatch", Map.of(
                            "tooltip.gtl_enhancedcore.thread_hatch.intro", new Object[]{ThreadHatchMachine.bonus(tier)})))
                    .register();
        }
        return definitions;
    }

    public static MachineDefinition registerNeutronArrayHatch() {
        var tooltips = MachineTooltips.create("neutron_array_hatch");
        return GTLEnhancedcore.REGISTRATE
                .machine("neutron_array_hatch", MachineDefinition::createDefinition, NeutronArrayHatchMachine::new,
                        MetaMachineBlock::new, NeutronArrayHatchMachine.ArrayItem::new, MetaMachineBlockEntity::createBlockEntity)
                .langValue("中子阵列仓")
                .rotationState(RotationState.ALL)
                .tier(GTValues.ZPM)
                .renderer(() -> new OverlayTieredMachineRenderer(GTValues.ZPM,
                        GTLEnhancedcore.id("block/machine/part/neutron_array_hatch")))
                .tooltipBuilder((stack, lines) -> {
                    lines.add(NeutronArrayHatchMachine.stackInfo(stack));
                    tooltips.accept(stack, lines);
                })
                .register();
    }

    public static MachineDefinition registerCircuitEncoderHatch() {
        return GTLEnhancedcore.REGISTRATE
                .machine("circuit_encoder_hatch", CircuitEncoderHatchMachine::new)
                .langValue("电路编码仓")
                .rotationState(RotationState.ALL)
                .tier(0)
                .abilities(PartAbility.IMPORT_ITEMS)
                .renderer(() -> new OverlayTieredActiveMachineRenderer(0,
                        GTLEnhancedcore.id("block/machine/part/circuit_encoder_hatch"),
                        GTLEnhancedcore.id("block/machine/part/circuit_encoder_hatch_active")))
                .tooltipBuilder(MachineTooltips.create("circuit_encoder_hatch"))
                .register();
    }

    public static MachineDefinition registerAdaptiveMaintenanceHatch() {
        return GTLEnhancedcore.REGISTRATE
                .machine("adaptive_maintenance_hatch", com.gtl.enhancedcore.common.machine.hatch.AdaptiveMaintenanceHatchMachine::new)
                .langValue("自适应维护仓")
                .rotationState(RotationState.ALL)
                .tier(GTValues.MAX)
                .abilities(PartAbility.MAINTENANCE)
                .renderer(() -> new OverlayTieredMachineRenderer(GTValues.MAX,
                        GTLEnhancedcore.id("block/machine/part/adaptive_maintenance_hatch")))
                .tooltipBuilder(MachineTooltips.create("adaptive_maintenance_hatch"))
                .register();
    }

    public static MachineDefinition registerMEDrive() {
        return GTLEnhancedcore.REGISTRATE
                .machine("me_drive", holder -> new MEDrivePartMachine(holder))
                .langValue("ME元件集成仓")
                .rotationState(RotationState.ALL)
                .tier(GTValues.MAX)
                .renderer(() -> new OverlayTieredMachineRenderer(GTValues.MAX, GTLEnhancedcore.id("block/machine/part/me_drive")))
                .tooltipBuilder(MachineTooltips.create("me_drive"))
                .register();
    }

    public static MachineDefinition registerClaimReplacementTerminal() {
        return GTLEnhancedcore.REGISTRATE
                .machine("claim_replacement_terminal", com.gtl.enhancedcore.common.machine.ClaimReplacementTerminalMachine::new)
                .langValue("领地置换终端")
                .rotationState(RotationState.ALL)
                .tier(GTValues.MAX)
                .renderer(() -> new com.gregtechceu.gtceu.client.renderer.machine.OverlayTieredMachineRenderer(GTValues.MAX, GTLEnhancedcore.id("block/machine/claim_replacement_terminal")))
                .tooltipBuilder(MachineTooltips.create("claim_replacement"))
                .register();
    }

    public static MachineDefinition registerQuantumDataAccessHatch() {
        return GTLEnhancedcore.REGISTRATE
                .machine("quantum_data_access_hatch",
                        holder -> new QuantumDataAccessHatchMachine(holder, GTValues.MAX, false))
                .langValue("Quantum Data Access Hatch")
                .rotationState(RotationState.ALL)
                .tier(GTValues.MAX)
                .abilities(PartAbility.DATA_ACCESS)
                .renderer(() -> new com.gregtechceu.gtceu.client.renderer.machine.OverlayTieredMachineRenderer(GTValues.MAX, GTLEnhancedcore.id("block/machine/part/quantum_data_access_hatch")))
                .tooltipBuilder(MachineTooltips.create("quantum_data_access_hatch", Map.of(
                        "tooltip.gtl_enhancedcore.quantum_data_access_hatch.1", new Object[]{810})))
                .register();
    }

    public static MachineDefinition registerCreativeComputationReceiverHatch() {
        return GTLEnhancedcore.REGISTRATE
                .machine("creative_computation_receiver_hatch", CreativeComputationReceiverHatchMachine::new)
                .langValue("创造算力数据靶仓")
                .rotationState(RotationState.ALL)
                .tier(GTValues.MAX)
                .abilities(PartAbility.COMPUTATION_DATA_RECEPTION)
                .renderer(() -> new OverlayTieredMachineRenderer(GTValues.MAX,
                        GTCEu.id("block/machine/part/computation_data_hatch")))
                .tooltipBuilder(MachineTooltips.create("creative_computation_receiver_hatch"))
                .register();
    }
}
