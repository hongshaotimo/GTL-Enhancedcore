package com.gtl.enhancedcore.client.grid;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gtl.enhancedcore.common.grid.GridPanel;
import static com.gtl.enhancedcore.common.grid.GridPanel.*;
import static com.gtl.enhancedcore.common.gui.GuiStyle.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Native GT page. Only a draft, filter and selection live here. All rows and outcomes are server snapshots. */
public final class GridView {
    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean contains(double a, double b) { return a >= x && a < x + w && b >= y && b < y + h; }
    }
    private final GridPanel panel;
    private final Font font = Minecraft.getInstance().font;
    private final List<Hit> hits = new ArrayList<>();
    private final Set<Integer> selected = new LinkedHashSet<>();
    private final List<Component> tips = new ArrayList<>();
    private CompoundTag data = new CompoundTag();
    private List<CompoundTag> rows = List.of(), category = List.of(), matches = List.of();
    private int cachedFilter = -2;
    private long received;
    private long online, bound, valid;
    private GuiGraphics graphics;
    private int mx, my, offset, limit, filter = -1;
    private boolean enabled;
    private String warning = "", query = "";
    private CompoundTag detail;

    public GridView(GridPanel panel) { this.panel = panel; }

    public void accept(CompoundTag update) {
        if (update.getBoolean("live")) {
            data = update;
            return;
        }
        data = update;
        hits.clear();
        cachedFilter = -2;
        received = net.minecraft.Util.getMillis();
        rows = data.getList("rows", Tag.TAG_COMPOUND).stream().map(t -> (CompoundTag)t).toList();
        warning = data.contains("error") ? data.getString("error") : data.getString("message");
        detail = null;
        offset = 0;
        if (panel.tab.mode().equals("settings")) {
            if (Set.of("invalid", "threshold", "invalidName").contains(warning)) return;
            for (int i = 0; i < 3; i++) panel.set(i, data.getString(i == 0 ? "name" : i == 1 ? "min" : "resume"));
            enabled = data.getBoolean("on");
        } else if (panel.tab.mode().equals("ports")) {
            boolean main = !data.contains("phase") && !data.contains("error");
            if (main) selected.clear();
            panel.showFields(main);
        }
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gtl_enhancedcore.grid." + key, args).getString();
    }
    private static String type(CompoundTag row) { return Component.translatable(row.getString("type")).getString(); }
    private static String pos(CompoundTag row) { return BlockPos.of(row.getLong("pos")).toShortString(); }
    private static String dimension(CompoundTag row) {
        String id = row.getString("dim");
        return switch (id) {
            case "minecraft:overworld" -> tr("overworld");
            case "minecraft:the_nether" -> tr("nether");
            case "minecraft:the_end" -> tr("end");
            default -> id.substring(id.indexOf(':') + 1);
        };
    }
    private static String location(CompoundTag row) { return row.getString("dim") + "  " + pos(row); }
    private static String label(CompoundTag row) {
        String name = row.getString("name");
        return name.isBlank() ? type(row) : name + " · " + type(row);
    }
    private long age(CompoundTag row) {
        return row.getLong("age") + Math.max(0, net.minecraft.Util.getMillis() - received) / 1000;
    }
    public void prompt(GuiGraphics g, int i, int x, int y, int max) {
        if (data.isEmpty() || detail != null || data.contains("phase") || data.contains("error")) return;
        String message = tr(i == 0 ? "search" : "destination");
        g.drawString(font, font.plainSubstrByWidth(message, max), x, y, DARK_SECONDARY, false);
    }
    private static String status(CompoundTag row) {
        return tr(row.contains("action") ? row.getString("action") : row.getString("state"));
    }
    private static List<String> owners(CompoundTag row) {
        var owners = new ArrayList<String>();
        for (var v : row.getList("controllers", Tag.TAG_COMPOUND)) {
            var machine = (CompoundTag)v;
            owners.add(label(machine) + "  " + pos(machine));
        }
        return owners;
    }
    private static String grant(CompoundTag row) {
        int amount = row.getInt("amount");
        if (amount <= 0) return tr("unset");
        int slot = row.getInt("slot");
        String tier = GTValues.VN[Math.clamp(row.getInt("tier"), 0, GTValues.VN.length - 1)];
        return tier + " " + (slot < 4 ? amount + "A" : tr(slot == 4 ? "parallel" : "threads", amount));
    }
    private void tip(String text) {
        int max = Math.max(98, Math.min(260, panel.getGui().getScreenWidth() - 56));
        while (tips.size() < 15 && !text.isEmpty()) {
            String line = font.plainSubstrByWidth(text, max);
            if (line.isEmpty()) break;
            tips.add(Component.literal(line));
            text = text.substring(line.length());
        }
    }
    private void text(String value, int x, int y, int max, int color) {
        boolean crop = font.width(value) > max;
        String shown = crop ? font.plainSubstrByWidth(value, max - font.width("…")) + "…" : value;
        graphics.drawString(font, shown, x, y, color, false);
        if (crop && over(x, y, max, 10)) tip(value);
    }
    private boolean over(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
    private void button(int x, int y, int w, String value, Runnable press) {
        boolean hover = over(x, y, w, 16);
        if (panel.ae) {
            graphics.fill(x, y, x + w, y + 16, 0xff656780);
            graphics.fill(x + 1, y + 1, x + w - 1, y + 15, hover ? 0xffbedffc : 0xffc5cad8);
            graphics.fill(x + 1, y + 1, x + w - 1, y + 2, 0xfff2f2f2);
        } else GuiTextures.BUTTON.draw(graphics, mx, my, x, y, w, 16);
        if (hover && press != null) graphics.fill(x + 1, y + 1, x + w - 1, y + 15, 0x402fabb7);
        text(value, x + Math.max(2, (w - font.width(value)) / 2), y + 4, w - 4,
                press == null ? 0xff797979 : hover ? LIGHT_ACCENT : LIGHT_TEXT);
        if (press != null) hits.add(new Hit(x, y, w, 16, press));
    }
    private void refresh() { panel.action(REFRESH, b -> {}); }
    public boolean click(double x, double y, int button) {
        double a = x - panel.getPosition().x, b = y - panel.getPosition().y;
        for (var hit : hits) if (hit.contains(a,b)) {
            if (button == 0) hit.run.run();
            return true;
        }
        return false;
    }
    public boolean scroll(double delta) {
        if (limit <= 0 || delta == 0) return false;
        offset = Math.clamp(offset + (delta < 0 ? 1 : -1), 0, limit);
        return true;
    }
    private void pager(int size, int page, int y) {
        limit = Math.max(0, size - page);
        offset = Math.clamp(offset, 0, limit);
        if (limit == 0) return;
        button(177, y, 18, "‹", offset == 0 ? null : () -> offset = Math.max(0, offset - page));
        text((size == 0 ? 0 : offset + 1) + "/" + size, 198, y + 4, 32, LIGHT_SECONDARY);
        button(232, y, 18, "›", offset == limit ? null : () -> offset = Math.min(limit, offset + page));
    }

    public void draw(GuiGraphics g, int mouseX, int mouseY) {
        graphics = g;
        hits.clear();
        tips.clear();
        limit = 0;
        int x = panel.getPosition().x, y = panel.getPosition().y;
        mx = mouseX - x;
        my = mouseY - y;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        if (panel.ae) g.fill(0, 0, 254, 188, 0xffcbccd4);
        else GuiTextures.BACKGROUND.draw(g, mx, my, 0, 0, 254, 188);
        if (data.isEmpty()) text(tr("loading"), 8, 8, 235, LIGHT_TEXT);
        else if (data.contains("error") || "unsupported".equals(warning) && !panel.tab.mode().equals("settings")) {
            text(tr(warning), 7, 72, 238, LIGHT_ERROR);
            button(84, 98, 86, tr("refresh"), this::refresh);
        } else if (detail != null) details();
        else switch (panel.tab.mode()) {
            case "settings" -> settings();
            case "ports" -> ports();
            case "top" -> top();
        }
        g.pose().popPose();
        if (!tips.isEmpty() && panel.getGui() != null && panel.getGui().getModularUIGui() != null)
            panel.getGui().getModularUIGui().setHoverTooltip(List.copyOf(tips), ItemStack.EMPTY, null, null);
        graphics = null;
    }

    private void settings() {
        text(tr("rename") + " · " + type(data), 6, 5, 243, LIGHT_TEXT);
        button(164, 17, 39, tr("save"), () -> panel.action(NAME, b -> b.writeUtf(panel.draft[0], 64)));
        button(204, 17, 45, tr("restore"), () -> panel.action(NAME, b -> b.writeUtf("", 64)));
        text(tr("previewName", panel.draft[0].isBlank() ? type(data) : panel.draft[0].strip()), 6, 37, 242, LIGHT_ACCENT);
        button(5, 52, 108, tr(enabled ? "on" : "off"), () -> enabled = !enabled);
        text(tr(data.getBoolean("supported") ? data.getString("state") : "unsupported"), 117, 56, 132, LIGHT_WARNING);
        text(tr("minimum"), 6, 72, 118, LIGHT_TEXT);
        text(tr("recover"), 131, 72, 118, LIGHT_TEXT);
        if (over(5, 84, 119, 15)) tip(panel.draft[1]);
        if (over(130, 84, 119, 15)) tip(panel.draft[2]);
        if (panel.ae) graphics.fill(4, 102, 250, 143, 0xff45495d);
        else GuiTextures.DISPLAY.draw(graphics, mx, my, 4, 102, 246, 41);
        text(tr("balance", data.contains("balance") ? data.getString("balance") : "—"), 9, 108, 236, DARK_TEXT);
        text(tr("next", data.contains("next") ? data.getString("next") : "—"), 9, 120, 236, DARK_ACCENT);
        text(tr(data.getBoolean("shared") ? "shared" : "local"), 9, 132, 236, DARK_SECONDARY);
        if (over(6, 130, 242, 13)) tip(tr("coveragePower"));
        if (data.contains("required") && (warning.isEmpty() || warning.equals("saved"))) {
            text(tr("awaitBalance", data.getString("required")), 6, 148, 241, LIGHT_WARNING);
        } else text(tr(warning.isEmpty() ? "threshold" : warning), 6, 148, 241,
                warning.isEmpty() || warning.equals("saved") ? LIGHT_ACCENT : LIGHT_ERROR);
        button(5, 165, 150, tr("apply"), () -> panel.action(RESERVE, b -> {
            b.writeBoolean(enabled);
            b.writeUtf(panel.draft[1], 256);
            b.writeUtf(panel.draft[2], 256);
        }));
        button(159, 165, 90, tr("refresh"), this::refresh);
    }
    private void top() {
        text(tr("top"), 6, 7, 188, LIGHT_TEXT);
        button(199, 4, 50, tr("refresh"), this::refresh);
        text(tr("window", data.getInt("ticks"), data.getString("total")), 6, 23, 241, LIGHT_SECONDARY);
        if (over(4, 4, 190, 29)) tip(tr("account", data.getString("grid")));
        pager(rows.size(), 5, 165);
        if (rows.isEmpty()) text(tr("empty"), 10, 60, 229, LIGHT_SECONDARY);
        for (int i = 0; i < 5 && i + offset < rows.size(); i++) {
            int rank = i + offset, y = 36 + i * 22;
            var row = rows.get(rank);
            boolean over = over(4, y, 246, 21);
            graphics.fill(4, y, 250, y + 21, over ? 0xff34505a : DARK_PANEL);
            text("#" + (rank + 1), 8, y + 6, 20, rank < 3 ? DARK_WARNING : DARK_SECONDARY);
            text(label(row), 31, y + 2, 159, DARK_TEXT);
            text(row.getString("share"), 195, y + 2, 52, DARK_ACCENT);
            String coordinates = dimension(row) + " " + pos(row);
            int width = Math.min(91, font.width(coordinates));
            text(row.getString("eu") + " EU · " + row.getString("average") + " EU/t", 31, y + 12, 211 - width, DARK_SECONDARY);
            text(coordinates, 246 - width, y + 12, width, DARK_SECONDARY);
            if (over) tip(location(row));
            hits.add(new Hit(4, y, 246, 21, () -> inspect(row)));
        }
        text(tr("outside", data.getString("other")), 6, 151, 241, LIGHT_TEXT);
        if (over(5, 149, 241, 12)) tip(tr("remainder"));
        text(tr("unknown", data.getString("unknown")), 6, 169, 169, LIGHT_WARNING);
    }

    private void ports() {
        boolean plan = data.contains("phase");
        boolean confirm = "preview".equals(data.getString("phase"));
        if (plan) {
            text(tr(confirm ? "plan" : "outcome", data.getLong("freq"), data.getLong("to")), 6, 6, 240, LIGHT_TEXT);
            text(tr(confirm ? "counts" : "results", data.getInt("machines"), data.getInt("count"), data.getInt("skip")),
                    6, 19, 240, LIGHT_ACCENT);
            text(tr("onlyBindings"), 6, 33, 240, LIGHT_WARNING);
            button(5, 165, 118, tr(confirm ? "back" : "refresh"), this::refresh);
            if (confirm) button(126, 165, 123, tr("confirm"), data.getInt("count") == 0 ? null :
                    () -> panel.action(CONFIRM, b -> {}));
        } else {
            String owner = tr(data.getString("ownerType")) + " " + data.getString("owner");
            text(owner + " · #" + data.getLong("freq") + " · " + tr(data.getBoolean("master") ? "online" : "offline"),
                    6, 5, 197, LIGHT_TEXT);
            button(205, 3, 44, tr("refresh"), this::refresh);
            text(tr(data.getBoolean("slave") ? "slave" : "terminal") + " " + location(data), 6, 18, 243, LIGHT_SECONDARY);
            String search = panel.draft[0].strip().toLowerCase(Locale.ROOT);
            if (filter != cachedFilter || !query.equals(search)) {
                if (filter != cachedFilter) {
                    category = filter < 0 ? rows : rows.stream().filter(row -> row.getInt("slot") == filter).toList();
                    online = category.stream().filter(row -> row.getBoolean("online")).count();
                    bound = category.stream().filter(row -> !row.getString("state").equals("removed")).count();
                    valid = category.stream().filter(row -> row.getString("state").equals("effective")).count();
                    cachedFilter = filter;
                }
                query = search;
                offset = 0;
                matches = search.isEmpty() ? category : category.stream().filter(row ->
                        (type(row) + " " + dimension(row) + " " + location(row) + " " + owners(row) + " " + tr("kind" + row.getInt("slot")))
                                .toLowerCase(Locale.ROOT).contains(search)).toList();
            }
            text(tr("stats", bound, online, valid, category.size() - valid), 6, 31, 242, LIGHT_ACCENT);
            if (over(5, 30, 242, 10)) for (int slot = 0; slot < 6; slot++) {
                int s = slot;
                var filtered = rows.stream().filter(row -> row.getInt("slot") == s).toList();
                long active = filtered.stream().filter(row -> row.getString("state").equals("effective")).count();
                tip(tr("kind" + slot) + " · " + tr("stats",
                        filtered.stream().filter(row -> !row.getString("state").equals("removed")).count(),
                        filtered.stream().filter(row -> row.getBoolean("online")).count(), active, filtered.size() - active));
            }
            if (panel.draft[0].isBlank() && over(4, 43, 159, 15)) tip(tr("search"));
            button(166, 42, 83, tr(filter < 0 ? "all" : "kind" + filter), () -> { filter = filter == 5 ? -1 : filter + 1; offset = 0; });
            if (over(5, 164, 128, 15)) tip(tr("destination"));
            button(136, 164, 113, tr("preview", selected.size()), this::preview);
        }
        var filtered = plan ? rows : matches;
        int count = plan ? 5 : 4;
        pager(filtered.size(), count, 146);
        if (filtered.isEmpty()) text(tr("none"), 8, 82, 235, LIGHT_SECONDARY);
        for (int i = 0; i < count && i + offset < filtered.size(); i++) {
            var row = filtered.get(offset + i);
            int y = (plan ? 46 : 61) + i * (plan ? 20 : 21);
            int index = row.getInt("index");
            boolean chosen = selected.contains(index), over = over(4, y, 246, 20);
            graphics.fill(4, y, 250, y + 20, over ? 0xff375360 : chosen && !plan ? 0xff244851 : DARK_PANEL);
            if (!plan) {
                text(chosen ? "[×]" : "[ ]", 8, y + 6, 19, row.getString("lock").isBlank() ? DARK_ACCENT : DARK_WARNING);
                hits.add(new Hit(4, y, 24, 20, () -> toggle(row)));
            }
            int x = plan ? 8 : 28;
            var names = owners(row);
            text(names.isEmpty() ? type(row) : String.join(" / ", names), x, y + 1, 165 - x, DARK_TEXT);
            text(status(row), 169, y + 1, 78, ("effective".equals(row.getString("state")) || "moved".equals(row.getString("action")))
                    ? DARK_ACCENT : DARK_WARNING);
            text(tr("kind" + row.getInt("slot")) + " · " + dimension(row) + " " + pos(row) + " · " + grant(row), x, y + 11, 247 - x, DARK_SECONDARY);
            if (over) {
                tip(type(row) + " · #" + row.getLong("freq"));
                tip(location(row));
                for (var name : names) tip(name);
                tip(tr("seen", age(row)));
                if (!plan) tip(tr(row.getString("lock").isEmpty() ? "inspect" : row.getString("lock")));
            }
            hits.add(new Hit(x, y, 248 - x, 20, () -> inspect(row)));
        }
        if (!plan) {
            text(tr(warning.isBlank() ? "coverage" : warning), 6, 150, 168, warning.isBlank() ? LIGHT_SECONDARY : LIGHT_ERROR);
            if (over(4,146,170,16)) tip(tr("range"));
        }
    }
    private void toggle(CompoundTag row) {
        int index = row.getInt("index");
        if (selected.remove(index)) return;
        if (selected.size() == 128) { warning = "cap"; return; }
        selected.add(index);
        warning = row.getString("lock");
    }
    private void preview() {
        if (selected.isEmpty()) { warning = "choose"; return; }
        try {
            long target = Long.parseLong(panel.draft[1].strip());
            if (target == 0 || target == data.getLong("freq")) { warning = "badTarget"; return; }
            var indexes = selected.stream().mapToInt(Integer::intValue).toArray();
            panel.action(PREVIEW, b -> { b.writeLong(target); b.writeVarIntArray(indexes); });
        } catch (NumberFormatException invalid) { warning = "destination"; }
    }
    private void inspect(CompoundTag row) { detail = row; panel.showFields(false); }
    private void back() {
        detail = null;
        panel.showFields(!data.contains("phase"));
    }
    private void details() {
        text(label(detail), 6, 8, 242, LIGHT_TEXT);
        text(location(detail), 6, 24, 242, LIGHT_SECONDARY);
        GuiTextures.DISPLAY.draw(graphics, mx, my, 5, 40, 244, 119);
        if (panel.tab.mode().equals("top")) {
            text(tr("account", data.getString("grid")), 10, 48, 233, DARK_ACCENT);
            text(tr("net", detail.getString("eu")), 10, 68, 233, DARK_TEXT);
            text(tr("average", detail.getString("average")), 10, 88, 233, DARK_TEXT);
            text(tr("share", detail.getString("share")), 10, 108, 233, DARK_TEXT);
            text(tr("window", data.getInt("ticks"), data.getString("total")), 10, 128, 233, DARK_SECONDARY);
        } else {
            text("#" + detail.getLong("freq") + " · " + status(detail) + " · " + grant(detail), 10, 47, 233, DARK_ACCENT);
            text(tr("seen", age(detail)) + (detail.contains("last") ? " · " + tr(detail.getString("last")) : ""),
                    10, 62, 233, DARK_SECONDARY);
            var owners = owners(detail);
            text(tr("owned", owners.size()), 10, 80, 233, DARK_TEXT);
            for (int i = 0; i < Math.min(4, owners.size()); i++) text(owners.get(i), 10, 94 + i * 12, 233, DARK_TEXT);
            if (owners.size() > 4 && over(7,78,234,66)) for (var owner : owners) tip(owner);
            String lock = detail.getString("lock");
            if (!lock.isBlank()) text(tr(lock), 10, 144, 233, DARK_WARNING);
            else if (!data.contains("phase")) button(114, 165, 134, tr("single"), () -> {
                selected.clear(); selected.add(detail.getInt("index")); back(); preview();
            });
        }
        button(6, 165, 98, tr("back"), this::back);
    }
}
