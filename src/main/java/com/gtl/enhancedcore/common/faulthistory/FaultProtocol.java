package com.gtl.enhancedcore.common.faulthistory;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/** Shared wire constants for the GT widget and the tester. No coordinates or task IDs in requests. */
public final class FaultProtocol {
    private FaultProtocol() {}
    public static final int ROWS = 6, BYTES = 16_384;
    public enum Tab { LIST, GROUP, DETAIL, EVIDENCE, ACTIONS, STATS, RANK, PARALLEL }
    public enum Action {
        OPEN, POLL, LEAVE, LIST, STATS, RANK, FILTER, SELECT, PREV, NEXT, BACK,
        WINDOW, SORT, MORE, ACTIONS, PARALLEL, ORDER, MATERIAL, CONTROL, PATTERN, TRAVEL;
        public int mask() { return 1 << ordinal(); }
        public static Action read(int index) {
            return index >= 0 && index < values().length ? values()[index] : null;
        }
    }
    public record Intent(long session, long revision, long view, int serial, Action action, int row) {
        public void write(FriendlyByteBuf out) {
            out.writeLong(session).writeLong(revision).writeLong(view).writeInt(serial).writeByte(action.ordinal()).writeByte(row);
        }
        public static Intent read(FriendlyByteBuf in) {
            if (in.readableBytes() < 30) return null;
            return new Intent(in.readLong(), in.readLong(), in.readLong(), in.readInt(), Action.read(in.readUnsignedByte()), in.readByte());
        }
    }

    static final class Frame {
        final CompoundTag data = new CompoundTag();
        final ListTag rows = new ListTag();
        int mask;
        Frame(Tab tab) {
            data.putString("tab", tab.name());
            data.put("rows", rows);
        }
        void allow(Action action) { mask |= action.mask(); }
        void label(String key, Component label) {
            String value = Component.Serializer.toJson(label);
            if (value.length() > 1536) {
                data.putBoolean("clipped", true);
                value = Component.Serializer.toJson(FaultText.tr("clipped"));
            }
            data.putString(key, value);
        }
        void row(int tone, Component... fields) {
            if (rows.size() >= ROWS) return;
            var row = new CompoundTag();
            row.putByte("tone", (byte)tone);
            for (int i = 0; i < fields.length && i < 5; i++) {
                String json = Component.Serializer.toJson(fields[i]);
                if (json.length() > 1536) {
                    data.putBoolean("clipped", true);
                    json = Component.Serializer.toJson(FaultText.tr("clipped"));
                }
                row.putString("c" + i, json);
            }
            rows.add(row);
        }
        CompoundTag finish() {
            data.putInt("actions", mask);
            // sizeInBytes includes heap overhead. Use the real encoded length near the limit.
            if (data.sizeInBytes() > BYTES / 2) {
                var b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer(2048, 128 * 1024));
                try {
                    b.writeNbt(data);
                    if (b.readableBytes() > BYTES - 256) {
                        var fallback = new CompoundTag();
                        fallback.putString("tab", data.getString("tab"));
                        fallback.putBoolean("clipped", true);
                        fallback.putString("note", Component.Serializer.toJson(FaultText.tr("clipped")));
                        fallback.putInt("actions", Action.BACK.mask());
                        return fallback;
                    }
                } finally { b.release(); }
            }
            return data;
        }
    }
}
