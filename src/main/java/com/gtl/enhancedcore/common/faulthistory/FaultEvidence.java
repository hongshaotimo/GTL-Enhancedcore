package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Event;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;

/** Only serialized, immutable rows of one closed incident in this menu. No world or authority is cached. */
final class FaultEvidence {
    private record Visibility(UUID device, long id, boolean restricted, boolean linked, boolean ended, boolean named) {}
    private record Page(String title, String note, ListTag rows, int count, boolean clipped) {}
    private Visibility seen;
    private final LinkedHashMap<Integer, Page> pages = new LinkedHashMap<>();

    void clear() {
        seen = null;
        pages.clear();
    }
    void page(FaultSession s, Frame frame, ServerPlayer p, Device d, Event e) {
        boolean restricted = FaultText.restricted(p, e);
        var branch = e.scene.link() == null ? null : FaultHistoryAccess.branch(p, FaultScope.attached(d), e);
        boolean linked = branch != null;
        boolean ended = linked && branch.ended();
        if (!e.open()) {
            var key = new Visibility(d.site.id(), e.id, restricted, linked, ended, FaultHistoryAccess.key(e) != null);
            if (!key.equals(seen)) {
                pages.clear();
                seen = key;
            }
            var page = pages.get(s.page());
            if (page != null) {
                frame.data.putString("title", page.title);
                frame.data.putString("note", page.note);
                FaultPages.range(s, frame, page.count);
                frame.rows.addAll(page.rows);
                if (page.clipped) frame.data.putBoolean("clipped", true);
                return;
            }
        }
        frame.label("title", FaultText.reason(e.reason));
        frame.label("note", FaultText.interval(e));
        var rows = FaultText.detail(d, e, restricted, linked, ended);
        int count = rows.size() - 2;
        int start = FaultPages.range(s, frame, count);
        for (int i = start + 2; i < rows.size() && i < start + 2 + ROWS; i++) frame.row(0, rows.get(i));
        if (e.open() || frame.rows.sizeInBytes() > BYTES) return;
        if (pages.size() >= 4) pages.pollFirstEntry();
        pages.put(start, new Page(frame.data.getString("title"), frame.data.getString("note"),
                frame.rows, count, frame.data.getBoolean("clipped")));
    }
}
