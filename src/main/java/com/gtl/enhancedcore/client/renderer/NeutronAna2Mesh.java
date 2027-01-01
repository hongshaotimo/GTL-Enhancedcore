// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.NeutronAna2Pose;
import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;

final class NeutronAna2Mesh {
    static final String NAME = "advanced_neutron_activator";
    static final String PATH = "models/formed/advanced_neutron_activator";
    static final String[] MATERIALS = new String[]{
        "Cobalt",
        "Ink",
        "Armour",
        "Slate",
        "Machined",
        "Nickel",
        "Edge",
        "Gasket",
        "Signal",
        "Ocean",
        "Tread",
        "Titanium",
        "Tint",
        "Stripe",
        "Trim",
        "Marker",
        "Amber",
        "Ion",
        "Beam",
        "Flash",
        "Arc",
        "Sheath"
    };
    static final List<String> SOLID = List.of("Housing", "Target", "Source");
    static final List<String> TRACKS = List.of("Helix", "Sheath", "Packets", "Column", "UpperArray", "LowerArray");
    static final int METALS = 14;
    static final int CHANNELS = 14;
    static final int FILM = 21;
    static final int HELIX = 0;
    static final int SHEATH = 1;
    static final int PACKETS = 2;
    static final int COLUMN = 3;
    private static final int MAX_RAW = 12000000;
    private static final int FRAMES = 433;
    final List<NeutronAna2Mesh.Range> solids = new ArrayList<>();
    final List<NeutronAna2Mesh.Range> field = new ArrayList<>();
    final List<NeutronAna2Mesh.Film> film = new ArrayList<>();
    final float[][][] keys = new float[TRACKS.size()][433][14];
    final float[][] weights = new float[TRACKS.size()][14];
    final float[][] colors = new float[MATERIALS.length][4];
    final float filmAlpha;
    final float filmRough;
    int[] filmOrder;
    float[] filmDepth;

    private static void require(boolean b, String where) throws IOException {
        if (!b) {
            throw new IOException("Invalid ANA-2 " + where);
        }
    }

    NeutronAna2Mesh(MachineUpload<?> upload) throws IOException {
        JsonObject meta;
        try (InputStreamReader rd = new InputStreamReader(
                upload.open(GTLEnhancedcore.id("models/formed/advanced_neutron_activator.timeline.json")), StandardCharsets.UTF_8
            )) {
            meta = JsonParser.parseReader(rd).getAsJsonObject();
        }

        require("ANA-2".equals(meta.get("version").getAsString()) && meta.get("fps").getAsInt() == 24, "timeline");

        for (int i = 0; i < MATERIALS.length; i++) {
            String material = MATERIALS[i];
            require(meta.getAsJsonArray("materialIndex").get(i).getAsString().equals(material), "material index");
            if (i >= 14) {
                JsonArray c = meta.getAsJsonObject(i == 21 ? "film" : "emissive").getAsJsonArray(material);

                for (int k = 0; k < 3; k++) {
                    this.colors[i][k] = c.get(0).getAsJsonArray().get(k).getAsFloat();
                }

                this.colors[i][3] = c.get(i == 21 ? 3 : 1).getAsFloat();
            }
        }

        JsonArray veneer = meta.getAsJsonObject("film").getAsJsonArray(MATERIALS[21]);
        this.filmAlpha = veneer.get(1).getAsFloat();
        this.filmRough = veneer.get(2).getAsFloat();
        JsonObject sh = meta.getAsJsonObject("shmRanges");

        try (DataInputStream in = new DataInputStream(PackedShm.open(upload.open(GTLEnhancedcore.id("models/formed/advanced_neutron_activator.bin.gz"))))) {
            require(in.readInt() == 1397247281 && in.readUnsignedShort() == 3 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 2, "SHM header");
            int total = 0;

            for (int g = 0; g < 3; g++) {
                ShmMesh mesh = ShmMesh.read(in, upload);
                int cur = 0;

                for (JsonElement e : sh.getAsJsonArray(SOLID.get(g))) {
                    JsonArray a = e.getAsJsonArray();
                    int mat = Arrays.asList(MATERIALS).indexOf(a.get(0).getAsString());
                    int first = a.get(1).getAsInt();
                    int count = a.get(2).getAsInt();
                    require(mat >= 0 && mat <= 16 && first == cur && count > 0 && count % 3 == 0 && count <= mesh.indexCount() - cur, "SHM range");
                    this.solids.add(new NeutronAna2Mesh.Range(mesh, g, mat, first, count));
                    cur += count;
                }

                require(cur == mesh.indexCount(), "SHM range length");
                total += cur;
            }

            require(total == 528084, "SHM triangle count");

            for (int g = 1; g <= 2; g++) {
                JsonObject spec = meta.getAsJsonObject("tracks").getAsJsonObject(SOLID.get(g));
                JsonArray ys = spec.getAsJsonArray("offsetY");
                require(ys.size() == 433 && spec.get("parent").getAsInt() == -1, "SHM authored offsets");
                require(
                    in.readShort() == -1
                        && in.readShort() == g
                        && in.readUnsignedByte() == 0
                        && in.readUnsignedByte() == g - 1
                        && in.readUnsignedShort() == 433,
                    "SHM move header"
                );

                for (int t = 0; t < 433; t++) {
                    require(in.readFloat() == 0.0F, "SHM lateral movement");
                    float actual = in.readFloat();
                    require(
                        in.readFloat() == 0.0F
                            && Math.abs(actual - NeutronAna2Pose.authoredOffsetY(g, t)) < 1.0E-5F
                            && Math.abs(actual - ys.get(t).getAsFloat()) < 1.0E-5F,
                        "SHM move key"
                    );
                }

                require(in.readUnsignedShort() == 433, "SHM rotation count");

                for (int t = 0; t < 433; t++) {
                    require(in.readFloat() == 0.0F && in.readFloat() == 0.0F && in.readFloat() == 0.0F && in.readFloat() == 1.0F, "SHM fixed rotation");
                }

                require(in.readUnsignedShort() == 1 && in.readFloat() == 1.0F && in.readFloat() == 1.0F && in.readFloat() == 1.0F, "SHM fixed scale");
            }

            require(in.read() == -1, "SHM trailing bytes");
        }

        JsonObject fieldMeta = meta.getAsJsonObject("field");
        JsonObject authored = fieldMeta.getAsJsonObject("tracks");
        require(authored.size() == TRACKS.size(), "field tracks");

        for (int g = 0; g < TRACKS.size(); g++) {
            JsonObject track = authored.getAsJsonObject(TRACKS.get(g));
            JsonArray frames = track.getAsJsonArray("keys");
            JsonArray channels = track.getAsJsonArray("channels");
            int count = channels(g);
            require(channels.size() == count && frames.size() == 433, "field track dimensions");

            for (int j = 0; j < count; j++) {
                String label = g >= 4 ? "Sector" + j : (j >= 5 ? "Pulse" + (j - 5) : List.of("Stroke", "Visible", "Width", "TwistCW", "TwistCCW").get(j));
                require(label.equals(channels.get(j).getAsString()), "field channel mapping");
            }

            for (int f = 0; f < 433; f++) {
                for (int j = 0; j < count; j++) {
                    float v = frames.get(f).getAsJsonArray().get(j).getAsFloat();
                    require(Float.isFinite(v) && v >= -1.0E-6F && v <= 1.00001F, "field curve");
                    this.keys[g][f][j] = v;
                }
            }
        }

        byte[] raw;
        try (GZIPInputStream in = new GZIPInputStream(upload.open(GTLEnhancedcore.id("models/formed/advanced_neutron_activator.field.gz")))) {
            raw = in.readNBytes(12000001);
            require(raw.length <= 12000000, "field size");
        }

        ByteBuffer var53 = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int var56 = 0;

        for (JsonElement e : fieldMeta.getAsJsonArray("arrays")) {
            JsonObject a = e.getAsJsonObject();
            int g = TRACKS.indexOf(a.get("group").getAsString());
            int mat = Arrays.asList(MATERIALS).indexOf(a.get("material").getAsString());
            int nv = a.get("vertices").getAsInt();
            int ni = Math.multiplyExact(a.get("triangles").getAsInt(), 3);
            require(g >= 0 && mat >= 14 && nv > 0 && nv <= 100000 && ni > 0 && ni <= 300000, "field stream");
            int channels = channels(g);
            JsonArray morphs = a.getAsJsonArray("morphs");
            require(morphs.size() == channels, "field streams' delta count");
            int[] offset = new int[channels + 2];
            offset[0] = start(a.getAsJsonArray("position3"), nv * 12, raw.length);
            offset[1] = start(a.getAsJsonArray("uv2"), nv * 8, raw.length);

            for (int ix = 0; ix < channels; ix++) {
                offset[ix + 2] = start(morphs.get(ix).getAsJsonArray(), nv * 12, raw.length);
            }

            ShmMesh mesh = ShmMesh.neutron(nv, ni, upload, channels);
            ByteBuffer buffer = mesh.riftBytes().order(ByteOrder.LITTLE_ENDIAN);

            for (int k = 0; k < nv; k++) {
                if ((k & 4095) == 0) {
                    upload.check();
                }

                for (int ix = 0; ix < offset.length; ix++) {
                    int len = ix == 1 ? 8 : 12;
                    buffer.put(raw, offset[ix] + k * len, len);
                }
            }

            int indices = start(a.getAsJsonArray("indices"), ni * 4, raw.length);

            for (int ix = 0; ix < ni; ix++) {
                int index = var53.getInt(indices + ix * 4);
                require(index >= 0 && index < nv, "field index");
                buffer.putInt(index);
            }

            buffer.flip();
            var56 += ni;
            if (g != 1) {
                require(mat != 21, "film material");
                this.field.add(new NeutronAna2Mesh.Range(mesh, g, mat, 0, ni));
            } else {
                require(mat == 21 && nv == 13216 && ni == 78960, "sheath topology");

                for (int strand = 0; strand < 8; strand++) {
                    for (int segment = 0; segment < 6; segment++) {
                        int first = 235 * segment / 6;
                        int end = 235 * (segment + 1) / 6;
                        int left = (strand * 236 + first) * 7;
                        int right = (strand * 236 + end + 1) * 7;
                        float[][] center = new float[channels + 1][3];

                        for (int k = left; k < right; k++) {
                            for (int ix = 0; ix < center.length; ix++) {
                                int at = offset[ix == 0 ? 0 : ix + 1] + 12 * k;

                                for (int axis = 0; axis < 3; axis++) {
                                    center[ix][axis] = center[ix][axis] + var53.getFloat(at + 4 * axis) / (right - left);
                                }
                            }
                        }

                        this.film.add(new NeutronAna2Mesh.Film(mesh, (strand * 235 + first) * 42, (end - first) * 42, center));
                    }
                }
            }
        }

        require(var56 == 380238 && this.field.size() == 9 && this.film.size() == 48, "field total");
        this.filmOrder = new int[this.film.size()];
        this.filmDepth = new float[this.film.size()];
    }

    static int channels(int g) {
        return g == 2 ? 14 : (g >= 4 ? 8 : 5);
    }

    private static int start(JsonArray v, int expected, int max) throws IOException {
        int at = v.get(0).getAsInt();
        require(v.get(1).getAsInt() == expected && at >= 0 && at <= max - expected, "field offset");
        return at;
    }

    record Film(ShmMesh mesh, int first, int count, float[][] center) {
    }

    record Range(ShmMesh mesh, int group, int material, int first, int count) {
    }
}
