package com.gtl.enhancedcore.common.processreview;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Small display records. Never put inventories, encoded patterns or the user's item tags on the wire. */
public final class ReviewData {
    private ReviewData() {}

    public static MutableComponent tr(String key, Object... args) {
        return Component.translatable("gtl_enhancedcore.review." + key, args);
    }

    public enum State {
        MATCH, STANDARD, CHANCE, CATALYST, MULTIPLE, COMMON, PARTIAL, CUSTOM, SPECIAL, WRONG_HOST, STALE, BROKEN;
        public boolean invalid() { return this == STALE || this == BROKEN || this == WRONG_HOST; }
        public boolean review() { return !invalid() && this != MATCH && this != STANDARD; }
        public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public enum Section { INPUT, CATALYST, OUTPUT, RAW }
    public enum Supply {
        NONE, PATTERN, VIRTUAL, SLOT, SHARED, COMBINED, CHECK, SLOT_VIRTUAL;
        public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public enum Phase { INDEX, PROVIDERS, SCAN, SEND, READY, UNBOUND, OFFLINE, CHANGED, DENIED, EMPTY, FAILED, EXPIRED }

    // "variant" is only a display hint. Matching/duplicate detection always uses the original AEKey.
    public record IconKey(String id, boolean fluid, int circuit, int variant) {}
    public record Material(IconKey icon, long amount, Section section, Supply supply, int chance, int maxChance,
                           boolean alternatives) {}
    public record Route(String id, String type, String machine, long eut, int ticks, long yield,
                        boolean chance, boolean special, List<Material> materials) {}
    public record Row(int index, IconKey icon, long amount, String provider, String dimension, BlockPos pos,
                      int side, int slot, State state, int copies, int group, int choices, int connected, int catalysts) {}
    public record Report(long session, boolean open, Phase phase, String target, BlockPos anchor,
                         int providers, int skipped, int count, int progress, List<Row> rows) {}
    public record Detail(long session, int index, int choice, Route current, Route candidate) {}
    public enum Action { REFRESH, ALL, DETAIL, CLOSE, PING, ROUTE_DETAIL }
    public record Request(long session, Action action, int index, int choice) {}
}
