package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.Reader;
import java.util.function.IntUnaryOperator;

/** Reads the live part of an authored timeline. Only loaders using SHM1 or a
 * separate motion program may omit the top-level rigid tracks. */
final class MeshTimeline {
    private final String[] groups;
    private final float[][][] samples;
    private final IntUnaryOperator fixedWidths;
    private final boolean[] seen;
    private OpticalRows input;

    private MeshTimeline(String[] groups, float[][][] samples, int count, IntUnaryOperator fixedWidths) {
        this.groups = groups;
        this.samples = samples;
        this.fixedWidths = fixedWidths;
        this.seen = new boolean[count];
    }

    static JsonObject withoutRigidTracks(Reader source) throws IOException {
        return document(source, null, false);
    }

    /** Load optical samples straight into the model's arrays. Fixed-width
     * loaders supply their original channel rule, others use channels.size(). */
    static JsonObject read(Reader source, String[] groups, float[][][] samples, int count,
                           IntUnaryOperator fixedWidths, boolean keepRigid) throws IOException {
        if (count < 1 || count > groups.length || count > samples.length)
            throw new IOException("Invalid optical group count");
        var timeline = new MeshTimeline(groups, samples, count, fixedWidths);
        var result = document(source, timeline, keepRigid);
        for (int i = 0; i < count; i++) {
            if (!timeline.seen[i]) throw new IOException("Missing optical group " + groups[i]);
        }
        return result;
    }

    private static JsonObject document(Reader source, MeshTimeline timeline, boolean keepRigid) throws IOException {
        if (timeline != null) {
            timeline.input = new OpticalRows(source);
            source = timeline.input;
        }
        var in = new JsonReader(source);
        var result = new JsonObject();
        in.beginObject();
        while (in.hasNext()) {
            String key = in.nextName();
            if (!keepRigid && "tracks".equals(key)) in.skipValue();
            else if (timeline != null && "field".equals(key)) result.add(key, timeline.field(in));
            else result.add(key, JsonParser.parseReader(in));
        }
        in.endObject();
        if (in.peek() != JsonToken.END_DOCUMENT) throw new IOException("Trailing timeline data");
        return result;
    }

    private JsonObject field(JsonReader in) throws IOException {
        var result = new JsonObject();
        in.beginObject();
        while (in.hasNext()) {
            String key = in.nextName();
            result.add(key, "tracks".equals(key) ? tracks(in) : JsonParser.parseReader(in));
        }
        in.endObject();
        return result;
    }

    private JsonObject tracks(JsonReader in) throws IOException {
        var result = new JsonObject();
        in.beginObject();
        while (in.hasNext()) {
            String name = in.nextName();
            int i = 0;
            while (i < seen.length && !groups[i].equals(name)) i++;
            if (i == seen.length) {
                result.add(name, JsonParser.parseReader(in));
                continue;
            }
            if (seen[i]) throw new IOException("Duplicate optical group " + name);
            seen[i] = true;
            result.add(name, track(in, i));
        }
        in.endObject();
        return result;
    }

    private JsonObject track(JsonReader in, int index) throws IOException {
        var metadata = new JsonObject();
        int width = -1;
        in.beginObject();
        while (in.hasNext()) {
            String key = in.nextName();
            if ("keys".equals(key)) {
                if (width >= 0) throw new IOException("Duplicate optical samples");
                width = samples(in, samples[index]);
            } else metadata.add(key, JsonParser.parseReader(in));
        }
        in.endObject();
        int expected = fixedWidths == null ? metadata.getAsJsonArray("channels").size() : fixedWidths.applyAsInt(index);
        if (width < 0 || width != expected) throw new IOException("Wrong channel count in " + groups[index]);
        return metadata;
    }

    private int samples(JsonReader in, float[][] output) throws IOException {
        int frame = 0, width = -1;
        in.beginArray();
        while (in.hasNext()) {
            if (frame >= output.length) throw new IOException("Too many optical samples");
            float[] row = output[frame++];
            int channel = input.readRow(in, row);
            if (width < 0) width = channel;
            if (width != channel) throw new IOException("Inconsistent optical channel count");
        }
        in.endArray();
        if (frame != output.length) throw new IOException("Missing optical samples");
        return width;
    }
}
