package com.gtl.enhancedcore.common.builddesk;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A short-lived server-side list of choices. No positions, NBT or item IDs accepted from the client. */
public final class DeskPage {
    public static MutableComponent tr(String key, Object... args) {
        return Component.translatable("gtl_enhancedcore.desk." + key, args);
    }

    final CompoundTag data = new CompoundTag();
    final List<Consumer<String>> actions = new ArrayList<>();
    private final ListTag rows = new ListTag(), tabs = new ListTag(), buttons = new ListTag();
    public DeskPage(String title, Component subtitle) {
        data.putString("title", title);
        data.put("rows", rows);
        data.put("tabs", tabs);
        data.put("buttons", buttons);
        text("sub", subtitle);
    }

    public void text(String key, Component value) { data.putString(key, Component.Serializer.toJson(value)); }
    public void note(String key, Object... args) { text("note", tr(key,args)); }
    public void search() { data.putBoolean("search", true); }
    public void input(String value) { data.putString("input", value); }
    public void me() { data.putBoolean("ae", true); }
    int action(Consumer<String> action) {
        if (action == null) return -1;
        actions.add(action);
        return actions.size()-1;
    }
    int run(Runnable action) { return action(action == null ? null : ignored -> action.run()); }

    private void command(ListTag list, String key, boolean selected, int action) {
        var row = new CompoundTag();
        row.putString("key", key);
        row.putBoolean("selected", selected);
        row.putInt("act", action);
        list.add(row);
    }
    public void tab(String key, boolean active, Runnable click) { command(tabs, key, active, run(click)); }
    public void button(String key, Runnable click) { command(buttons, key, false, run(click)); }
    public void primary(String key, Runnable click) { command(buttons, key, true, run(click)); }
    public void submit(String key, Consumer<String> click) { command(buttons,key,true,action(click)); }

    public CompoundTag row(Block icon, Component title, Component detail, boolean selected, Runnable click) {
        var row = new CompoundTag();
        if (icon != null) row.putString("item", ForgeRegistries.ITEMS.getKey(icon.asItem()).toString());
        row.putString("name", Component.Serializer.toJson(title));
        row.putString("detail", Component.Serializer.toJson(detail));
        row.putBoolean("selected", selected);
        row.putInt("act", run(click));
        rows.add(row);
        return row;
    }
    public void adjust(CompoundTag row, Runnable minus, Runnable plus) {
        row.putInt("minus", run(minus));
        row.putInt("plus", run(plus));
    }
}
