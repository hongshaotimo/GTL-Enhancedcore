package com.gtl.enhancedcore.client.renderer;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.Reader;

// JsonReader normally allocates one String for every keyframe channel.
// Do not read past '[' when handing it input. Immediately after beginArray,
// a complete row of previously parsed numbers can be matched in-place. On
// any miss leave the cursor untouched and let Gson parse the entire row.
final class OpticalRows extends Reader {
    private final Reader source;
    private final char[] data = new char[16384];
    private int pos, end;

    OpticalRows(Reader source) { this.source = source; }

    @Override public int read(char[] dst, int off, int len) throws IOException {
        java.util.Objects.checkFromIndexSize(off, len, dst.length);
        if (len == 0) return 0;
        if (pos >= end) {
            pos = 0;
            end = source.read(data);
            if (end <= 0) return end;
        }
        int start = pos;
        int limit = pos + Math.min(len, end - pos);
        while (pos < limit && data[pos++] != '[') { }
        System.arraycopy(data, start, dst, off, pos - start);
        return pos - start;
    }

    @Override public void close() throws IOException { source.close(); }

    private int whitespace(int p) {
        while (p < end) {
            char c = data[p];
            if (c != ' ' && c != '\n' && c != '\r' && c != '\t') break;
            p++;
        }
        return p;
    }

    private boolean matches(int start, int length, String token) {
        if (token == null || token.length() != length) return false;
        for (int i = 0; i < length; i++) if (data[start + i] != token.charAt(i)) return false;
        return true;
    }

    // Unseen, unquoted decimal tokens can be parsed directly without creating
    // strings for their neighbors. Use Gson for unfamiliar syntax and exponents.
    private boolean decimal(int start, int end) {
        if (start < end && data[start] == '-') start++;
        if (start >= end) return false;
        int p = start;
        while (p < end && data[p] >= '0' && data[p] <= '9') p++;
        if (p == start || (data[start] == '0' && p > start + 1)) return false;
        if (p == end) return true;
        if (data[p++] != '.' || p == end) return false;
        while (p < end && data[p] >= '0' && data[p] <= '9') p++;
        return p == end;
    }

    private int match(float[] row) throws IOException {
        if (pos == 0 || data[pos - 1] != '[') return -1;
        int p = pos, channel = 0;
        while (channel < row.length) {
            p = whitespace(p);
            int start = p, hash = 0;
            while (p < end && p - start < 32) {
                char c = data[p];
                if (c != '-' && c != '.' && c != '+' && c != 'E' && c != 'e' && (c < '0' || c > '9')) break;
                hash = 31 * hash + c;
                p++;
            }
            int length = p - start, slot = (hash ^ (hash >>> 16)) & (literals.length - 1);
            if (matches(start, length, literals[slot])) row[channel++] = values[slot];
            else if (decimal(start, p)) row[channel++] = number(new String(data, start, length), true);
            else return -1;
            p = whitespace(p);
            if (p == end) return -1;
            if (data[p] == ']') {
                pos = p; // JsonReader still consumes ']' and maintains its own stack.
                return channel;
            }
            if (data[p++] != ',') return -1;
        }
        return -1;
    }

    // Scoped to one document. Most samples repeat; exact spelling also keeps
    // negative zero distinct and never changes Float.parseFloat's rounding.
    private final String[] literals = new String[8192];
    private final float[] values = new float[literals.length];

    int readRow(JsonReader in, float[] row) throws IOException {
        in.beginArray();
        int channel = match(row);
        if (channel < 0) {
            channel = 0;
            while (in.hasNext()) {
                if (channel >= row.length) throw new IOException("Too many optical channels");
                boolean numeric = in.peek() == JsonToken.NUMBER;
                row[channel++] = number(in.nextString(), numeric);
            }
        }
        in.endArray();
        return channel;
    }

    private float number(String token, boolean numeric) throws IOException {
        int h = token.hashCode();
        int slot = (h ^ (h >>> 16)) & (literals.length - 1);
        if (token.equals(literals[slot])) return values[slot];
        float value = Float.parseFloat(token);
        if (!Float.isFinite(value)) throw new IOException("Nonfinite optical sample");
        if (numeric && token.length() <= 32) {
            literals[slot] = token;
            values[slot] = value;
        }
        return value;
    }
}
