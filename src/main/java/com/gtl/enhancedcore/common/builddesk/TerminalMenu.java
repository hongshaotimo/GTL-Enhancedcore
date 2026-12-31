package com.gtl.enhancedcore.common.builddesk;

import com.hepdd.gtmthings.api.gui.widget.TerminalInputWidget;
import com.lowdragmc.lowdraglib.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib.gui.widget.TextFieldWidget;
import com.lowdragmc.lowdraglib.gui.widget.SwitchWidget;

import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;

import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;

import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** All three views stay inside the original 200 x 204 menu, with shared navigation. */
public final class TerminalMenu {
    enum View { HOME, PORTS, TIERS }
    record Box(int x, int y, int w, int h) {
        boolean has(int mx, int my) { return mx >= x && mx < x+w && my >= y && my < y+h; }
    }

    public static final int HEIGHT = 204;
    static final int LIST_TOP = 47, BAG_TOP = 102, HOTBAR = 159;
    static final Box PORTS = new Box(10,35,88,30), COPY = new Box(102,35,88,30),
            TIERS = new Box(10,87,88,20), BACK = new Box(151,9,39,16),
            BOOST = new Box(56,31,71,13), PREV = new Box(131,31,14,13), NEXT = new Box(176,31,14,13),
            ENABLE = new Box(100,9,47,16), ADVANCED = new Box(10,181,72,17), USE = new Box(86,181,104,17);
    static final Box[] SWITCHES = {new Box(10,113,88,22), new Box(102,138,88,22),
            new Box(10,138,88,22), new Box(102,113,88,22), new Box(10,162,180,19)};
    static final String[] MODES = {"kit_body","kit_replace","kit_flip","kit_ae","kit_dismantle"};

    private final WidgetGroup home = new WidgetGroup(0,0,200,HEIGHT);
    final TerminalTiers tiers;
    final SwitchWidget[] switches;
    View view = View.HOME;

    public static void attach(WidgetGroup root, Player player, Function<ItemStack,AutoBuildSetting> settings,
                        BiPredicate<String,Integer> selected, BiConsumer<String,Integer> choose) {
        new TerminalMenu(root, player, settings, selected, choose);
    }

    private TerminalMenu(WidgetGroup root, Player player, Function<ItemStack,AutoBuildSetting> settings,
                        BiPredicate<String,Integer> selected, BiConsumer<String,Integer> choose) {
        var original = (WidgetGroup) root.widgets.getFirst();
        tiers = new TerminalTiers(player.getMainHandItem(),selected,choose);
        switches = original.widgets.stream().filter(SwitchWidget.class::isInstance).map(SwitchWidget.class::cast)
                .limit(SWITCHES.length).toArray(SwitchWidget[]::new);
        var repeat = original.widgets.stream().filter(TerminalInputWidget.class::isInstance).map(TerminalInputWidget.class::cast)
                .findFirst().orElseThrow();
        original.clearAllWidgets();
        root.clearAllWidgets();
        root.setSize(200,HEIGHT);
        root.setBackground(IGuiTexture.EMPTY);
        for (int i = 0; i < switches.length; i++) {
            var button = switches[i];
            var box = SWITCHES[i];
            button.setSelfPosition(box.x,box.y);
            button.setSize(box.w,box.h);
            button.setTexture(IGuiTexture.EMPTY,IGuiTexture.EMPTY).setHoverTexture(IGuiTexture.EMPTY);
            button.setHoverTooltips(tr(MODES[i]+"_hint"));
            home.addWidget(button);
        }
        // Upstream's first switch defaults to true for an empty tag, despite the actual build flag being false.
        var tool = player.getMainHandItem();
        switches[0].setPressed(tool.hasTag() && tool.getTag().getBoolean("NoHatchMode"));
        switches[0].setOnPressCallback((click,on) -> tool.getOrCreateTag().putBoolean("NoHatchMode",on));
        repeat.setSelfPosition(157,92);
        repeat.setSizeWidth(29);
        var number = (TextFieldWidget) repeat.widgets.getFirst();
        number.setSizeWidth(29);
        number.setBordered(false).setTextColor(0xffecf8ff).setWheelDur(1);
        number.setBackground(IGuiTexture.EMPTY);
        home.addWidget(repeat);
        root.addWidget(new TerminalSlots(this,player,settings)).addWidget(home);
    }

    void view(View next) {
        if (view == next) return;
        view = next;
        home.setVisible(view == View.HOME).setActive(view == View.HOME);
    }

    boolean overrides() {
        return switches[0].isPressed() || switches[1].isPressed() || switches[4].isPressed();
    }
}
