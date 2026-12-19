package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.common.gui.PagedInventoryWidget;
import com.gtl.enhancedcore.common.gui.SuperBufferNameWidget;
import com.gtl.enhancedcore.common.gui.TitledMachineUIWidget;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIGuiContainer;
import com.lowdragmc.lowdraglib.gui.modular.WidgetUIAccess;
import com.lowdragmc.lowdraglib.gui.widget.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Real registered hatch UI trees in disposable dummy levels; never loads a player save. */
public final class ChamberStyleChecks {
    private ChamberStyleChecks() {}
    public static List<GuiStyleClientChecks.Scene> scenes() {
        return List.of(
                scene("chamber-quantum-first", "gtl_enhancedcore:quantum_data_access_hatch", 0),
                scene("chamber-quantum-last", "gtl_enhancedcore:quantum_data_access_hatch", 9),
                scene("chamber-me-drive", "gtl_enhancedcore:me_drive", 0),
                scene("chamber-circuit", "gtl_enhancedcore:circuit_encoder_hatch", 0),
                scene("chamber-super-buffer", "gtladditions:me_super_pattern_buffer", 0),
                scene("chamber-super-buffer-edit", "gtladditions:me_super_pattern_buffer", -1),
                scene("chamber-ordinary-buffer", "gtceu:me_final_pattern_buffer", 0));
    }
    private static GuiStyleClientChecks.Scene scene(String name, String id, int page) {
        return new GuiStyleClientChecks.Scene(name, () -> open(id, page), screen -> ((HatchScreen)screen).verify());
    }
    private static Screen open(String id, int page) throws Exception {
        return build(id, page, true);
    }
    private static HatchScreen build(String id, int page, boolean client) throws Exception {
        var base = StellarIvGuiChecks.fixture("gtceu:suprachronal_assembly_line", client, false, false);
        var holders = new ArrayList<>(base.holders());
        var definition = Objects.requireNonNull(GTRegistries.MACHINES.get(new ResourceLocation(id)), id);
        var position = new BlockPos(70, 80, 0);
        var holder = (MetaMachineBlockEntity)definition.getBlockEntityType().create(position, definition.defaultBlockState());
        holders.add(holder); holder.setLevel(base.player().level());
        if (holder.getMetaMachine() instanceof org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine buffer)
            buffer.setCustomName("Long assembly buffer name 100% / \u957f\u540d\u79f0\u6837\u677f\u603b\u6210");
        if (holder.getMetaMachine() instanceof com.gtl.enhancedcore.common.machine.hatch.CircuitEncoderHatchMachine circuit) {
            circuit.toggleCircuit(0); circuit.toggleCircuit(3); circuit.toggleCircuit(19); circuit.toggleCircuit(32);
        }
        var ui = ((IUIMachine)holder.getMetaMachine()).createUI(base.player());
        ui.initWidgets();
        base.player().containerMenu = ui.getModularUIContainer();
        return new HatchScreen(ui, holders, id, page);
    }
    private static void require(boolean value, String message) { GuiStyleClientChecks.require(value, message); }
    private static final class HatchGui extends ModularUIGuiContainer {
        HatchGui(ModularUI ui) { super(ui, 1); }
        void initialize(Minecraft mc) { minecraft=mc; font=mc.font; width=mc.getWindow().getGuiScaledWidth(); height=mc.getWindow().getGuiScaledHeight(); super.init(); }
        void reshape(int w, int h) { width=w; height=h; super.init(); }
        void hatchTick() { super.containerTick(); }
    }
    private static final class HatchScreen extends Screen {
        final ModularUI ui;
        final HatchGui gui;
        final List<MetaMachineBlockEntity> holders;
        final String id;
        final int requestedPage;
        HatchScreen(ModularUI ui, List<MetaMachineBlockEntity> holders, String id, int requestedPage) {
            super(Component.literal("Hatch style audit")); this.ui=ui; gui=new HatchGui(ui);
            this.holders=holders; this.id=id; this.requestedPage=requestedPage;
        }
        @Override protected void init() {
            gui.initialize(minecraft);
            ui.mainGroup.setUiAccess(new WidgetUIAccess() {
                public boolean attemptMergeStack(ItemStack stack, boolean a, boolean b) { return false; }
                public void writeUpdateInfo(Widget source, int action, Consumer<FriendlyByteBuf> writer) {}
                public void writeClientAction(Widget source, int action, Consumer<FriendlyByteBuf> writer) {}
            });
            var pages=ui.mainGroup.getWidgetsByType(PagedInventoryWidget.class);
            if (!pages.isEmpty()) {
                var panel=pages.getFirst();
                for (int step=0; step<requestedPage; step++) {
                    var next=panel.widgets.stream().filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast)
                            .max(Comparator.comparingInt(Widget::getSelfPositionX)).orElseThrow();
                    var p=next.getPosition();
                    require(ui.mainGroup.mouseClicked(p.x+9,p.y+9,0), id+" pagination receives root click "+step);
                    ui.mainGroup.mouseReleased(p.x+9,p.y+9,0);
                }
            }
            if (requestedPage == -1) {
                var name=ui.mainGroup.getWidgetsByType(SuperBufferNameWidget.class).getFirst();
                var edit=name.widgets.stream().filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast)
                        .max(Comparator.comparingInt(Widget::getSelfPositionX)).orElseThrow();
                var p=edit.getPosition();
                require(ui.mainGroup.mouseClicked(p.x+9,p.y+9,0),id+" rename receives a real root click");
                ui.mainGroup.mouseReleased(p.x+9,p.y+9,0);
            }
        }
        @Override public void tick() { gui.hatchTick(); }
        @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) { gui.renderWithTooltip(graphics,-100,-100,partial); }
        @Override public void removed() { holders.forEach(holder -> holder.setLevel(null)); }
        void verify() throws Exception {
            require(ui.getWidth() > 0 && ui.getHeight() > 0, id+" actual native Fancy shell has positive dimensions");
            require(!ui.mainGroup.getWidgetsByType(SlotWidget.class).isEmpty(), id+" retains native real inventory slots");
            var pages=ui.mainGroup.getWidgetsByType(PagedInventoryWidget.class);
            if (!pages.isEmpty()) {
                var panel=pages.getFirst();
                var slots=panel.getWidgetsByType(SlotWidget.class);
                int pageSize = id.endsWith("quantum_data_access_hatch") ? 81 : 63;
                require(slots.size()==pageSize,id+" preserves the native page capacity");
                require(slots.getFirst().getHandler().getSlotIndex()==requestedPage*pageSize,id+" page maps to exact original inventory index");
                require(slots.getLast().getHandler().getSlotIndex()==requestedPage*pageSize+pageSize-1,id+" last displayed slot retains original index");
                bounds(panel);
                if (requestedPage==0) verifyHatch(panel, pageSize);
            } else if (id.endsWith("circuit_encoder_hatch")) {
                verifyCircuit();
            } else {
                if (requestedPage==0) {
                    var server=build(id,0,false);
                    try {
                        require(tree(ui.mainGroup).equals(tree(server.ui.mainGroup)),id+" server/client initial widget topology matches");
                        var wire=new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
                        try {
                            server.ui.mainGroup.writeInitialData(wire); ui.mainGroup.readInitialData(wire);
                            require(wire.readableBytes()==0,id+" initial GUI synchronization consumes all bytes");
                        } finally { wire.release(); }
                    } finally { server.holders.forEach(holder->holder.setLevel(null)); }
                }
                var names=ui.mainGroup.getWidgetsByType(SuperBufferNameWidget.class);
                if (id.equals("gtceu:me_final_pattern_buffer")) {
                    require(names.isEmpty(),id+" ordinary buffer keeps original rename action widget");
                    return;
                }
                require(names.size()==1,id+" contains exactly one shared name row");
                require(names.getFirst().getSizeHeight()==18,id+" name row uses full 18px controls");
                if (requestedPage == -1) require(names.getFirst().getWidgetsByType(TextFieldWidget.class).getFirst().isVisible(),
                        id+" rename editor opens through root input");
                bounds(names.getFirst());
            }
        }
        private void verifyCircuit() {
            var shell = ui.mainGroup.getWidgetsByType(TitledMachineUIWidget.class).getFirst();
            var panel = shell.getPageContainer().getWidgetsByType(TitledMachineUIWidget.Content.class).getFirst();
            var title = panel.getWidgetsByType(ComponentPanelWidget.class).getFirst();
            var buttons = panel.getWidgetsByType(ButtonWidget.class);
            var bulk = buttons.stream().filter(button -> button.getSizeHeight()==12).toList();
            require(buttons.size()==35 && bulk.size()==2, id+" remains 33 virtual circuit controls and two bulk actions");
            require(!title.cacheLines().isEmpty() && title.getPositionY()+title.getSizeHeight() <= bulk.getFirst().getPositionY(),
                    id+" wrapped heading no longer crosses either bulk action");
            try {
                for (int[] size : List.of(new int[]{320,240,130,240}, new int[]{480,300,132,226}, new int[]{427,240,130,240})) {
                    gui.reshape(size[0], size[1]);
                    require(ui.getWidth()==192 && ui.getHeight()==size[3] && panel.getSizeHeight()==size[2]
                                    && shell.getTitleBar().getPositionY() >= 0
                                    && shell.getPlayerInventory().getPositionY()+shell.getPlayerInventory().getSizeHeight()<=size[1],
                            id+" native shell includes the visible title and whole hotbar at "+size[0]+"x"+size[1]);
                    var config = shell.getConfiguratorPanel();
                    require(config.getPositionX()>=0 && config.getPositionY()>=0
                                    && (config.getPositionX()>=49 || config.getPositionY()+config.getSizeHeight()<=size[1]-27),
                            id+" left configurators clear the corner hitbox");
                    require(shell.getPlayerInventory().getWidgetsByType(SlotWidget.class).stream().allMatch(this::aligned),
                            id+" player's native slot coordinates match the resized screen");
                    require(buttons.stream().allMatch(button -> ui.mainGroup.getHoverElement(
                                    button.getPositionX()+5, button.getPositionY()+5)==button),
                            id+" all original controls are reachable using root hit testing");
                }
            } finally { gui.reshape(width,height); }
        }

        // Detached menus use real LDLib screen init and root input, not synthetic child callbacks.
        private void verifyHatch(PagedInventoryWidget panel, int capacity) throws Exception {
            var server = build(id, 0, false);
            try {
                var counterpart = server.ui.mainGroup.getWidgetsByType(PagedInventoryWidget.class).getFirst();
                require(tree(panel).equals(tree(counterpart)), id+" hatch widget topology matches server");
                var wire = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
                try {
                    counterpart.writeInitialData(wire);
                    panel.readInitialData(wire);
                    require(!wire.isReadable(), id+" hatch initial sync consumed exactly");
                } finally { wire.release(); }
            } finally { server.holders.forEach(holder -> holder.setLevel(null)); }

            var other = ((IUIMachine) holders.getLast().getMetaMachine()).createUI(ui.entityPlayer);
            other.initWidgets();
            var peer = other.mainGroup.getWidgetsByType(PagedInventoryWidget.class).getFirst();
            var fancy = ui.mainGroup.getWidgetsByType(FancyMachineUIWidget.class).getFirst();
            var pageButtons = panel.widgets.stream().filter(ButtonWidget.class::isInstance).toList();
            var rowButtons = panel.getWidgetsByType(ButtonWidget.class).stream().filter(Widget::isClientSideWidget).toList();
            require(pageButtons.size()==2 && rowButtons.size()==2, id+" only two original page actions; row controls local");
            try {
                int rows = capacity / 9;
                for (int[] size : List.of(new int[]{320,240,5}, new int[]{480,324,rows},
                        new int[]{480,300,Math.min(rows,8)}, new int[]{427,240,5})) {
                    gui.reshape(size[0], size[1]);
                    int shown = size[2];
                    require(List.of(fancy, fancy.getTitleBar(), fancy.getSideTabsWidget(),
                                    fancy.getConfiguratorPanel(), fancy.getPlayerInventory()).stream()
                            .allMatch(w -> w.getPositionX() >= 0 && w.getPositionY() >= 0
                                    && w.getPositionX()+w.getSizeWidth() <= size[0]
                                    && w.getPositionY()+w.getSizeHeight() <= size[1]),
                            id+" native shell, title, tabs, configurator and backpack fit "+size[0]+"x"+size[1]);
                    var player = fancy.getPlayerInventory().getWidgetsByType(SlotWidget.class);
                    require(player.size()==36 && player.stream().allMatch(this::aligned),
                            id+" player inventory and hotbar follow native hit rectangles");
                    require(rowButtons.getFirst().getParent().isVisible()==(shown < rows), id+" overflow-only row controls");
                    var slots = panel.getWidgetsByType(SlotWidget.class);
                    var first = slots.getFirst();
                    int x = first.getPositionX()+9, y = first.getPositionY()+9;
                    gui.mouseScrolled(x, y+shown*18-9, -1);
                    gui.mouseScrolled(player.getFirst().getPositionX()+9, player.getFirst().getPositionY()+9, -1);
                    verifyRows(slots, 0, 0, shown);
                    if (shown < rows) {
                        click(rowButtons.getLast());
                        verifyRows(slots, 0, 1, shown);
                        click(rowButtons.getFirst());
                    }
                    for (int step=0; step<=rows; step++) gui.mouseScrolled(x, y, -1);
                    verifyRows(slots, 0, rows-shown, shown);
                    require(panel.getWidgetsByType(SlotWidget.class).equals(slots), id+" scrolling never rebuilds slots");
                    for (int step=0; step<=rows; step++) gui.mouseScrolled(x, y, 1);
                    verifyRows(slots, 0, 0, shown);
                }
                for (int page=0; page<10; page++) {
                    var slots = panel.getWidgetsByType(SlotWidget.class);
                    verifyRows(slots, page*capacity, 0, 5);
                    int x = slots.getFirst().getPositionX()+9, y = slots.getFirst().getPositionY()+9;
                    for (int step=0; step<rows-5; step++) gui.mouseScrolled(x,y,-1);
                    verifyRows(slots, page*capacity, rows-5, 5);
                    if (page<9) click(pageButtons.getLast());
                }
                require(peer.getWidgetsByType(SlotWidget.class).getFirst().getHandler().getSlotIndex()==0
                        && peer.getWidgetsByType(SlotWidget.class).stream().allMatch(Widget::isVisible),
                        id+" second menu of the same machine retains its own page and scroll state");
                gui.reshape(480,324);
                verifyRows(panel.getWidgetsByType(SlotWidget.class), 9*capacity, 0, rows);
                for (int step=0; step<9; step++) click(pageButtons.getFirst());
            } finally { gui.reshape(width,height); }
        }

        private void click(Widget button) {
            int x = button.getPositionX()+5, y = button.getPositionY()+5;
            require(gui.mouseClicked(x,y,0), id+" root click reaches hatch navigation");
            gui.mouseReleased(x,y,0);
        }

        private boolean aligned(SlotWidget slot) {
            return slot.getHandler().x + ui.getGuiLeft() == slot.getPositionX()+1
                    && slot.getHandler().y + ui.getGuiTop() == slot.getPositionY()+1;
        }

        private void verifyRows(List<SlotWidget> slots, int start, int top, int shown) {
            var grid = slots.getFirst().getParent();
            for (int i=0; i<slots.size(); i++) {
                var slot = slots.get(i);
                int row = i/9-top;
                boolean visible = row>=0 && row<shown;
                if (slot.getHandler().getSlotIndex()!=start+i || !slot.canMergeSlot(ItemStack.EMPTY)
                        || slot.isVisible()!=visible || slot.getHandler().isActive()!=visible
                        || slot.isMouseOverElement(slot.getPositionX()+9, slot.getPositionY()+9)!=visible
                        || (!visible && (slot.getHandler().y+ui.getGuiTop()+16 > 0
                            || slot.getXEIIngredientOverMouse(slot.getPositionX()+9,slot.getPositionY()+9)!=null))
                        || (visible && (slot.getSizeWidth()!=18 || slot.getSizeHeight()!=18 || !aligned(slot)
                            || slot.getSelfPositionX()!=i%9*18 || slot.getSelfPositionY()!=row*18)))
                    throw new AssertionError(id+" hatch mapping / visibility / click mismatch at "+(start+i));
            }
            require(ui.mainGroup.getHoverElement(grid.getPositionX()+9,grid.getPositionY()+9)==slots.get(top*9)
                    && grid.getSizeHeight()==shown*18 && grid.getSizeWidth()==9*18,
                    id+" native rows "+top+"+"+shown+" retain full-page merge and exact handlers at "+start);
        }

        private List<String> tree(Widget widget) {
            var result=new ArrayList<String>(); result.add(widget.getClass().getName());
            if (widget instanceof WidgetGroup group) for (var child:group.widgets) result.addAll(tree(child));
            return result;
        }
        private void bounds(WidgetGroup group) {
            for (var child:group.widgets) {
                var p=child.getSelfPosition();
                require(p.x>=0 && p.y>=0 && p.x+child.getSizeWidth()<=group.getSizeWidth()
                        && p.y+child.getSizeHeight()<=group.getSizeHeight(), id+" child remains inside panel: "+child.getClass().getSimpleName());
                if (child instanceof WidgetGroup nested) bounds(nested);
            }
        }
    }
}
