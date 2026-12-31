package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.common.processreview.ReviewData.*;
import static com.gtl.enhancedcore.common.gui.GuiStyle.*;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.client.gui.Icon;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

final class ReviewFace {
    static final int INK = LIGHT_TEXT, SUB = LIGHT_SECONDARY, TEAL = 0xff14576f, ERROR = LIGHT_ERROR,
            GOLD = LIGHT_WARNING, GREEN = 0xff186040, PURPLE = 0xff59368a;
    static final int EDGE = 0xff52525a, WHITE = 0xfffafafa, PAPER = 0xffe2e2e2, DARK = 0xff898989,
            CLOUD = 0xffc6c6c6, HOVER = 0xffcce0f1, SELECT = 0xffacc7d9;
    private static final ResourceLocation PANEL = new ResourceLocation("ae2", "textures/guis/background.png");
    private final Map<IconKey, AEKey> keys = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();

    static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.blitNineSliced(PANEL, x, y, w, h, 4, 256, 256, 0, 0);
    }
    static void box(GuiGraphics g, int x, int y, int w, int h, int color, boolean inset) {
        g.fill(x, y, x+w, y+h, inset ? EDGE : WHITE);
        g.fill(x+1, y+1, x+w, y+h, inset ? WHITE : EDGE);
        g.fill(x+1, y+1, x+w-1, y+h-1, color);
    }
    static void glyph(GuiGraphics g, Icon icon, int x, int y) {
        icon.getBlitter().dest(x, y, 16, 16).blending(true).blit(g);
    }
    static void magnifier(GuiGraphics g, int x, int y) {
        int rim = 0xffe4f4ff;
        g.fill(x+3, y+2, x+9, y+3, rim);
        g.fill(x+3, y+9, x+9, y+10, rim);
        g.fill(x+2, y+3, x+3, y+9, rim);
        g.fill(x+9, y+3, x+10, y+9, rim);
        g.fill(x+4, y+4, x+7, y+5, 0xff97c9e1);
        for (int i = 0; i < 5; i++) g.fill(x+8+i,y+8+i,x+10+i,y+10+i,rim);
    }
    static void label(GuiGraphics g, Font f, String text, int x, int y, int width, int color) {
        if (width < 4) return;
        if (f.width(text) > width) text = f.plainSubstrByWidth(text, Math.max(0, width - f.width("…"))) + "…";
        g.drawString(f, text, x, y, color, false);
    }
    static void center(GuiGraphics g, Font f, String text, int x, int y, int width, int color) {
        label(g, f, text, x+Math.max(0, (width-f.width(text))/2), y, width, color);
    }

    AEKey key(IconKey icon) {
        return keys.computeIfAbsent(icon, k -> {
            ResourceLocation id = ResourceLocation.tryParse(k.id());
            if (id == null) return null;
            if (k.fluid()) return BuiltInRegistries.FLUID.containsKey(id) ? AEFluidKey.of(BuiltInRegistries.FLUID.get(id)) : null;
            if (!BuiltInRegistries.ITEM.containsKey(id)) return null;
            ItemStack stack = BuiltInRegistries.ITEM.get(id).getDefaultInstance();
            if (k.circuit() >= 0) stack = IntCircuitBehaviour.stack(k.circuit());
            return AEItemKey.of(stack);
        });
    }
    void slot(GuiGraphics g, IconKey icon, int x, int y) {
        box(g, x, y, 18, 18, DARK, true);
        AEKey key = key(icon);
        if (key != null) AEKeyRendering.drawInGui(Minecraft.getInstance(), g, x+1, y+1, key);
        else glyph(g, Icon.INVALID, x+1, y+1);
    }
    String name(IconKey icon) {
        var key = key(icon);
        if (key == null) return icon.id();
        if (icon.circuit() >= 0) return tr("circuit", icon.circuit()).getString();
        // Tier prefixes and rarity colors from item tooltips have poor contrast on AE's light slots.
        return ChatFormatting.stripFormatting(AEKeyRendering.getDisplayName(key).getString());
    }

    String item(String id) {
        return names.computeIfAbsent(id, k -> {
            var location = ResourceLocation.tryParse(k);
            return location != null && BuiltInRegistries.ITEM.containsKey(location)
                    ? ChatFormatting.stripFormatting(BuiltInRegistries.ITEM.get(location).getDescription().getString()) : k;
        });
    }
    String provider(Row row) {
        String name = row.provider().startsWith("#") ? item(row.provider().substring(1)) : row.provider();
        return ChatFormatting.stripFormatting(name);
    }
    String routeName(Route route) {
        if (route.type().isEmpty()) return tr("encoded").getString();
        String type = route.type().replace(':', '.');
        if (I18n.exists(type)) return I18n.get(type);
        if (!route.machine().isEmpty()) return item(route.machine());
        return route.type();
    }
    static int color(State state) {
        return state.invalid() ? ERROR : state.review() ? GOLD : state == State.STANDARD ? SUB : GREEN;
    }
    static String number(BigInteger amount) { return String.format(Locale.ROOT, "%,d", amount); }
    static String quantity(IconKey icon, BigInteger count) {
        return icon.fluid() ? number(count) + " mB" : "×" + number(count);
    }
    static String compact(BigInteger n) {
        int length = n.abs().toString().length();
        if (length < 6) return number(n);
        int exp = (length-1)/3;
        BigDecimal digits = new BigDecimal(n,exp*3).setScale(length-exp*3==1 ? 2 : 1,RoundingMode.HALF_UP);
        if (digits.abs().compareTo(BigDecimal.valueOf(1000))>=0) { exp++; digits = digits.movePointLeft(3); }
        return digits.stripTrailingZeros().toPlainString()
                + (exp < 7 ? " kMGTPE".substring(exp, exp+1) : "e" + exp*3);
    }
}
