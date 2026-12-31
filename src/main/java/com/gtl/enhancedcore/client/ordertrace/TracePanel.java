package com.gtl.enhancedcore.client.ordertrace;

import static com.gtl.enhancedcore.common.ordertrace.TraceView.*;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import appeng.client.Point;
import appeng.client.gui.*;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.widgets.*;
import appeng.menu.me.crafting.*;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.gtl.enhancedcore.mixin.ordertrace.client.SelectionAccess;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.gtlcore.gtlcore.integration.ae2.crafting.CraftingDispatchReason;
import org.gtlcore.gtlcore.integration.ae2.graph.GraphPlanSummaryView;
import org.gtlcore.gtlcore.mixin.ae2.gui.WidgetContainerAccessor;

/** A local page of the original AE screen. No new menu, ingredients, world queries or recipe work. */
public final class TracePanel {
    public interface Host { TracePanel trace$panel(); }
    record Saved(UUID order, AEKey product, String query, int cpuScroll, int scroll, int detailScroll,
                 AEKey item, boolean list, boolean details, int step, AEKey stepItem, int parentScroll,
                 int listScroll, boolean fromList, long issue, Component edge) {}
    private record Hit(Rect2i area, Runnable click) {}
    private final AEBaseScreen<?> screen;
    private final WidgetContainerAccessor widgets;
    private final Font font = Minecraft.getInstance().font;
    private final List<Hit> hits = new ArrayList<>();
    private record MaterialHit(Rect2i area, AEKey key, long ref) {}
    private final List<MaterialHit> materials = new ArrayList<>();
    public Rect2i materialBounds() { return new Rect2i(screen.getGuiLeft() + left, screen.getGuiTop() + top, width, height); }
    public boolean materialAt(int x, int y) {
        var v = view();
        if (v == null) return false;
        for (var hit : materials) if (hit.area.contains(x - screen.getGuiLeft(), y - screen.getGuiTop()))
            return MaterialClient.order(hit.key, v, hit.ref);
        return false;
    }
    private final Map<AbstractWidget, Boolean> disabled = new IdentityHashMap<>();
    private final Map<Integer, Button> buttons = new HashMap<>();
    private final IconButton entry = new IconButton(button -> toggle()) {
        @Override protected Icon getIcon() { return open ? Icon.ARROW_LEFT : Icon.WRENCH; }
        @Override public List<Component> getTooltipMessage() {
            if (open) return List.of(Component.translatable("gui.back"));
            var v = view();
            if (v == null) return List.of(text("title"), text("unknown"));
            if (v.issues().isEmpty()) return List.of(text("title"), text(v.partial() ? "partial" : "none"));
            var lines = new ArrayList<Component>();
            lines.add(text("title"));
            var first = v.issues().getFirst();
            lines.add(first.severity() >= CHECK ? text("count", level(first.severity()), v.count()) : first.reason());
            if (first.severity() >= CHECK) lines.add(first.reason());
            if (v.partial()) lines.add(text("partial"));
            return lines;
        }
    };
    private TraceView latest;
    private int left = 9, top = 19, height = 137, width = 203;
    private int previousScroll, localScroll, listScroll, restoreScroll = -1;
    private int step = -1, parentScroll;
    private long chosen, selectedRef, expiry, lastClick;
    private boolean open, list, fromList;
    private int pendingCpu = -1;
    private UUID requested = NONE;
    private Component alert;
    private List<Component> hover;
    private int mx, my, normal, muted;
    private static final int LINE_START = 40;

    public TracePanel(AEBaseScreen<?> screen, WidgetContainer widgets) {
        this.screen = screen;
        this.widgets = (WidgetContainerAccessor)(Object)widgets;
    }
    public IconButton button() { return entry; }
    public boolean open() { return open; }
    boolean matches(long session) { return view() != null && latest.session() == session; }
    public void bounds(int x, int y, int rows) { left = x; top = y; height = rows * 23 - 1; }
    private Scrollbar bar(String name) { return (Scrollbar)widgets.gtlcore$getCompositeWidgets().get(name); }
    private EditBox search() { return (EditBox)widgets.gtlcore$getWidgets().get("cpuSearch"); }
    private TraceView view() {
        if (latest == null || latest.menu() != screen.getMenu().containerId) return null;
        if (screen.getMenu() instanceof CraftingStatusMenu s && s.getSelectedCpuSerial() != latest.selected()) return null;
        if (screen.getMenu() instanceof CraftConfirmMenu c && c.getPlan() instanceof GraphPlanSummaryView v
                && v.gtlcore$graphPlanId() != null && !v.gtlcore$graphPlanId().equals(latest.order())) return null;
        return latest;
    }

    void accept(TraceView v) {
        if (latest != null && (latest.session() > v.session()
                || latest.session() == v.session() && latest.revision() >= v.revision())) return;
        var old = latest;
        Line expanded = null;
        if (step >= 0 && root() != null && step < root().lines().size()) expanded = root().lines().get(step);
        latest = v;
        if (old != null && old.session() != v.session()) alert = null;
        if (pendingCpu != -1 && old != null && old.session() != v.session() && pendingCpu != v.selected())
            pendingCpu = -1;
        if (pendingCpu != -1 && v.selected() == pendingCpu) {
            pendingCpu = -1;
            if (requested.equals(v.order())) enter(null);
            else message(text("ended"));
        } else if (open && old != null && (!v.order().equals(old.order()) || v.session() != old.session())) {
            close();
            message(text("ended"));
        } else if (open && !list && selectedRef != 0 && (current() == null ||
                current().lines().stream().noneMatch(line -> line.ref() == selectedRef && line.actions() != 0))) {
            // A removed candidate must never silently redirect a pending action to the primary source.
            back();
            message(text("changed_target"));
        } else if (open && expanded != null && root() != null) {
            var rows = root().lines();
            int replacement = -1;
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                if (row.step().isEmpty() || !Objects.equals(expanded.icon(), row.icon())) continue;
                if (expanded.ref() != 0 ? expanded.ref() != row.ref() : !expanded.equals(row)) continue;
                if (replacement >= 0) { replacement = -1; break; }
                replacement = i;
            }
            if (replacement >= 0) step = replacement;
            else { back(); message(text("changed_target")); }
        }
        // A delta may arrive between the last rendered frame and a mouse event.
        // Keep that frame's hit targets until redraw for the same order. Capabilities
        // still belong to the previous visible target and are rechecked on the server.
        if (old == null || old.session() != v.session() || !old.order().equals(v.order())) hits.clear();
    }

    Saved save() {
        var current = root();
        return new Saved(latest.order(), latest.product(), search() == null ? "" : search().getValue(),
                bar("selectCpuScrollbar") == null ? 0 : bar("selectCpuScrollbar").getCurrentScroll(),
                previousScroll, localScroll, current == null ? null : current.item(), list, open,
                step, step >= 0 && current() != null ? current().item() : null, parentScroll, listScroll, fromList,
                chosen, step >= 0 && current() != null ? current.lines().get(step).detail() : null);
    }
    void resume(Saved saved) {
        if (search() != null) search().setValue(saved.query());
        if (bar("selectCpuScrollbar") != null) bar("selectCpuScrollbar").setCurrentScroll(saved.cpuScroll());
        restoreScroll = saved.scroll();
        previousScroll = saved.scroll();
        boolean rechecked = screen.getMenu() instanceof CraftConfirmMenu && latest != null
                && Objects.equals(saved.product(), latest.product());
        if (latest == null || !rechecked && !saved.order().equals(latest.order())) {
            message(text("ended"));
            return;
        }
        if (saved.details()) {
            var same = latest.issues().stream().filter(i -> saved.issue() < 0 ? i.id() == saved.issue()
                    : Objects.equals(i.item(), saved.item())).toList();
            if (same.size() == 1 && !saved.list()) {
                enter(same.getFirst());
                previousScroll = saved.scroll();
                localScroll = saved.detailScroll();
                if (saved.step() >= 0 && saved.step() < same.getFirst().lines().size()) {
                    var row = same.getFirst().lines().get(saved.step());
                    if (Objects.equals(row.icon(), saved.stepItem()) && Objects.equals(row.detail(), saved.edge())
                            && !row.step().isEmpty()) step = saved.step();
                }
                parentScroll = saved.parentScroll();
                listScroll = saved.listScroll();
                fromList = saved.fromList();
            } else if (!same.isEmpty()) enter(null);
            else message(text(rechecked ? "updated" : latest.severity() >= CHECK ? "changed_issue" : "resolved"));
        }
    }

    private Issue root() {
        var v = view();
        if (v != null) for (var issue : v.issues()) if (issue.id() == chosen) return issue;
        return null;
    }
    private Issue current() {
        var issue = root();
        if (issue == null || step < 0) return issue;
        if (step >= issue.lines().size()) return null;
        var line = issue.lines().get(step);
        if (line.step().isEmpty()) return null;
        return new Issue(chosen, NORMAL, line.icon(), line.text(),
                text(screen.getMenu() instanceof CraftConfirmMenu ? "step" : "batch_hint"), line.ref(),
                line.actions(), line.step(), List.of());
    }
    private List<Issue> choices() {
        var v = view();
        if (v == null) return List.of();
        if (v.severity() == NORMAL) return v.issues();
        return v.issues().stream().filter(Issue::marked).toList();
    }
    private void toggle() {
        if (open) back();
        else enter(null);
    }
    private void enter(Issue issue) {
        if (view() == null) return;
        var choices = choices();
        if (!open) previousScroll = bar("scrollbar").getCurrentScroll();
        fromList = open && list || issue == null && choices.size() > 1;
        if (open && list) listScroll = localScroll;
        open = true;
        list = issue == null && choices.size() > 1;
        if (issue == null && choices.size() == 1) issue = choices.getFirst();
        chosen = issue == null ? 0 : issue.id();
        step = -1;
        selectedRef = 0;
        localScroll = 0;
        alert = null;
        hits.clear();
        screen.setFocused(null);
    }
    boolean back() {
        if (!open) return false;
        if (step >= 0) {
            step = -1;
            localScroll = parentScroll;
            selectedRef = 0;
            alert = null;
            hits.clear();
        } else if (!list && fromList && choices().size() > 1) {
            list = true;
            selectedRef = 0;
            localScroll = listScroll;
            alert = null;
            hits.clear();
        } else close();
        return true;
    }
    private void close() {
        open = false;
        list = false;
        chosen = selectedRef = 0;
        step = -1;
        restoreScroll = previousScroll;
        disabled.forEach((w, a) -> w.active = a);
        disabled.clear();
        hits.clear();
        screen.setFocused(null);
        alert = null;
    }
    void message(Component message) { alert = message; expiry = System.nanoTime() + 4_000_000_000L; }

    public void prepare() {
        hits.clear();
        materials.clear();
        if (open && view() == null) close();
        if (restoreScroll >= 0 && !open) {
            bar("scrollbar").setCurrentScroll(restoreScroll);
            restoreScroll = -1;
        }
        if (alert != null && System.nanoTime() > expiry) alert = null;
        if (!open) return;
        for (var child : screen.children()) {
            if (child instanceof Button button && button != entry && button.getY() >= screen.getGuiTop() + top + height) {
                disabled.putIfAbsent(button, button.active);
                button.active = false;
                button.setFocused(false);
            }
        }
        var scroll = bar("scrollbar");
        var current = current();
        int size = list ? choices().size() : current == null ? 0 : current.lines().size();
        int rows = list ? (height + 1 - (latest.partial() ? 11 : 0)) / 23 : lineCount();
        scroll.setRange(0, Math.max(0, size - rows), 1);
        scroll.setCurrentScroll(localScroll);
        localScroll = scroll.getCurrentScroll();
    }

    private void mark(GuiGraphics g, int x, int y, int level) {
        int color = switch (level) { case BLOCKED -> 0xffb1261c; case CHECK -> 0xff945700; default -> 0xff14608a; };
        if (level == BLOCKED) {
            g.fill(x, y, x + 2, y + 5, color);
            g.fill(x, y + 6, x + 2, y + 8, color);
        } else if (level == CHECK) {
            g.fill(x, y + 1, x + 2, y + 7, color);
            g.fill(x - 1, y + 3, x + 3, y + 5, color);
        } else {
            g.renderOutline(x - 1, y + 1, 5, 6, color);
            g.fill(x + 1, y, x + 3, y + 2, color);
        }
    }
    public void cell(GuiGraphics g, AEKey key, int x, int y) {
        var v = view();
        if (v == null || key == null) return;
        materials.add(new MaterialHit(new Rect2i(x, y, 67, 22), key, 0));
        var issue = v.find(key);
        if (issue == null) return;
        mark(g, x + 3, y + 3, issue.severity());
        hits.add(new Hit(new Rect2i(x, y, 13, 15), () -> enter(issue)));
    }
    public List<Component> tooltip(List<Component> original, AEKey key) {
        var v = view();
        if (v == null || key == null) return original;
        original = new ArrayList<>(original);
        original.add(MaterialClient.hint());
        var issue = v.find(key);
        if (issue == null) {
            if (!v.graphRejection()) return original;
            var precise = new ArrayList<Component>(original);
            for (int i = 0; i < original.size(); i++) {
                var line = original.get(i);
                if (line.getContents() instanceof TranslatableContents t
                        && t.getKey().equals(CraftingDispatchReason.PROVIDER_REJECTED.translationKey()))
                    precise.set(i, text("other_rejection").setStyle(line.getStyle()));
            }
            return precise;
        }
        var result = new ArrayList<Component>();
        result.add(issue.reason().copy().withStyle(issue.severity() == BLOCKED ? ChatFormatting.RED : ChatFormatting.YELLOW));
        if (!issue.lines().isEmpty()) result.add(issue.lines().getFirst().text());
        result.add(issue.tip());
        var seen = new HashSet<String>();
        result.forEach(c -> seen.add(c.getString()));
        boolean refusal = issue.reason().getContents() instanceof TranslatableContents reason
                && reason.getKey().equals("gtl_enhancedcore.trace.refused");
        Component heading = null;
        for (var c : original) {
            String translation = c.getContents() instanceof TranslatableContents t ? t.getKey() : "";
            if (translation.equals(CraftingDispatchReason.HEADING_TRANSLATION_KEY)) {
                heading = c;
                continue;
            }
            if (issue.severity() == BLOCKED && translation.equals(CraftingDispatchReason.NOT_CHECKED_TRANSLATION_KEY)
                    || refusal && translation.equals(CraftingDispatchReason.PROVIDER_REJECTED.translationKey())) continue;
            if (!seen.add(c.getString())) continue;
            if (heading != null && translation.startsWith("gtlcore.ae2.crafting.dispatch_reason.")) {
                result.add(heading);
                heading = null;
            }
            result.add(c);
        }
        return result;
    }

    public boolean compactTitle() {
        if (!(screen.getMenu() instanceof CraftingStatusMenu)) return false;
        var widget = widgets.gtlcore$getCompositeWidgets().get("selectCpuList");
        if (!(widget instanceof CPUSelectionList) || !screen.getStyle().getText().containsKey("cpuListTitle")) return false;
        var bounds = widget.getBounds();
        return screen.getGuiLeft() + bounds.getX() + 8 < 51 && screen.getGuiTop() + bounds.getY() + 8 < 51;
    }
    private void cpus(GuiGraphics g) {
        if (!(screen.getMenu() instanceof CraftingStatusMenu menu)) return;
        var widget = widgets.gtlcore$getCompositeWidgets().get("selectCpuList");
        if (!(widget instanceof CPUSelectionList selector)) return;
        var bounds = widget.getBounds();
        if (compactTitle()) {
            var title = screen.getStyle().getText().get("cpuListTitle").getText();
            int right = bounds.getX() + bounds.getWidth() - 5;
            if (right + screen.getGuiLeft() - font.width(title) < 51) title = text("compact");
            g.drawString(font, title, right - font.width(title), bounds.getY() + 8, normal, false);
        }
        if (latest == null) return;
        var image = screen.getStyle().getImage("cpuListButton");
        int x = bounds.getX() + 9;
        int h = image.getSrcHeight();
        for (int y = bounds.getY() + 19; y + h <= bounds.getY() + bounds.getHeight(); y += h + 1) {
            var row = ((SelectionAccess)selector).trace$hit(new Point(x + 1, y + 1));
            if (row == null) continue;
            var summary = latest.cpus().get(row.serial());
            if (summary == null || summary.severity() == NORMAL || row.currentJob() == null
                    || !row.currentJob().what().equals(summary.product())) continue;
            mark(g, x + image.getSrcWidth() - 5, y + h - 11, summary.severity());
            hits.add(new Hit(new Rect2i(x + image.getSrcWidth() - 13, y + h - 15, 13, 15), () -> {
                if (row.serial() == menu.getSelectedCpuSerial()) enter(null);
                else {
                    if (open) close();
                    pendingCpu = row.serial();
                    requested = summary.order();
                    menu.selectCpu(row.serial());
                }
            }));
        }
    }

    public Component summary(CraftingStatusMenu.CraftingCpuListEntry row) {
        if (latest == null) return null;
        var s = latest.cpus().get(row.serial());
        return s == null || s.severity() == NORMAL || row.currentJob() == null
                || !row.currentJob().what().equals(s.product()) ? null : s.reason();
    }

    public boolean draw(GuiGraphics g, int x, int y) {
        mx = x; my = y;
        normal = screen.getStyle().getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        muted = screen.getStyle().getColor(PaletteColor.MUTED_TEXT_COLOR).toARGB();
        cpus(g);
        if (!open) return false;
        hover = null;
        int start = left + 5;
        var background = screen.getStyle().getBackground();
        if (background != null) background.copy().src(background.getSrcX() + left + 1,
                background.getSrcY() + top + 1, 4, 4).dest(left, top, width, height).blit(g);
        var v = view();
        if (v == null) return false;
        var issue = current();
        if (list) {
            int y0 = top;
            var options = choices();
            for (int i = localScroll; i < options.size() && y0 + 22 <= top + height - (v.partial() ? 11 : 0); i++, y0 += 23) {
                var choice = options.get(i);
                var area = new Rect2i(left, y0, width, 22);
                if (area.contains(x, y)) {
                    g.fill(left, y0, left + width, y0 + 22, 0x50ffffff);
                    hover = List.of(choice.reason(), choice.tip());
                }
                if (choice.marked()) mark(g, start, y0 + 7, choice.severity());
                icon(g, choice.item(), start + 7, y0 + 3);
                label(g, choice.item() == null ? level(choice.severity()) : choice.item().getDisplayName(),
                        start + 27, y0 + 2, width - 46, normal);
                label(g, choice.reason(), start + 27, y0 + 12, width - 46, muted);
                Icon.ARROW_RIGHT.getBlitter().dest(left + width - 18, y0 + 3).blit(g);
                hits.add(new Hit(area, () -> enter(choice)));
            }
        } else if (issue == null) {
            label(g, text(v.partial() ? "unknown" : chosen == 0 ? "none" : v.severity() >= CHECK ? "changed_issue" : "resolved"),
                    start, top + 8, width - 10, normal);
            label(g, text("back_hint"), start, top + 24, width - 10, muted);
        } else {
            int flags = issue.actions();
            long ref = issue.ref();
            for (var line : issue.lines()) if (selectedRef != 0 && selectedRef == line.ref()) {
                ref = line.ref();
                flags = line.actions();
                break;
            }
            icon(g, issue.item(), start, top + 5);
            int summaryWidth = width - 66;
            if (issue.item() != null) {
                var label = com.gtl.enhancedcore.common.materialtrace.MaterialView.tr("where");
                int dx = left + width - 48 - font.width(label);
                var area = new Rect2i(dx - 2, top + 1, font.width(label) + 6, 13);
                if (area.contains(x, y)) {
                    g.fill(dx - 2, top + 1, dx + font.width(label) + 4, top + 14, 0x60ffffff);
                    hover = List.of(MaterialClient.hint());
                }
                g.drawString(font, label, dx, top + 4, 0xff126184, false);
                long branch = ref;
                hits.add(new Hit(area, () -> MaterialClient.order(issue.item(), v, branch)));
                materials.add(new MaterialHit(new Rect2i(start, top, width - 51, 16), issue.item(), branch));
                summaryWidth = dx - start - 25;
            }
            label(g, issue.item() == null ? text("title") : issue.item().getDisplayName(), start + 21, top + 4, summaryWidth, normal);
            if (issue.severity() != NORMAL) {
                int sx = left + width - 7 - font.width(level(issue.severity()));
                mark(g, sx - 6, top + 4, issue.severity());
                label(g, level(issue.severity()), sx, top + 4, width, normal);
            }
            label(g, issue.reason(), start + 21, top + 16, width - 33, normal);
            label(g, alert != null ? alert : issue.tip(), start, top + 29, width - 10,
                    alert == null ? muted : 0xff98251e);
            int y0 = top + LINE_START;
            boolean chooseTarget = issue.lines().stream().anyMatch(line -> line.actions() != 0 && line.ref() != issue.ref());
            int end = Math.min(issue.lines().size(), localScroll + lineCount());
            for (int i = localScroll; i < end; i++, y0 += 17) {
                var line = issue.lines().get(i);
                var area = new Rect2i(left + 2, y0, width - 4, 17);
                boolean hot = area.contains(x, y);
                boolean expand = !line.step().isEmpty();
                boolean action = expand || chooseTarget && line.ref() != 0 && line.actions() != 0;
                if (hot && (action || line.detail() != null) || action && !expand && ref == line.ref())
                    g.fill(left + 2, y0, left + width - 2, y0 + 17, hot ? 0x60ffffff : 0x25008cac);
                if (line.icon() != null) {
                    icon(g, line.icon(), start, y0);
                    materials.add(new MaterialHit(area, line.icon(), line.ref() != 0 ? line.ref() : ref));
                }
                int dx = line.icon() == null ? 0 : 21;
                label(g, line.text(), start + dx, y0 + 4, width - dx - (action ? 27 : 10), normal);
                if (action) {
                    Icon.ARROW_RIGHT.getBlitter().dest(left + width - 18, y0).blit(g);
                    int index = i;
                    hits.add(new Hit(area, () -> {
                        var current = current();
                        if (current == null || index >= current.lines().size()
                                || !sameTarget(line, current.lines().get(index))) {
                            message(text("changed_target"));
                            hits.clear();
                            return;
                        }
                        if (expand) { step = index; parentScroll = localScroll; localScroll = 0; selectedRef = 0; }
                        else selectedRef = line.ref();
                        alert = null;
                        hits.clear();
                    }));
                }
                if (hot && line.detail() != null) hover = List.of(line.text(), line.detail());
            }
            actions(g, flags, ref);
        }
        if (v.partial()) label(g, text("partial"), start, top + height - 10, width - 10, normal);
        if (hover != null) screen.drawTooltipWithHeader(g, mx, my, hover);
        return true;
    }

    private int lineCount() {
        var issue = current();
        boolean controls = issue != null && (issue.actions() != 0 || issue.lines().stream().anyMatch(l -> l.actions() != 0));
        return Math.max(1, (height - LINE_START - (controls ? 23 : 0)
                - (latest != null && latest.partial() ? 11 : 0)) / 17);
    }
    private static boolean sameTarget(Line shown, Line live) {
        if (shown.ref() == 0) return shown.equals(live);
        return shown.ref() == live.ref() && shown.actions() == live.actions()
                && Objects.equals(shown.icon(), live.icon()) && shown.step().isEmpty() == live.step().isEmpty();
    }
    private void actions(GuiGraphics g, int flags, long ref) {
        int count = Integer.bitCount(flags & (CONTROL | PATTERN | TRAVEL));
        if (count == 0) return;
        int w = Math.min(88, (width - 8 - 4 * (count - 1)) / count);
        int x = left + (width - (w + 4) * count + 4) / 2;
        int y = top + height - 22 - (latest.partial() ? 11 : 0);
        for (int action : new int[]{CONTROL, PATTERN, TRAVEL}) {
            if ((flags & action) == 0) continue;
            String id = action == CONTROL ? "control" : action == PATTERN ? ((flags & PROVIDER) != 0 ? "provider" : "pattern")
                    : (flags & TO_SOURCE) != 0 ? "travel_source" : "travel";
            var b = buttons.computeIfAbsent(action, a -> Button.builder(Component.empty(), ignored -> {}).build());
            b.setX(x); b.setY(y); b.setWidth(w); b.setHeight(20);
            b.setMessage(text(id));
            b.render(g, mx, my, 0);
            if (b.isMouseOver(mx, my)) hover = List.of(text(id), text(id.equals("provider") ? "provider_hint_open" : id + "_hint"));
            hits.add(new Hit(new Rect2i(x, y, w, 20), () -> {
                if (view() != null && System.nanoTime() - lastClick > 240_000_000L) {
                    lastClick = System.nanoTime();
                    TraceNetwork.request(latest.menu(), latest.session(), ref, action);
                }
            }));
            x += w + 4;
        }
    }

    private void label(GuiGraphics g, Component text, int x, int y, int max, int color) {
        var value = text.getString();
        if (font.width(value) > max) {
            if (mx >= x && mx <= x + max && my >= y - 2 && my < y + 11) hover = List.of(text);
            value = font.plainSubstrByWidth(value, Math.max(0, max - font.width("..."))) + "...";
        }
        g.drawString(font, value, x, y, color, false);
    }
    private void icon(GuiGraphics g, AEKey key, int x, int y) {
        if (key == null) return;
        AEKeyRendering.drawInGui(Minecraft.getInstance(), g, x, y, key);
        if (mx >= x && mx < x + 16 && my >= y && my < y + 16) hover = AEKeyRendering.getTooltip(key);
    }

    void failure(AEBaseScreen<?> error, GuiGraphics g, int x, int y) {
        var v = latest;
        if (v == null || v.product() == null || v.issues().isEmpty() || error.getMenu().containerId != v.menu()) return;
        var first = v.issues().getFirst();
        if (!(first.reason().getContents() instanceof TranslatableContents t)
                || !(error.getMenu() instanceof org.gtlcore.gtlcore.integration.ae2.graph.GraphPlanMenu plan)
                || !t.getKey().equals(plan.gtlcore$planningFailure())) return;
        var title = error.getStyle().getText().get("errorText");
        if (title == null || font.split(first.reason(), Math.max(1, title.getMaxWidth())).size() > 2) return;
        int dx = error.getGuiLeft() + 10, dy = error.getGuiTop() + error.getYSize() - 51;
        mx = x; my = y; hover = null;
        icon(g, v.product(), dx, dy + 2);
        label(g, v.product().getDisplayName(), dx + 22, dy, error.getXSize() - 42,
                error.getStyle().getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
        label(g, first.tip(), dx + 22, dy + 11, error.getXSize() - 42,
                error.getStyle().getColor(PaletteColor.MUTED_TEXT_COLOR).toARGB());
        if (hover != null) error.drawTooltipWithHeader(g, x, y, hover);
    }

    void badge(GuiGraphics g) {
        if (open || !entry.visible) return;
        var v = view();
        if (v != null && v.severity() > NORMAL) {
            int x = entry.getX(), y = entry.getY();
            mark(g, x + 1, y + 1, v.severity());
            if (v.severity() >= CHECK) {
                String n = v.count() > 99 ? "99+" : Integer.toString(v.count());
                g.drawString(font, n, x + 16 - font.width(n), y + 9, 0xffffffff, true);
            }
        }
        if (alert != null) screen.drawTooltipWithHeader(g, entry.getX(), entry.getY(), List.of(alert));
    }
    boolean press(int x, int y, int button) {
        if (open) for (var widget : disabled.keySet()) {
            int dx = x + screen.getGuiLeft() - widget.getX(), dy = y + screen.getGuiTop() - widget.getY();
            if (dx >= 0 && dx < widget.getWidth() && dy >= 0 && dy < widget.getHeight()) return true;
        }
        if (button == 0 && !Screen.hasShiftDown() && !Screen.hasControlDown() && !Screen.hasAltDown()) {
            for (var hit : hits) if (hit.area.contains(x, y)) { hit.click.run(); return true; }
        }
        return open && x >= left && y >= top && x < left + width && y < top + height;
    }
    void scrolled() { if (open) localScroll = bar("scrollbar").getCurrentScroll(); }
    boolean wheel(int x, int y, double delta) {
        if (!open) return false;
        if ((x < left || x >= left + width || y < top || y >= top + height)
                && !bar("scrollbar").getBounds().contains(x, y)) return false;
        bar("scrollbar").onMouseWheel(new Point(x, y), delta);
        scrolled();
        return true;
    }
}
