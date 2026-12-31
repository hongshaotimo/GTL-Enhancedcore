package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;

import appeng.client.gui.me.crafting.CraftingStatusScreen;
import appeng.menu.implementations.PatternProviderMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.client.ForgeHooksClient;
import org.lwjgl.glfw.GLFW;

/** The real Forge input chain in a scratch client. Only the physical modifier state is simulated. */
final class OrderTraceShortcutChecks {
    static int x, y;
    static void client(Minecraft mc, int n) {
        var s = mc.screen;
        switch (n) {
            case 163 -> {
                var host = (CraftingStatusScreen) s;
                x = host.getGuiLeft() + 66;
                y = host.getGuiTop() + 28;
                mouse(mc, x, y);
            }
            case 170, 204 -> {
                var stack = ((CraftingStatusScreen)s).getStackUnderMouse(x,y);
                require(stack != null && stack.stack().what().equals(SECOND), "rendered JEI item");
                int key = n == 170 ? GLFW.GLFW_KEY_R : GLFW.GLFW_KEY_U;
                if (!ForgeHooksClient.onScreenKeyPressedPre(s,key,1,0)) {
                    if (!s.keyPressed(key,1,0)) ForgeHooksClient.onScreenKeyPressedPost(s,key,1,0);
                }
            }
            case 183, 217 -> {
                shot(mc, n == 183 ? "recipes" : "uses");
                require(s != null && s.getClass().getName().startsWith("mezz.jei."), "JEI opened " + s);
                s.onClose();
            }
            case 195, 230 -> {
                require(s instanceof CraftingStatusScreen && !panel(mc).open(), "native return");
                mouse(mc, x, y);
            }
            case 232 -> {
                var host = (CraftingStatusScreen) s;
                x = host.getGuiLeft() + 13;
                y = host.getGuiTop() + 26;
                mouse(mc, x, y);
            }
            case 238 -> {
                var host = (CraftingStatusScreen) s;
                require(host.getStackUnderMouse(x,y).stack().what().equals(SECOND), "marker matches native hover");
                require(!Screen.hasShiftDown(), "input fixture inactive");
                System.setProperty("gtl.trace.test.simulateShift","true");
                try {
                    require(Screen.hasShiftDown(), "input fixture active");
                    require(!ForgeHooksClient.onScreenMouseClickedPre(s,x,y,1), "right click untouched");
                    ForgeHooksClient.onScreenMouseClickedPost(s,x,y,1,s.mouseClicked(x,y,1));
                    if (!ForgeHooksClient.onScreenMouseReleasedPre(s,x,y,1))
                        ForgeHooksClient.onScreenMouseReleasedPost(s,x,y,1,s.mouseReleased(x,y,1));
                } finally { System.clearProperty("gtl.trace.test.simulateShift"); }
            }
            case 262 -> {
                shot(mc,"shift");
                require(mc.player.containerMenu instanceof PatternProviderMenu, "native Shift right click");
                record("PASS JEI recipes and uses, Shift-right from badge to native provider via Plus");
                done=true;
            }
        }
    }
}
