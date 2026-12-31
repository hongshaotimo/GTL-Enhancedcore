package com.gtl.enhancedcore.common.parallelcheck;

import java.nio.charset.StandardCharsets;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.LiteralContents;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Short, client-localized labels for this read-only LDLib page. Only custom names need JSON. */
final class ParallelComponents {
    private static final int MAX = 760, DEPTH = 5, ARGS = 8;
    private static final int NONE = 0, LABEL = 1, TEXT = 2, NAME = 3, ARG = 4;
    private ParallelComponents() {}

    static void write(FriendlyByteBuf buf, Component c) {
        if (c == null) { buf.writeShort(NONE); return; }
        int start = buf.writerIndex();
        buf.writeShort(0);
        if (!encode(buf, c, start, 0) || buf.writerIndex() - start - 2 > MAX) {
            buf.writerIndex(start + 2);
            encode(buf, ParallelText.tr("partial"), start, 0);
        }
        buf.setShort(start, buf.writerIndex() - start - 2);
    }
    private static boolean encode(FriendlyByteBuf buf, Component c, int start, int depth) {
        if (buf.writerIndex() - start > MAX || depth > DEPTH) return false;
        if (c.getStyle().isEmpty() && c.getSiblings().isEmpty()) {
            if (c.getContents() instanceof LiteralContents t) return string(buf, TEXT, t.text());
            if (c.getContents() instanceof TranslatableContents t && t.getFallback() == null
                    && t.getKey().startsWith(ParallelText.PREFIX) && t.getArgs().length <= ARGS && t.getKey().length() <= 96) {
                buf.writeByte(LABEL);
                utf(buf, t.getKey().substring(ParallelText.PREFIX.length()));
                buf.writeByte(t.getArgs().length);
                for (Object arg : t.getArgs()) {
                    if (arg instanceof Component child) {
                        if (!encode(buf, child, start, depth + 1)) return false;
                    } else if (!string(buf, ARG, String.valueOf(arg))) return false;
                }
                return true;
            }
        }
        return string(buf, NAME, Component.Serializer.toJson(c));
    }
    private static boolean string(FriendlyByteBuf buf, int type, String text) {
        if (text.length() > MAX) return false;
        buf.writeByte(type);
        utf(buf, text);
        return true;
    }
    // Identical VarInt + UTF-8 wire format. Avoid a temporary Netty buffer per tiny label.
    private static void utf(FriendlyByteBuf buf, String text) {
        byte[] value = text.getBytes(StandardCharsets.UTF_8);
        buf.writeVarInt(value.length);
        buf.writeBytes(value);
    }

    static Component read(FriendlyByteBuf buf) {
        int length = buf.readUnsignedShort();
        if (length == 0) return null;
        if (length > MAX || length > buf.readableBytes()) throw new IllegalArgumentException("label length");
        var part = new FriendlyByteBuf(buf.readSlice(length));
        var value = decode(part, 0);
        if (part.isReadable() || !(value instanceof Component text)) throw new IllegalArgumentException("label");
        return text;
    }
    private static Object decode(FriendlyByteBuf part, int depth) {
        if (depth > DEPTH) throw new IllegalArgumentException("label nesting");
        return switch (part.readUnsignedByte()) {
            case TEXT -> Component.literal(part.readUtf(MAX));
            case NAME -> java.util.Objects.requireNonNull(Component.Serializer.fromJson(part.readUtf(MAX)));
            case ARG -> part.readUtf(MAX);
            case LABEL -> {
                String key = part.readUtf(96);
                int count = part.readUnsignedByte();
                if (count > ARGS) throw new IllegalArgumentException("label arguments");
                Object[] args = new Object[count];
                for (int i = 0; i < count; i++) args[i] = decode(part, depth + 1);
                yield ParallelText.tr(key, args);
            }
            default -> throw new IllegalArgumentException("label type");
        };
    }
}
