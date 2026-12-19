package com.gtl.enhancedcore.common.gui;

import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.lowdragmc.lowdraglib.core.mixins.accessor.SlotAccessor;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.GuiTextureGroup;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.SlotWidget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.side.item.IItemTransfer;
import java.util.function.Supplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Page and scroll state belong to one open UI, never to the underlying machine. */
public final class PagedInventoryWidget extends WidgetGroup {
    private static final int SLOT = 18;
    private static final int NORMAL_PADDING = 36;
    private static final int SHORT_PADDING = 24;
    private final IItemTransfer inventory;
    private final int columns, rows, slotsPerPage, pageCount;
    private final WidgetGroup slots, rowControls;
    private final LabelWidget heading, pageLabel;
    private final ButtonWidget previous, next;
    private int page, topRow, visibleRows;

    public PagedInventoryWidget(IItemTransfer inventory, int columns, int rows, Supplier<String> title) {
        super(0, 0, columns * SLOT + 14, rows * SLOT + NORMAL_PADDING);
        this.inventory = inventory;
        this.columns = columns;
        this.rows = visibleRows = rows;
        this.slotsPerPage = columns * rows;
        this.pageCount = Math.max(1, (inventory.getSlots() + slotsPerPage - 1) / slotsPerPage);
        addWidget(heading = new LabelWidget(4, 2, title));
        addWidget(slots = new WidgetGroup(4, 12, columns * SLOT, rows * SLOT));
        int navY = rows * SLOT + 16;
        addWidget(previous = button(4, navY, 30, "<", () -> showPage(page - 1)));
        addWidget(pageLabel = new LabelWidget(40, navY + 2, () -> (page + 1) + " / " + pageCount));
        addWidget(next = button(columns * SLOT - 20, navY, 30, ">", () -> showPage(page + 1)));

        // Append on both sides. Only the original page buttons send actions.
        rowControls = new WidgetGroup(80, navY, 60, 12).setClientSideWidget();
        rowControls.addWidget(button(0, 0, 12, "↑", () -> scroll(-1)));
        rowControls.addWidget(new LabelWidget(15, 2, () -> (topRow + 1) + "-" + (topRow + visibleRows) + "/" + rows));
        rowControls.addWidget(button(48, 0, 12, "↓", () -> scroll(1)));
        addWidget(rowControls.setVisible(false));
        showPage(0);
    }

    private static ButtonWidget button(int x, int y, int width, String label, Runnable action) {
        return new ButtonWidget(x, y, width, 12,
                new GuiTextureGroup(GuiTextures.BUTTON, new TextTexture(label)), click -> action.run());
    }

    @Override
    public void initWidget() {
        super.initWidget();
        // Fancy can add this page after a tab switch, after the screen-size notification.
        if (gui != null) fitHeight(gui.getScreenHeight());
    }

    @Override
    public void onScreenSizeUpdate(int width, int height) {
        super.onScreenSizeUpdate(width, height);
        fitHeight(height);
    }

    private void fitHeight(int height) {
        if (height <= 0 || gui == null || !isRemote() || getParent() == null
                || !(getParent().getParent() instanceof FancyMachineUIWidget fancy)
                || getParent() != fancy.getPageContainer() || fancy.getPlayerInventory() == null) return;

        // The native title tab sits *above* the centered shell. Reserve its height on both sides.
        int margin = Math.max(0, -fancy.getTitleBar().getSelfPositionY());
        int playerHeight = fancy.getPlayerInventory().getSizeHeight();
        int available = height - 2 * (margin + fancy.getBorder()) - playerHeight;
        int count = Math.max(1, Math.min(rows, (available - SHORT_PADDING) / SLOT));
        boolean compact = count * SLOT + NORMAL_PADDING > available;
        int contentHeight = count * SLOT + (compact ? SHORT_PADDING : NORMAL_PADDING);
        if (getSizeHeight() == contentHeight) return;

        visibleRows = count;
        topRow = Math.min(topRow, rows - count);
        setSizeHeight(contentHeight);
        heading.setSelfPositionY(compact ? 0 : 2);
        slots.setSelfPositionY(compact ? 10 : 12);
        slots.setSizeHeight(count * SLOT);
        int navY = count * SLOT + (compact ? 12 : 16);
        previous.setSelfPositionY(navY);
        next.setSelfPositionY(navY);
        pageLabel.setSelfPositionY(navY + 2);
        rowControls.setSelfPositionY(navY);
        rowControls.setVisible(count < rows);
        positionRows();

        // Match Fancy's setupFancyUI anchors; resize the real container, not a render transform.
        int panelHeight = contentHeight + 2 * fancy.getBorder();
        int shellHeight = panelHeight + playerHeight;
        fancy.getPageContainer().setSizeHeight(panelHeight);
        fancy.getSideTabsWidget().setSizeHeight(panelHeight);
        fancy.getPlayerInventory().setSelfPositionY(panelHeight);
        var config = fancy.getConfiguratorPanel();
        config.setSelfPositionY(shellHeight - config.getSizeHeight() - 4);
        fancy.setSizeHeight(shellHeight);
        gui.setSize(fancy.getSizeWidth(), shellHeight); // Re-enters onScreenSizeUpdate once.
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (visibleRows < rows && Client.dragging(gui) && (previous.isMouseOverElement(x, y)
                || next.isMouseOverElement(x, y) || rowControls.isMouseOverElement(x, y))) return true;
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseWheelMove(double x, double y, double delta) {
        if (visibleRows == rows || delta == 0 || !slots.isMouseOverElement(x, y))
            return super.mouseWheelMove(x, y, delta);
        scroll(delta > 0 ? -1 : 1);
        return true;
    }

    private void scroll(int step) {
        int target = Math.max(0, Math.min(rows - visibleRows, topRow + step));
        if (target == topRow || Client.dragging(gui)) return;
        topRow = target;
        positionRows();
    }

    private void showPage(int requested) {
        if (requested < 0 || requested >= pageCount) return;
        page = requested;
        topRow = 0;
        slots.clearAllWidgets();
        int first = page * slotsPerPage;
        for (int i = first; i < Math.min(first + slotsPerPage, inventory.getSlots()); i++) {
            int offset = i - first;
            slots.addWidget(new PageSlot(inventory, i, offset % columns * SLOT, offset / columns * SLOT));
        }
        if (visibleRows < rows) positionRows();
    }

    private void positionRows() {
        if (gui != null && gui.getScreenHeight() > 0 && isRemote()) Client.resetPointer(gui);
        for (int i = 0; i < slots.widgets.size(); i++) {
            ((PageSlot) slots.widgets.get(i)).place(i / columns - topRow, visibleRows);
        }
    }

    // Hidden slots must fail both widget and native hit tests. LDLib also uses visibility
    // for shift-merge / collect-all, which must keep the server's full-page eligibility.
    private static final class PageSlot extends SlotWidget {
        private boolean parked;

        PageSlot(IItemTransfer inventory, int index, int x, int y) {
            super(inventory, index, x, y, true, true);
            setBackgroundTexture(GuiTextures.SLOT);
        }

        void place(int row, int count) {
            boolean wasParked = parked;
            parked = row < 0 || row >= count;
            setVisible(!parked);
            int y = parked ? 0 : row * SLOT;
            if (getSelfPositionY() != y) setSelfPositionY(y);
            else if (wasParked != parked) onPositionUpdate(); // First row stays at local y=0.
        }

        @Override protected void onPositionUpdate() {
            super.onPositionUpdate();
            // Keep the widget inside the grid for JEI, but physically park the native
            // slot above the screen, even when LDLib recomputes its parent position.
            if (parked && gui != null) ((SlotAccessor) getHandler()).setY(-gui.getScreenHeight() - SLOT);
        }

        @Override public boolean isMouseOverElement(double x, double y) {
            return !parked && super.isMouseOverElement(x, y);
        }
        @Override public boolean canMergeSlot(ItemStack stack) {
            return parked ? isActive() : super.canMergeSlot(stack);
        }
        @Override public boolean canPutStack(ItemStack stack) {
            return parked ? isActive() && canPutItems : super.canPutStack(stack);
        }
        @Override public boolean canTakeStack(Player player) {
            return parked ? isActive() && canTakeItems : super.canTakeStack(player);
        }
    }

    private static final class Client {
        static boolean dragging(ModularUI ui) {
            var screen = ui.getModularUIGui();
            return screen != null && (screen.getQuickCrafting() || screen.getDraggingElement() != null);
        }

        static void resetPointer(ModularUI ui) {
            var screen = ui.getModularUIGui();
            if (screen == null) return;
            screen.setHoveredSlot(null);
            if (screen.getQuickCrafting()) screen.getQuickCraftSlots().clear();
        }
    }
}
