package com.gtl.enhancedcore.common.gui;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.IFancyUIMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.gui.widget.DraggableScrollableWidgetGroup;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import net.minecraft.world.entity.player.Player;

/** Only opted-in local controllers using GT's stock 190 x 125 information page. */
public final class TitledMultiblockUIWidget extends TitledMachineUIWidget {
    private TitledMultiblockUIWidget(IFancyUIMachine machine) {
        super(machine, 198, 208);
    }

    public static ModularUI create(IFancyUIMachine machine, Player player) {
        return new ModularUI(198, 208, machine, player).widget(new TitledMultiblockUIWidget(machine));
    }

    @Override
    protected boolean supports(Widget body) {
        if (getSizeWidth() != 198 || getSizeHeight() != 219
                || !(getMainPage() instanceof IFancyUIMachine owner)
                || !owns(owner.self().getDefinition())) return false;

        // Excludes custom pages, IV's extra action rows and other modifications to the stock body.
        return body.getClass() == WidgetGroup.class && body.getSizeWidth() == 190 && body.getSizeHeight() == 125
                && body instanceof WidgetGroup group && group.widgets.size() == 1
                && group.widgets.getFirst() instanceof DraggableScrollableWidgetGroup viewport
                && viewport.getSelfPositionX() == 4 && viewport.getSelfPositionY() == 4
                && viewport.getSizeWidth() == 182 && viewport.getSizeHeight() == 117
                && viewport.widgets.size() == 2 && viewport.widgets.getFirst() instanceof LabelWidget
                && viewport.widgets.getLast() instanceof ComponentPanelWidget;
    }

    // Late identity checks avoid reading incomplete registries at class initialization.
    private static boolean owns(MachineDefinition definition) {
        return definition != null && (definition == GTLEnhancedcoreMachines.getProcessingPlus()
                || definition == GTLEnhancedcoreMachines.getAssemblingPlus()
                || definition == GTLEnhancedcoreMachines.getSeparatingPlus()
                || definition == GTLEnhancedcoreMachines.getMixingPlus()
                || definition == GTLEnhancedcoreMachines.getPlasmaMachineTool()
                || definition == GTLEnhancedcoreMachines.getHadronRefinery()
                || definition == GTLEnhancedcoreMachines.getQuantumMassArray()
                || definition == GTLEnhancedcoreMachines.getFusionAssembler()
                || definition == GTLEnhancedcoreMachines.getHydrothermalLeachingComplex()
                || definition == GTLEnhancedcoreMachines.getIntegratedUniversalFactory()
                || definition == GTLEnhancedcoreMachines.getBasicOrePlant()
                || definition == GTLEnhancedcoreMachines.getCausalityTerminal()
                || definition == GTLEnhancedcoreMachines.getDragonFieldProliferationCore()
                || definition == GTLEnhancedcoreMachines.getExtremeReactor()
                || definition == GTLEnhancedcoreMachines.getHighFluxBreederReactor()
                || definition == GTLEnhancedcoreMachines.getSteamPlatform()
                || definition == GTLEnhancedcoreMachines.getInfinitySingularityCompressor()
                || definition == GTLEnhancedcoreMachines.getLargeFurnace()
                || definition == GTLEnhancedcoreMachines.getNeutronControlFactory()
                || definition == GTLEnhancedcoreMachines.getStarCoreStripper()
                || definition == GTLEnhancedcoreMachines.getStellarConfinementFusionReactor()
                || definition == GTLEnhancedcoreMachines.getStellarVortexStation()
                || definition == GTLEnhancedcoreMachines.getWeatherAnchor());
    }
}
