package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import appeng.api.stacks.*;
import appeng.client.gui.me.common.MEStorageScreen;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.gtl.enhancedcore.common.materialtrace.*;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.forge.ForgeTypes;
import mezz.jei.common.Internal;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

final class MaterialUiChecks {
    static Object read(Class<?> owner, String name) {
        try { var f=owner.getDeclaredField(name); f.setAccessible(true); return f.get(null); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    static MaterialView page() { return (MaterialView)read(MaterialClient.class,"page"); }
    static Object content() { return read(MaterialClient.class,"panel"); }
    static String summary() {
        var v = page();
        return v == null ? "no page" : v.data().tab()+" #"+v.revision()+" "+v.data().key()+" stock="+v.data().stock()
                +" "+v.data().headline().getString()+" | "+v.data().note().getString()+" "
                +v.data().rows().stream().map(r->r.text().getString()+" "+r.amount()+" "+r.link()).toList();
    }
    static boolean at(Tab tab) {
        var panel=content();
        return panel!=null && page()!=null && page().data().tab()==tab && !(boolean)field(panel,"dirty")
                && (long)read(MaterialClient.class,"expecting")==0;
    }
    static void logKeys(Minecraft mc) {
        KeyMapping key=(KeyMapping)read(MaterialClient.class,"KEY");
        var conflicts=Arrays.stream(mc.options.keyMappings).filter(k->k!=key && k.same(key)).map(KeyMapping::getName).toList();
        record("default "+key.getTranslatedKeyMessage().getString()+" conflicts="+(key.isUnbound()?"unbound":conflicts));
        for (var mod: new KeyModifier[]{KeyModifier.ALT,KeyModifier.CONTROL,KeyModifier.SHIFT}) {
            var available = new ArrayList<Integer>();
            for (int code=GLFW.GLFW_KEY_SPACE; code<=GLFW.GLFW_KEY_KP_EQUAL; ++code) {
                if(code>GLFW.GLFW_KEY_GRAVE_ACCENT && code<GLFW.GLFW_KEY_ESCAPE ||
                        code>GLFW.GLFW_KEY_END && code<GLFW.GLFW_KEY_CAPS_LOCK ||
                        code>GLFW.GLFW_KEY_PAUSE && code<GLFW.GLFW_KEY_F1 ||
                        code>GLFW.GLFW_KEY_F25 && code<GLFW.GLFW_KEY_KP_0 ||
                        code<=GLFW.GLFW_KEY_GRAVE_ACCENT && code!=GLFW.GLFW_KEY_SPACE && GLFW.glfwGetKeyName(code,0)==null) continue;
                key.setKeyModifierAndCode(mod,InputConstants.Type.KEYSYM.getOrCreate(code));
                if(Arrays.stream(mc.options.keyMappings).noneMatch(k->k!=key && k.same(key))) available.add(code);
            }
            record(mod+" free GUI codes = "+available);
        }
        key.setKeyModifierAndCode(KeyModifier.NONE,InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F8));
        KeyMapping.resetMapping();
        record("scratch rebind "+MaterialClient.hint().getString());
    }
    static void filter(AEKey key) {
        String name = key.getDisplayName().getString();
        Internal.getJeiRuntime().getIngredientFilter().setFilterText(name);
        record("JEI filter " + name);
    }
    static boolean hover(Minecraft mc, AEKey wanted) {
        var overlay=Internal.getJeiRuntime().getIngredientListOverlay();
        var host=(AbstractContainerScreen<?>)mc.screen;
        for(int y=19;y<host.height-14;y+=8) for(int x=host.getGuiLeft()+host.getXSize()+2;x<host.width-2;x+=8) {
            mouse(mc,x,y);
            var current=overlay.getIngredientUnderMouse();
            if(current.isEmpty()) continue;
            var i=current.get();
            AEKey key=i.getIngredient(VanillaTypes.ITEM_STACK).map(q->(AEKey)AEItemKey.of(q)).orElse(null);
            if(key==null)key=i.getIngredient(ForgeTypes.FLUID_STACK).map(q->AEFluidKey.of(q.getFluid(),q.getTag())).orElse(null);
            if (!wanted.equals(key)) continue;
            record("JEI focused " + key + " at " + x + "," + y);
            return true;
        }
        record("JEI visible "+overlay.getVisibleIngredients(VanillaTypes.ITEM_STACK).stream().limit(8).toList()
                +" fluids "+overlay.getVisibleIngredients(ForgeTypes.FLUID_STACK).size());
        return false;
    }
    static void trigger(Minecraft mc) {
        var host=mc.screen;
        require(ForgeHooksClient.onScreenKeyPressedPre(host,GLFW.GLFW_KEY_F8,0,0),"material hotkey");
        ForgeHooksClient.onScreenKeyReleasedPre(host,GLFW.GLFW_KEY_F8,0,0);
        mouse(mc, 1, 1);
    }
    static void press(Minecraft mc, String label) {
        var p=content();
        var names=new ArrayList<String>();
        for (var cell:(List<?>)field(p,"cells")) {
            if(field(cell,"action")==null)continue;
            var tips=(List<?>)field(cell,"tip");
            if(tips.isEmpty()) continue;
            String text=((Component)tips.getFirst()).getString();
            names.add(text);
            if(!text.equals(label) && !text.contains(label)) continue;
            var rect=(Rect2i)field(cell,"area");
            if (label.equals(tr("start").getString()) && page().data().tab()==Tab.TRAIL
                    && rect.getY() < (int)field(p,"y")+52) continue;
            int x=rect.getX()+rect.getWidth()/2,y=rect.getY()+rect.getHeight()/2;
            record("click " +text+" "+x+","+y);
            click(mc,x,y);
            return;
        }
        throw new AssertionError("missing "+label+" visible="+names+" "+summary());
    }
    static void act(Minecraft mc, String key) { press(mc, tr(key).getString()); }
    static void take(Minecraft mc, String label) { shot(mc, label); record(summary()); }
    static void root(Minecraft mc) {
        require(mc.screen instanceof MEStorageScreen<?>, "ME host");
        var screen=(MEStorageScreen<?>)mc.screen;
        record("host "+screen.getGuiLeft()+","+screen.getGuiTop()+" "+screen.getXSize()+"x"+screen.getYSize());
    }
}
