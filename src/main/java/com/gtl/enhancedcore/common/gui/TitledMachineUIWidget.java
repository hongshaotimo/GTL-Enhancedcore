package com.gtl.enhancedcore.common.gui;

import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.gregtechceu.gtceu.api.gui.fancy.IFancyUIProvider;
import com.gregtechceu.gtceu.api.machine.feature.IFancyUIMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import net.minecraft.world.entity.player.Player;

/**
 * Opt-in shell for our own GT pages. Never moves an individual slot, intercepts input,
 * or patches GT/JEI classes. The server still builds exactly the same widget tree.
 */
public class TitledMachineUIWidget extends FancyMachineUIWidget {
    private static final int TITLE = 16;
    private Widget panel;
    private int nativeHeight;
    private boolean fitting;

    protected TitledMachineUIWidget(IFancyUIMachine machine, int width, int height) {
        super(machine, width, height);
    }

    public static ModularUI create(IFancyUIMachine machine, Player player) {
        return new ModularUI(176, 166, machine, player).widget(new TitledMachineUIWidget(machine, 176, 166));
    }

    /** Only unused bottom padding can shrink, never the label, controls or inventory. */
    public static final class Content extends WidgetGroup {
        private final int nativeHeight, minimumHeight;

        public Content(int width, int height, int minimumHeight) {
            super(0, 0, width, height);
            this.nativeHeight = height;
            this.minimumHeight = minimumHeight;
        }

        @Override
        protected void onChildSizeUpdate(Widget child) {
            super.onChildSizeUpdate(child);
            // The charger's text can grow after the initial server data, not only on resize.
            if (getParent() != null && getParent().getParent() instanceof TitledMachineUIWidget shell
                    && shell.panel == this) shell.fit();
        }
    }

    protected boolean supports(Widget body) {
        if (!(getMainPage() instanceof IFancyUIMachine owner)) return false;
        var definition = owner.self().getDefinition();
        if (body instanceof PagedInventoryWidget) return definition == GTLEnhancedcoreMachines.getMEDrive();
        if (!(body instanceof Content content)) return false;
        if (definition == GTLEnhancedcoreMachines.getCircuitEncoderHatch())
            return content.getSizeWidth() == 184 && content.nativeHeight == 132;
        for (var charger : GTLEnhancedcoreMachines.getWirelessChargers()) {
            if (definition == charger) return content.getSizeWidth() == 176 && content.nativeHeight == 136;
        }
        return false;
    }

    @Override
    protected final void setupFancyUI(IFancyUIProvider page, boolean showInventory) {
        if (!isRemote()) {
            super.setupFancyUI(page, showInventory);
            return;
        }
        fitting = true;
        try {
            // GT rebuilds the page first, then installs the tabs and resets their positions.
            // setSize may call onScreenSizeUpdate in the middle of this operation.
            if (panel != null) setSelfPositionY(0);
            panel = null;
            super.setupFancyUI(page, showInventory);
            if (page == getMainPage() && page == getCurrentPage() && page == getCurrentHomePage()
                    && getGui() != null && getGui().holder == page
                    && page instanceof IFancyUIMachine owner && owner.self().getDefinition().getEditableUI() == null
                    && getPlayerInventory() != null && getPlayerInventory().isVisible()
                    && getPlayerInventory().getSizeHeight() == 86 && getBorder() == 4
                    && getTitleBar().getSelfPositionY() == -TITLE && getTitleBar().getSizeHeight() == TITLE
                    && getPageContainer().widgets.size() == 1) {
                Widget body = getPageContainer().widgets.getFirst();
                if (supports(body)) {
                    panel = body;
                    nativeHeight = getSizeHeight();
                }
            }
        } finally {
            fitting = false;
        }
        fit();
    }

    @Override
    public final void onScreenSizeUpdate(int width, int height) {
        super.onScreenSizeUpdate(width, height);
        fit();
    }

    private void fit() {
        if (fitting || panel == null || getGui() == null || panel.getParent() != getPageContainer()) return;
        int width = getGui().getScreenWidth(), height = getGui().getScreenHeight();
        if (width <= 0 || height <= 0) return;
        fitting = true;
        try {
            // PagedInventoryWidget already sizes its root and slot viewport. Leave both alone.
            if (!(panel instanceof PagedInventoryWidget)) {
                int spare = height - nativeHeight;
                int shrink = Math.max(0, TITLE - spare);
                boolean pad = width >= 320 && height >= 240 && spare < TITLE * 2;
                if (panel instanceof Content content) {
                    int bottom = content.minimumHeight;
                    for (Widget child : content.widgets) {
                        if (child.isVisible()) bottom = Math.max(bottom, child.getSelfPositionY() + child.getSizeHeight());
                    }
                    pad &= content.nativeHeight - shrink >= bottom;
                    int bodyHeight = content.nativeHeight - (pad ? shrink : 0);
                    if (content.getSizeHeight() != bodyHeight) {
                        int pageHeight = bodyHeight + 2 * getBorder();
                        content.setSizeHeight(bodyHeight);
                        getPageContainer().setSizeHeight(pageHeight);
                        getSideTabsWidget().setSizeHeight(pageHeight);
                        getPlayerInventory().setSelfPositionY(pageHeight);
                        setSizeHeight(pageHeight + getPlayerInventory().getSizeHeight());
                    }
                } else {
                    pad &= shrink == 0;
                }
                int offset = pad ? TITLE : 0;
                setSelfPositionY(offset);
                // ModularUI re-initializes the screen and recomputes each native Slot.x/y.
                getGui().setSize(getSizeWidth(), getSizeHeight() + offset);
            }
            fitConfigurator(width, height);
        } finally {
            fitting = false;
        }
    }

    private void fitConfigurator(int width, int height) {
        var config = getConfiguratorPanel();
        int size = config.getSizeHeight();
        if (size <= 0 || config.getSelfPositionX() != -26 || config.getTabSize() != 24
                || size != config.getTabs().size() * 26 - 2) return;
        int targetY = getSizeHeight() - size - 4;
        // At 320x240 JEI history is [28,48) x [214,234); keep one pixel between hit boxes.
        if (width >= 320 && height >= 240 && config.getPositionX() < 49) {
            int safeY = height - 27 - getPositionY() - size;
            var side = getSideTabsWidget();
            int navigationEnd = side.getSelfPositionY() + 8 + 24 * (side.getSubTabs().size() + 1);
            if (safeY >= navigationEnd + 2) targetY = Math.min(targetY, safeY);
        }
        // Keep GT's original per-tab drag offsets; only move the parent's real anchor.
        config.setSelfPositionY(targetY);
    }
}
