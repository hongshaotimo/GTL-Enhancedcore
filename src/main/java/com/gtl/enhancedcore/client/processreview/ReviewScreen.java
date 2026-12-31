package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.client.processreview.ReviewFace.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import appeng.client.gui.Icon;
import com.gtl.enhancedcore.client.search.PhoneticSearchMatcher;
import com.gtl.enhancedcore.common.data.GTLEnhancedcoreItems;
import com.gtl.enhancedcore.common.processreview.ReviewNetwork;
import com.gtl.enhancedcore.common.processreview.FillData;
import com.gtl.enhancedcore.common.processreview.CatalystData;
import com.gtl.enhancedcore.common.processreview.RetireData;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/** The terminal remains in hand. Only the separate confirmation pane can request a write. */
public final class ReviewScreen extends Screen {
    private enum Tab {
        ALL, COMPARE, INVALID, REVIEW, DUPLICATE;
        boolean accepts(Row row) {
            return switch (this) {
                case ALL -> true;
                case COMPARE -> row.choices() > 0;
                case INVALID -> row.state().invalid();
                case REVIEW -> row.state().review();
                case DUPLICATE -> row.copies() > 1;
            };
        }
        String key() { return name().toLowerCase(Locale.ROOT); }
    }
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) { return mx >= x && my >= y && mx < x+w && my < y+h; }
    }
    private record Entry(Row row, String name, String source, PhoneticSearchMatcher.SearchText search) {}
    private final List<Hit> hits = new ArrayList<>();
    private final List<Entry> rows = new ArrayList<>(), visible = new ArrayList<>();
    private final int[] counts = new int[Tab.values().length];
    final ReviewFace face = new ReviewFace();
    int left, top, w, h, mx, my;
    private int tickCount, listScroll, capacity, dragOffset = -1, lastScrollTop, lastScrollHeight, lastThumbHeight;
    private int group = -1;
    private EditBox search;
    private Report report;
    private String query = "";
    private Tab tab = Tab.ALL;
    private List<Component> tooltip = List.of();
    private ComparePane compare;
    private CatalystPane catalyst;
    FillPane fill;
    RetirePane retirement;
    private boolean afterFill;
    private boolean catalystsOnly;
    private boolean waitForPointer;
    private int quietX, quietY;
    private static final int ROW_H = 26, LIST_Y = 69;

    private ReviewScreen(Report initial) {
        super(Component.translatable("item.gtl_enhancedcore.me_process_terminal"));
        report = initial;
    }

    public static void receive(Report v) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (v.open()) mc.setScreen(new ReviewScreen(v));
        if (mc.screen instanceof ReviewScreen s && v.session() >= s.report.session()) s.update(v);
    }

    public static void receive(Detail v) {
        if (Minecraft.getInstance().screen instanceof ReviewScreen s && s.report.session() == v.session()
                && s.compare != null && s.compare.row.index() == v.index() && v.choice() == s.compare.choice)
            s.compare.load(v);
    }

    public static void receive(FillData.Update update) {
        if (Minecraft.getInstance().screen instanceof ReviewScreen s && s.report.session() == update.session()
                && s.fill != null) s.fill.update(update);
    }

    public static void receive(CatalystData.Update update) {
        if (Minecraft.getInstance().screen instanceof ReviewScreen s && s.session()==update.session()
                && s.catalyst!=null) s.catalyst.update(update);
    }

    public static void receive(RetireData.Update update) {
        if (Minecraft.getInstance().screen instanceof ReviewScreen s && s.report.session()==update.session()
                && s.retirement!=null) s.retirement.update(update);
    }

    private void update(Report v) {
        if (v.session() != report.session() || v.phase().ordinal() > Phase.READY.ordinal()) {
            rows.clear(); visible.clear(); Arrays.fill(counts, 0);
            fill = null; retirement = null; catalyst=null; listScroll = 0; group = -1; back(); hits.clear();
            if (v.phase().ordinal()>Phase.READY.ordinal()) afterFill=false;
        }
        report = v;
        for (var row : v.rows()) {
            String name = face.name(row.icon()), source = face.provider(row);
            var text = PhoneticSearchMatcher.prepare(name + " " + row.icon().id() + " " + source + " "
                    + row.pos().toShortString() + " " + row.dimension() + " " + row.provider());
            rows.add(new Entry(row, name, source, text));
        }
        if (v.phase() == Phase.READY) {
            filter();
            if (afterFill) { afterFill=false; startRetirement(); }
        }
    }

    @Override protected void init() {
        w = Math.min(436, width - 12);
        capacity = Math.max(1, Math.min(9, (height - 100) / ROW_H));
        h = 92 + ROW_H * capacity;
        left = (width-w)/2; top = (height-h)/2;
        search = addRenderableWidget(new EditBox(font, left+26, top+30, w-165, 12, tr("search")));
        search.setBordered(false); search.setTextColor(0xfff7f7f7); search.setMaxLength(96);
        search.setValue(query);
        search.setResponder(text -> {
            query = text;
            if (retirement!=null) retirement.refilter();
            else if (fill == null) { listScroll = 0; filter(); }
            else fill.refilter();
        });
        search.visible = catalyst == null && compare == null && fill == null && retirement == null;
        hits.clear(); dragOffset = -1;
        quietTooltips();
        clampList();
    }

    private void filter() {
        visible.clear();
        Arrays.fill(counts, 0);
        var match = PhoneticSearchMatcher.compile(query);
        for (var entry : rows) {
            if (catalystsOnly && entry.row.catalysts()==0 || !match.matches(entry.search)) continue;
            for (var type : Tab.values()) if (type.accepts(entry.row)) counts[type.ordinal()]++;
            if (tab.accepts(entry.row) && (group < 0 || group == entry.row.group())) visible.add(entry);
        }
        if (tab == Tab.DUPLICATE) visible.sort(Comparator.comparingInt(r -> r.row.group()));
        clampList();
    }

    private void clampList() { listScroll = Math.min(Math.max(0, listScroll), Math.max(0, visible.size()-capacity)); }

    private void select(Tab type) {
        group = -1; tab = type; listScroll = 0; filter();
    }
    void copies(Row row) {
        back();
        catalystsOnly = false;
        search.setValue("");
        tab = Tab.DUPLICATE;
        group = row.group();
        listScroll = 0;
        filter();
    }

    void request(Action action, int index, int choice) {
        ReviewNetwork.send(new Request(report.session(), action, index, choice));
    }

    Row row(int index) { return rows.get(index).row; }
    long session() { return report.session(); }
    String targetName() { return face.item(report.target()); }
    String query() { return query; }
    boolean matches(int index, PhoneticSearchMatcher match, boolean fixed) {
        Entry entry = rows.get(index);
        return (!catalystsOnly || fixed || entry.row.catalysts()>0) && match.matches(entry.search);
    }
    void hit(int x, int y, int w, int h, Runnable action) { hits.add(new Hit(x,y,w,h,action)); }
    private void startFill() {
        setFocused(null);
        search.visible = false;
        hits.clear();
        fill = new FillPane(this);
        fill.open(0);
    }
    void finishFill(boolean refresh) {
        fill = null;
        back();
        filter();
        if (refresh) request(Action.REFRESH, 0, 0);
    }

    boolean targeted() { return !report.target().isEmpty(); }
    void reviewAfterFill() {
        afterFill=true;
        finishFill(true);
    }
    private void startRetirement() {
        setFocused(null); hits.clear(); search.visible=false;
        retirement=new RetirePane(this);
        retirement.open(!targeted());
    }
    void finishRetirement(boolean refresh) {
        retirement=null; back(); filter();
        if (refresh) request(Action.REFRESH,0,0);
    }

    private void inspect(Row row) { inspect(row, 0); }
    void inspect(Row row, int choice) {
        setFocused(null);
        search.visible = false;
        hits.clear();
        compare = new ComparePane(this, row);
        if (retirement!=null) {
            compare.choice=choice;
            request(Action.ROUTE_DETAIL,row.index(),choice);
        } else compare.choose(choice);
    }
    String boundPosition() {
        if (report==null || report.anchor()==null || minecraft==null || minecraft.level==null) return "";
        return minecraft.level.dimension().location()+"  "+report.anchor().toShortString();
    }
    void openCatalyst(CatalystData.Op op,long token,int row) {
        setFocused(null); hits.clear(); search.visible=false;
        quietTooltips(); dragOffset=-1;
        catalyst=new CatalystPane(this,op,token,row);
        catalyst.open();
    }
    void closeCatalyst(boolean refresh) {
        catalyst=null; hits.clear(); quietTooltips(); dragOffset=-1;
        if (refresh && fill==null) { back(); request(Action.REFRESH,0,0); }
        search.visible=compare==null && fill==null && retirement==null;
    }
    void back() {
        quietTooltips();
        compare = null;
        hits.clear();
        if (search != null) search.visible = fill == null && retirement == null;
        dragOffset = -1;
    }
    @Override public void onClose() {
        if (catalyst!=null) closeCatalyst(catalyst.wrote);
        else if (compare != null) back();
        else if (retirement != null) retirement.back();
        else if (fill != null) fill.back();
        else super.onClose();
    }
    @Override public void removed() {
        if (minecraft != null && minecraft.getConnection() != null) request(Action.CLOSE, 0, 0);
        super.removed();
    }
    @Override public void tick() {
        search.tick();
        if (++tickCount % 80 == 0) request(Action.PING, 0, 0);
    }
    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean keyPressed(int key, int code, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        if (search.isFocused() && search.visible) {
            if (key == GLFW.GLFW_KEY_ENTER) { setFocused(null); return true; }
            return super.keyPressed(key, code, mods);
        }
        if (minecraft.options.keyInventory.matches(key, code)) { onClose(); return true; }
        if (catalyst!=null) {
            if (key==GLFW.GLFW_KEY_UP || key==GLFW.GLFW_KEY_DOWN) scroll(key==GLFW.GLFW_KEY_DOWN?1:-1);
            return true;
        }
        if (compare != null && (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_LEFT)) {
            compare.move(key == GLFW.GLFW_KEY_RIGHT ? 1 : -1); return true;
        }
        if (compare != null && (key == GLFW.GLFW_KEY_HOME || key == GLFW.GLFW_KEY_END)) {
            if (fill != null && fill.confirming()) return true;
            compare.choose(key == GLFW.GLFW_KEY_HOME ? 0 : compare.row.choices()-1); return true;
        }
        if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_UP) {
            scroll(key == GLFW.GLFW_KEY_DOWN ? 1 : -1); return true;
        }
        return super.keyPressed(key, code, mods);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (search.visible && x >= search.getX()-19 && x < search.getX()+search.getWidth()+5
                && y >= search.getY()-4 && y < search.getY()+14) {
            if (button == 1) search.setValue("");
            setFocused(search); search.setFocused(true);
            if (button == 0) search.mouseClicked(x, y, button);
            return true;
        }
        setFocused(null);
        if (button == 0 && x >= left+w-20 && x < left+w-7 && y >= lastScrollTop
                && y < lastScrollTop+lastScrollHeight && lastThumbHeight > 0) {
            int thumbY = lastScrollTop + thumbOffset();
            dragOffset = y >= thumbY && y < thumbY+lastThumbHeight ? (int)y-thumbY : lastThumbHeight/2;
            drag(y); return true;
        }
        if (button == 0) for (Hit hit : hits) if (hit.contains(x, y)) { hit.action.run(); return true; }
        if (button == 1 && catalyst!=null) { onClose(); return true; }
        if (button == 1 && compare != null) { back(); return true; }
        if (button == 1 && retirement != null) { retirement.back(); return true; }
        if (button == 1 && fill != null) { fill.back(); return true; }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        dragOffset = -1;
        return super.mouseReleased(x, y, button);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0 && dragOffset >= 0) { drag(y); return true; }
        return super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseScrolled(double x, double y, double delta) {
        if (x >= left && x < left+w && y >= top && y < top+h) { scroll(delta > 0 ? -1 : 1); return true; }
        return super.mouseScrolled(x, y, delta);
    }

    private int maxScroll() {
        if (catalyst!=null) return catalyst.maxScroll();
        if (compare != null) return compare.maxScroll();
        if (retirement!=null) return retirement.maxScroll();
        return fill == null ? Math.max(0, visible.size()-capacity) : fill.maxScroll();
    }
    private int scrollPos() {
        if (catalyst!=null) return catalyst.scroll;
        if (compare==null && retirement!=null) return retirement.scroll;
        return compare != null ? compare.scroll : fill == null ? listScroll : fill.scroll;
    }
    private void scroll(int dy) {
        if (catalyst!=null) catalyst.scroll=Math.max(0,Math.min(maxScroll(),catalyst.scroll+dy));
        else if (compare==null && retirement!=null) retirement.scroll=Math.max(0,Math.min(maxScroll(),retirement.scroll+dy));
        else if (compare == null && fill != null) fill.scroll = Math.max(0, Math.min(maxScroll(), fill.scroll+dy));
        else if (compare == null) { listScroll += dy; clampList(); }
        else compare.scroll = Math.max(0, Math.min(maxScroll(), compare.scroll+dy));
    }
    private void drag(double y) {
        int to = (int)Math.round((y-lastScrollTop-dragOffset)*maxScroll()/Math.max(1, lastScrollHeight-lastThumbHeight));
        scroll(to - scrollPos());
    }
    private int thumbOffset() {
        return (int)((long)(lastScrollHeight-lastThumbHeight)*scrollPos()/Math.max(1, maxScroll()));
    }
    void bar(GuiGraphics g, int y, int size, int lines) {
        lastScrollTop = y; lastScrollHeight = size;
        int x = left+w-20;
        box(g, x, y, 13, size, DARK, true);
        if (maxScroll() <= 0) { lastThumbHeight = 0; return; }
        lastThumbHeight = Math.max(15, (int)((long)size * lines/(lines+maxScroll())));
        int thumbY = y+thumbOffset();
        box(g, x+1, thumbY+1, 11, lastThumbHeight-2, over(x, y, 13, size) ? HOVER : CLOUD, false);
        for (int i = -2; i <= 2; i += 2) {
            int ry = thumbY+lastThumbHeight/2+i;
            g.fill(x+3, ry, x+9, ry+1, DARK);
        }
    }
    boolean over(int x, int y, int width, int height) { return mx >= x && my >= y && mx < x+width && my < y+height; }
    // The game centers the cursor on open. Don't cover the new content until the player points at something.
    void quietTooltips() { waitForPointer = true; quietX = Integer.MIN_VALUE; }
    void tip(Component... lines) { tooltip = Arrays.asList(lines); }
    void button(GuiGraphics g, int x, int y, int width, String name, Icon icon, boolean selected, boolean enabled,
                Component hint, Runnable action) {
        boolean hover = over(x, y, width, 18);
        box(g, x, y, width, 18, !enabled ? 0xffb7b7b7 : hover ? HOVER : selected ? SELECT : CLOUD, selected);
        if (selected) g.fill(x+2, y+15, x+width-2, y+17, TEAL);
        if (icon != null) glyph(g, icon, x+1, y+1);
        if (!name.isEmpty()) {
            int inset = icon == null ? 2 : 18;
            center(g, font, name, x+inset, y+5, width-inset-2, enabled ? INK : 0xff777777);
        }
        if (enabled) hits.add(new Hit(x, y, width, 18, action));
        if (hover) tip(hint);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        mx = mouseX; my = mouseY;
        if (waitForPointer) {
            if (quietX==Integer.MIN_VALUE) { quietX=mx; quietY=my; }
            else if (mx!=quietX || my!=quietY) waitForPointer=false;
        }
        hits.clear(); tooltip = List.of(); lastThumbHeight = 0;
        renderBackground(g);
        panel(g, left, top, w, h);
        search.visible = false;
        if (catalyst!=null) catalyst.draw(g,font);
        else if (compare != null) compare.draw(g, font);
        else if (retirement!=null) retirement.draw(g,font);
        else if (fill != null) fill.draw(g, font);
        else list(g);
        super.render(g, mouseX, mouseY, partial);
        if (!tooltip.isEmpty() && (!waitForPointer || hasShiftDown())) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (var line : tooltip) lines.addAll(font.split(line, Math.min(276, width-34)));
            g.renderTooltip(font, lines, mouseX, mouseY);
        }
    }

    void searchBar(GuiGraphics g, int x, int y, int width, int filterWidth) {
        search.visible = true;
        search.setX(x+19);
        search.setY(y+4);
        if (search.getWidth()!=width-24) {
            search.setWidth(width-24);
            search.setCursorPosition(search.getCursorPosition());
        }
        box(g,x,y,width,18,search.isFocused() ? 0xff343e47 : 0xff505963,true);
        magnifier(g,x+2,y+1);
        if (query.isEmpty() && !search.isFocused()) {
            var prompt = tr(width < 119 ? "fill.search" : "search");
            label(g,font,prompt.getString(),x+20,y+5,width-24,0xffecf0f5);
        }
        if (over(x,y,18,18)) tip(tr("search"),tr("search.tip"));
        button(g,x+width+3,y,filterWidth,filterWidth==18?"":tr("filter.catalyst").getString(),Icon.LOCKED,
                catalystsOnly,true,tr(catalystsOnly ? "filter.clear" : "filter.only"),() -> {
                    group = -1; listScroll = 0; catalystsOnly = !catalystsOnly;
                    if (retirement!=null) retirement.refilter();
                    else if (fill == null) filter(); else fill.refilter();
                });
    }

    private void list(GuiGraphics g) {
        g.renderItem(GTLEnhancedcoreItems.PROCESS_TERMINAL.get().getDefaultInstance(), left+7, top+6);
        boolean targeted = !report.target().isEmpty();
        label(g, font, title.getString(), left+26, top+10, w-(targeted ? 221 : 154), INK);
        if (targeted) button(g,left+w-194,top+5,65,tr("fill.open").getString(),Icon.ARROW_DOWN,
                false,report.phase()==Phase.READY,tr("fill.open.hint"),this::startFill);
        String scope = report.target().isEmpty() ? tr("network").getString() : face.item(report.target());
        int targetX = left+w-127;
        button(g, targetX, top+5, 100, scope, Icon.ACCESS_READ, !report.target().isEmpty(), true,
                report.target().isEmpty() ? tr("item.read") : tr("all.hint", scope), () -> request(Action.ALL, 0, 0));
        button(g, left+w-25, top+5, 18, "", Icon.CLEAR, false, true, tr("close"), this::onClose);
        searchBar(g,left+7,top+26,w-141,59);
        button(g, left+w-69, top+26, 62, tr("refresh").getString(), Icon.SCHEDULING_ROUND_ROBIN, false,
                true, tr("refresh.hint"), () -> request(Action.REFRESH, 0, 0));
        for (Tab t : Tab.values()) {
            int x = left+7 + (w-13)*t.ordinal()/5;
            int end = left+7 + (w-13)*(t.ordinal()+1)/5;
            int n = counts[t.ordinal()];
            String text = tr("tab."+t.key()).getString();
            String full = text + " " + n;
            button(g, x, top+47, end-x-1, font.width(full) <= end-x-5 ? full : text, null, t == tab, true,
                    tr("tab."+t.key()+".hint", n), () -> select(t));
        }
        int y = top + LIST_Y, body = ROW_H * capacity;
        box(g, left+7, y-1, w-29, body+2, PAPER, true);
        if (report.phase() == Phase.READY) {
            for (int i = 0; i < capacity && listScroll+i < visible.size(); i++)
                drawEntry(g, visible.get(listScroll+i), y+i*ROW_H, i);
            if (visible.isEmpty()) center(g, font, tr("none").getString(), left+10, y+body/2-4, w-36, SUB);
        } else {
            String phase = report.phase().name().toLowerCase(Locale.ROOT);
            int middle = y + body/2;
            var info = tr("phase."+phase, report.progress(), report.phase()==Phase.SCAN ? report.providers() : report.count());
            List<FormattedCharSequence> words = font.split(info, w-66);
            int ty = middle - words.size()*6 - 4;
            for (var line : words) {
                g.drawString(font, line, left+(w-14-font.width(line))/2, ty, INK, false);
                ty += 12;
            }
            if (report.phase().ordinal() < Phase.READY.ordinal()) {
                int track = Math.min(170, w-62), x = left + (w-track-14)/2;
                box(g,x,ty+6,track,6,DARK,true);
                int active = (int)(Math.abs((tickCount%80)-40)*(track-26)/40.0);
                g.fill(x+active+1, ty+7, x+active+25,ty+11,0xff5dbbcb);
            }
        }
        bar(g, y-1, body+2, capacity);
        int foot = top+h-16;
        String totals = tr("totals", report.providers(), report.count()).getString();
        if (report.skipped() > 0) totals += "  " + tr("skipped", report.skipped()).getString();
        if (group >= 0) {
            button(g,left+7,foot-5,115,tr("ungroup").getString(),Icon.ARROW_LEFT,false,true,tr("ungroup"),()->select(Tab.DUPLICATE));
        } else {
            int space=report.phase()==Phase.READY?w-229:w-108;
            label(g, font, totals, left+9, foot, space, SUB);
            if (over(left+7, foot-4, space, 16)) tip(tr("network.at", report.anchor()==null ? "—" : report.anchor().toShortString()),
                    tr("scope"), Component.literal(totals));
        }
        if (group<0 && (report.phase()==Phase.READY || report.phase()==Phase.EMPTY))
            button(g,left+w-(report.phase()==Phase.READY?218:66),foot-5,59,tr("supply.buffer").getString(),
                    null,false,true,tr("supply.buffer.hint"),()->openCatalyst(CatalystData.Op.BUFFER,0,-1));
        if (report.phase() == Phase.READY) {
            button(g,left+w-93,foot-5,86,tr(targeted?"retire.open":"retire.history").getString(),
                    Icon.SCHEDULING_ROUND_ROBIN,false,true,tr(targeted?"retire.open.hint":"retire.history.hint"),this::startRetirement);
            String page = (visible.isEmpty() ? 0 : listScroll+1) + "–" + Math.min(visible.size(), listScroll+capacity)
                    + " / " + visible.size();
            label(g,font,page,left+w-98-Math.min(58,font.width(page)),foot,58,TEAL);
        }
    }

    private void drawEntry(GuiGraphics g, Entry entry, int y, int i) {
        Row row = entry.row();
        int x = left+8, right = left+w-23, rw = right-x;
        boolean hover = over(x, y, rw, ROW_H);
        g.fill(x, y, right, y+ROW_H, hover ? HOVER : i%2 == 0 ? 0xffe8e8e8 : 0xffdadada);
        g.fill(x, y+ROW_H-1, right, y+ROW_H, 0xffbdbdbd);
        int color = color(row.state());
        g.fill(x, y, x+2, y+ROW_H-1, color);
        face.slot(g, row.icon(), x+5, y+4);
        int statusW = w >= 370 ? 76 : 66;
        int statusX = right - statusW - 19;
        String state = tr("state."+row.state().key()).getString();
        String qty = row.amount() == 0 ? "" : quantity(row.icon(), BigInteger.valueOf(row.amount()));
        int catalystWidth = w>=370 ? 68 : 35;
        int max = statusX - x - 33;
        int catalystX = statusX - catalystWidth;
        if (row.catalysts() > 0) {
            max -= catalystWidth;
            box(g,catalystX,y+4,18,18,0xff846e9e,true);
            glyph(g, Icon.LOCKED, catalystX+1, y+5);
            String count = w>=370 ? tr("catalysts",row.catalysts()).getString() : Integer.toString(row.catalysts());
            label(g, font, count, catalystX+21, y+9, catalystWidth-22, PURPLE);
        }
        int productWidth = Math.max(max/2, max - font.width(qty)-5);
        label(g, font, entry.name, x+28, y+3, productWidth, INK);
        int qx = Math.min(font.width(entry.name), productWidth)+5;
        label(g, font, qty, x+28+qx, y+3, max-qx, TEAL);
        String slot = tr("slot", row.slot()+1).getString();
        String location = entry.source+"  ·  "+slot;
        String full = location + "  ·  " + row.pos().toShortString();
        label(g, font, font.width(full)<=max ? full : location, x+28, y+14, max, SUB);
        if (row.copies()>1) {
            String dup = tr("copies", row.copies()).getString();
            label(g,font,dup,statusX, y+14,statusW,PURPLE);
        } else if (row.choices()>0) {
            label(g,font,tr("choices", row.choices()).getString(),statusX,y+14,statusW,TEAL);
        }
        label(g, font, state, statusX, row.choices()>0 || row.copies()>1 ? y+3 : y+9, statusW, color);
        glyph(g, Icon.ARROW_RIGHT, right-18, y+5);
        hits.add(new Hit(x,y,rw,ROW_H,()->inspect(row)));
        if (row.catalysts()>0 && over(catalystX,y,catalystWidth,ROW_H)) {
            tip(tr("catalyst.count", row.catalysts()).withStyle(ChatFormatting.LIGHT_PURPLE), tr("catalyst.hint"));
        } else if (hover && (mx<x+26 || mx>=statusX || hasShiftDown() || font.width(entry.name)>productWidth))
            tip(Component.literal(entry.name+" "+qty), Component.literal(location).withStyle(ChatFormatting.AQUA),
                location(row), tr("why."+row.state().key()).withStyle(ChatFormatting.GRAY),
                tr("detail.hint", row.choices(), row.connected(), row.copies()));
    }

    static Component location(Row r) {
        String side = r.side() < 0 ? "" : " · " + tr("side."+r.side()).getString();
        return Component.literal(r.dimension()+"  "+r.pos().toShortString()+side).withStyle(ChatFormatting.GRAY);
    }
}
