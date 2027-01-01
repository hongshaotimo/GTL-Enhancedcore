// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.MachineResidency.DrawClock;
import com.gtl.enhancedcore.common.structure.Bagua2Clock;
import com.gtl.enhancedcore.common.structure.Bagua2Pose;
import com.gtl.enhancedcore.common.structure.PackedShm;
import com.mojang.blaze3d.platform.GlStateManager;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.Map.Entry;
import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryUtil;

final class Bagua2Mesh implements AutoCloseable {
    static final String NAME = "fuxi_bagua_heaven_forging_furnace";
    static final String PATH = "models/formed/fuxi_bagua_heaven_forging_furnace";
    static final String[] MAT = new String[]{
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
        "Copper",
        "Arc",
        "WhiteHeat",
        "Current",
        "Pyre",
        "Filament",
        "Indigo",
        "Corona",
        "Sheet",
        "Vapour"
    };
    static final int METALS = 11;
    static final int FILM = 17;
    static final String[] GROUPS = new String[]{"Housing", "Hammer", "Jaw0", "Jaw1", "Jaw2", "Jaw3", "Jaw4", "Jaw5", "Jaw6", "Jaw7"};
    private static final Set<String> FIELD = Set.of("Confinement", "Melt", "StrikeScale", "Ions");
    final List<Bagua2Mesh.Range> rigid = new ArrayList<>();
    final List<String> tracks = new ArrayList<>();
    final List<float[][]> weights = new ArrayList<>();
    final List<Bagua2Mesh.Field> fields = new ArrayList<>();
    final float[][] colors = new float[MAT.length][4];
    final float[][] film = new float[MAT.length][6];
    final DrawClock paintClock;
    int vertices;
    int faces;
    private static final int STRIDE = 10;
    private int vao;
    private int vbo;
    private int ebo;
    private FloatBuffer vertexUpload;
    private IntBuffer indexUpload;
    private int[] opaque;
    private int[] trans;
    private long[] orders;
    private float[] xyz;
    private float[][] evaluated;
    private int nOpaque;
    private int nTrans;
    private int activeVertices;

    private static void require(boolean b) throws IOException {
        if (!b) {
            throw new IOException("Invalid FX-2 asset or timeline");
        }
    }

    private static float real(JsonElement e, float min, float max) throws IOException {
        float q = e.getAsFloat();
        require(Float.isFinite(q) && q >= min && q <= max);
        return q;
    }

    Bagua2Mesh(MachineUpload<?> upload) throws IOException {
        this.paintClock = upload.clock;

        JsonObject j;
        try (InputStreamReader rd = new InputStreamReader(
                upload.open(GTLEnhancedcore.id("models/formed/fuxi_bagua_heaven_forging_furnace.timeline.json")), StandardCharsets.UTF_8
            )) {
            j = JsonParser.parseReader(rd).getAsJsonObject();
        }

        require(j.get("version").getAsString().equals("FX-2") && j.getAsJsonArray("materialIndex").size() == MAT.length);

        for (int i = 0; i < MAT.length; i++) {
            require(j.getAsJsonArray("materialIndex").get(i).getAsString().equals(MAT[i]));
            if (i >= 11) {
                if (i >= 17) {
                    JsonArray v = j.getAsJsonObject("film").getAsJsonArray(MAT[i]);

                    for (int k = 0; k < 3; k++) {
                        this.film[i][k] = real(v.get(0).getAsJsonArray().get(k), 0.0F, 1.0F);
                    }

                    this.film[i][3] = real(v.get(1), 0.0F, 1.0F);
                    this.film[i][4] = real(v.get(2), 0.0F, 1.0F);
                    this.film[i][5] = real(v.get(3), 0.0F, 8.0F);
                } else {
                    JsonArray v = j.getAsJsonObject("emissive").getAsJsonArray(MAT[i]);

                    for (int k = 0; k < 3; k++) {
                        this.colors[i][k] = real(v.get(0).getAsJsonArray().get(k), 0.0F, 1.0F);
                    }

                    this.colors[i][3] = real(v.get(1), 0.0F, 8.0F);
                }
            }
        }

        try (DataInputStream in = new DataInputStream(
                PackedShm.open(upload.open(GTLEnhancedcore.id("models/formed/fuxi_bagua_heaven_forging_furnace.bin.gz")))
            )) {
            require(in.readInt() == 1397247281 && in.readUnsignedShort() == 10 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 9);
            int total = 0;

            for (int g = 0; g < GROUPS.length; g++) {
                ShmMesh geometry = ShmMesh.read(in, upload);
                int cursor = 0;

                for (JsonElement item : j.getAsJsonObject("shmRanges").getAsJsonArray(GROUPS[g])) {
                    JsonArray a = item.getAsJsonArray();
                    int mat = Arrays.asList(MAT).indexOf(a.get(0).getAsString());
                    int first = a.get(1).getAsInt();
                    int count = a.get(2).getAsInt();
                    require(mat >= 0 && mat < 17 && first == cursor && count > 0 && count % 3 == 0 && count <= geometry.indexCount() - cursor);
                    this.rigid.add(new Bagua2Mesh.Range(geometry, g, mat, first, count));
                    cursor += count;
                }

                require(cursor == geometry.indexCount());
                total += cursor;
            }

            require(total == 163536 && Bagua2Pose.ready());

            for (int g = 1; g <= 9; g++) {
                require(in.readShort() == -1 && in.readShort() == g && in.readUnsignedByte() == 0 && in.readUnsignedByte() == g - 1);
                require(in.readUnsignedShort() == 361);

                for (int f = 0; f <= 360; f++) {
                    Bagua2Clock.Frame pose = new Bagua2Clock.Frame(f, 1.0F);
                    float jaw = Bagua2Pose.jaw(pose);
                    float y = g == 1 ? Bagua2Pose.hammer(pose) : 0.0F;
                    require(close(in.readFloat(), Bagua2Pose.x(g, jaw)) && close(in.readFloat(), y) && close(in.readFloat(), Bagua2Pose.z(g, jaw)));
                }

                require(in.readUnsignedShort() == 361);

                for (int f = 0; f <= 360; f++) {
                    require(in.readFloat() == 0.0F && in.readFloat() == 0.0F && in.readFloat() == 0.0F && in.readFloat() == 1.0F);
                }

                require(in.readUnsignedShort() == 1 && in.readFloat() == 1.0F && in.readFloat() == 1.0F && in.readFloat() == 1.0F);
            }

            require(in.read() == -1);
        }

        JsonObject field = j.getAsJsonObject("field");

        for (Entry<String, JsonElement> row : field.getAsJsonObject("tracks").entrySet()) {
            JsonObject v = row.getValue().getAsJsonObject();
            JsonArray channels = v.getAsJsonArray("channels");
            JsonArray keys = v.getAsJsonArray("keys");
            String name = row.getKey();
            require(FIELD.contains(name) && channels.size() == 24 && keys.size() == 361);

            for (int ix = 0; ix < 24; ix++) {
                require(channels.get(ix).getAsString().equals(ix < 10 ? "Phase0" + ix : "Phase" + ix));
            }

            float[][] all = new float[361][24];

            for (int f = 0; f < 361; f++) {
                require(keys.get(f).getAsJsonArray().size() == 24);

                for (int k = 0; k < 24; k++) {
                    all[f][k] = real(keys.get(f).getAsJsonArray().get(k), 0.0F, 1.0F);
                }
            }

            require(Arrays.equals(all[84], all[300]));

            for (int k = 0; k < 24; k++) {
                require(all[0][k] == 0.0F && all[48][k] == 0.0F && all[336][k] == 0.0F);
            }

            this.tracks.add(name);
            this.weights.add(all);
        }

        require(this.tracks.size() == 4);

        byte[] raw;
        try (GZIPInputStream in = new GZIPInputStream(upload.open(GTLEnhancedcore.id("models/formed/fuxi_bagua_heaven_forging_furnace.field.gz")))) {
            raw = in.readNBytes(6000001);
            require(raw.length <= 6000000);
        }

        ByteBuffer var38 = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);

        for (JsonElement en : field.getAsJsonArray("arrays")) {
            upload.check();
            JsonObject a = en.getAsJsonObject();
            int nv = a.get("vertices").getAsInt();
            int ni = a.get("triangles").getAsInt() * 3;
            int track = this.tracks.indexOf(a.get("group").getAsString());
            int material = Arrays.asList(MAT).indexOf(a.get("material").getAsString());
            require(track >= 0 && material >= 11 && nv > 0 && nv <= 12000 && ni > 0 && ni <= 50000);
            float[] p = floats(var38, a.getAsJsonArray("position3"), nv * 3, 70.0F);
            view(var38, a.getAsJsonArray("uv2"), nv * 2);
            JsonArray morph = a.getAsJsonArray("morphs");
            require(morph.size() == this.weights.get(track)[0].length);
            float[][] d = new float[morph.size()][];

            for (int k = 0; k < d.length; k++) {
                d[k] = floats(var38, morph.get(k).getAsJsonArray(), nv * 3, 125.0F);
            }

            int[] ids = new int[ni];
            ByteBuffer idx = view(var38, a.getAsJsonArray("indices"), ni);

            for (int ix = 0; ix < ni; ix++) {
                int v = idx.getInt();
                require(v >= 0 && v < nv);
                ids[ix] = v + this.vertices;
            }

            this.fields.add(new Bagua2Mesh.Field(track, material, this.vertices, p, d, ids));
            this.vertices += nv;
            this.faces += ni / 3;
        }

        require(this.fields.size() == 15 && this.faces == 31228 && this.vertices == 17456);
    }

    private static boolean close(float a, float b) {
        return Math.abs(a - b) < 1.0E-4F;
    }

    private static ByteBuffer view(ByteBuffer all, JsonArray range, int words) throws IOException {
        int start = range.get(0).getAsInt();
        int len = range.get(1).getAsInt();
        require(len == words * 4 && start >= 0 && len >= 0 && start <= all.limit() - len);
        return all.slice(start, len).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static float[] floats(ByteBuffer all, JsonArray at, int words, float size) throws IOException {
        float[] a = new float[words];
        view(all, at, words).asFloatBuffer().get(a);

        for (float v : a) {
            require(Float.isFinite(v) && Math.abs(v) <= size);
        }

        return a;
    }

    private void stream() {
        if (this.vao == 0) {
            this.vao = GlStateManager._glGenVertexArrays();
            this.vbo = GlStateManager._glGenBuffers();
            this.ebo = GlStateManager._glGenBuffers();
            GlStateManager._glBindVertexArray(this.vao);
            GlStateManager._glBindBuffer(34962, this.vbo);
            GlStateManager._glBindBuffer(34963, this.ebo);
            GL20.glVertexAttribPointer(0, 3, 5126, false, 40, 0L);
            GL20.glVertexAttribPointer(2, 4, 5126, false, 40, 12L);
            GL20.glVertexAttribPointer(3, 3, 5126, false, 40, 28L);
            GL20.glEnableVertexAttribArray(0);
            GL20.glEnableVertexAttribArray(2);
            GL20.glEnableVertexAttribArray(3);
            this.xyz = new float[this.vertices * 3];
            this.evaluated = new float[this.tracks.size()][24];
            this.opaque = new int[this.faces * 3];
            this.trans = new int[this.faces * 3];
            this.orders = new long[this.faces];
            this.vertexUpload = MemoryUtil.memAllocFloat(this.vertices * 10);
            this.indexUpload = MemoryUtil.memAllocInt(this.faces * 3);
        }
    }

    void prepareField(Matrix4f matrix, Bagua2Clock.Frame frame, boolean high) {
        this.stream();
        this.nOpaque = this.nTrans = this.activeVertices = 0;
        float now = frame.fieldFrame();
        int t = (int)now;
        float sub = now - t;

        for (int g = 0; g < this.tracks.size(); g++) {
            float[] a = this.weights.get(g)[t];
            float[] b = this.weights.get(g)[t + 1];
            float[] out = this.evaluated[g];

            for (int p = 0; p < 24; p++) {
                out[p] = (a[p] + (b[p] - a[p]) * sub) * frame.intensity();
            }
        }

        float zx = matrix.m02();
        float zy = matrix.m12();
        float zz = matrix.m22();

        for (Bagua2Mesh.Field q : this.fields) {
            boolean isFilm = q.material >= 17;
            String layer = this.tracks.get(q.track);
            if (high || !isFilm && !layer.equals("Ions") && !layer.equals("StrikeScale")) {
                float[] active = this.evaluated[q.track];
                float total = 0.0F;

                for (float w : active) {
                    total += w;
                }

                if (!(total < 0.003F)) {
                    int from = q.baseVertex * 3;
                    System.arraycopy(q.fixed, 0, this.xyz, from, q.fixed.length);

                    for (int k = 0; k < 24; k++) {
                        float alpha = active[k];
                        if (alpha != 0.0F) {
                            float[] add = q.morph[k];

                            for (int i = 0; i < add.length; i++) {
                                this.xyz[from + i] += alpha * add[i];
                            }
                        }
                    }

                    float[] v = isFilm ? this.film[q.material] : this.colors[q.material];
                    int type = isFilm ? 1 : 0;
                    int end = from + q.fixed.length;
                    this.vertexUpload.limit(this.vertexUpload.capacity()).position(q.baseVertex * 10);

                    for (int i = from; i < end; i += 3) {
                        this.vertexUpload
                            .put(this.xyz[i])
                            .put(this.xyz[i + 1])
                            .put(this.xyz[i + 2])
                            .put(v[0])
                            .put(v[1])
                            .put(v[2])
                            .put(isFilm ? v[3] * total : 1.0F)
                            .put(isFilm ? v[4] : 0.0F)
                            .put(isFilm ? v[5] * total : v[3] * total)
                            .put(type);
                    }

                    this.activeVertices = Math.max(this.activeVertices, end / 3);
                    if (type == 0) {
                        System.arraycopy(q.faces, 0, this.opaque, this.nOpaque, q.faces.length);
                        this.nOpaque = this.nOpaque + q.faces.length;
                    } else {
                        System.arraycopy(q.faces, 0, this.trans, this.nTrans, q.faces.length);
                        this.nTrans = this.nTrans + q.faces.length;
                    }
                }
            }
        }

        for (int i = 0; i < this.nTrans; i += 3) {
            int a = this.trans[i] * 3;
            int b = this.trans[i + 1] * 3;
            int c = this.trans[i + 2] * 3;
            float z = matrix.m02() * (this.xyz[a] + this.xyz[b] + this.xyz[c])
                + matrix.m12() * (this.xyz[a + 1] + this.xyz[b + 1] + this.xyz[c + 1])
                + matrix.m22() * (this.xyz[a + 2] + this.xyz[b + 2] + this.xyz[c + 2]);
            int bits = Float.floatToIntBits(z);
            int rank = bits ^ bits >> 31 & 2147483647;
            this.orders[i / 3] = (long)rank << 32 | i;
        }

        FilmOrder.sort(this.orders, this.nTrans / 3);
        GlStateManager._glBindVertexArray(this.vao);
        GlStateManager._glBindBuffer(34962, this.vbo);
        this.vertexUpload.position(0).limit(this.activeVertices * 10);
        GL15.glBufferData(34962, this.vertexUpload, 35040);
    }

    void fieldDraw(boolean translucent) {
        int size = translucent ? this.nTrans : this.nOpaque;
        if (size != 0) {
            this.indexUpload.clear();
            if (!translucent) {
                this.indexUpload.put(this.opaque, 0, size);
            } else {
                for (int i = 0; i < size / 3; i++) {
                    int n = (int)this.orders[i];
                    this.indexUpload.put(this.trans[n]).put(this.trans[n + 1]).put(this.trans[n + 2]);
                }
            }

            this.indexUpload.flip();
            GlStateManager._glBindVertexArray(this.vao);
            GlStateManager._glBindBuffer(34963, this.ebo);
            GL15.glBufferData(34963, this.indexUpload, 35040);
            GL11.glDrawElements(4, size, 5125, 0L);
            this.paintClock.submitted();
        }
    }

    @Override
    public void close() {
        if (this.vertexUpload != null) {
            MemoryUtil.memFree(this.vertexUpload);
        }

        if (this.indexUpload != null) {
            MemoryUtil.memFree(this.indexUpload);
        }

        int bound = this.vbo == 0 && this.ebo == 0 ? 0 : GL11.glGetInteger(34964);
        if (this.vao != 0) {
            GlStateManager._glDeleteVertexArrays(this.vao);
        }

        if (this.vbo != 0) {
            GlStateManager._glDeleteBuffers(this.vbo);
        }

        if (this.ebo != 0) {
            GlStateManager._glDeleteBuffers(this.ebo);
        }

        if (bound != 0 && bound != this.vbo && bound != this.ebo) {
            GlStateManager._glBindBuffer(34962, bound);
        }

        this.vao = this.vbo = this.ebo = 0;
        this.vertexUpload = null;
        this.indexUpload = null;
    }

    record Field(int track, int material, int baseVertex, float[] fixed, float[][] morph, int[] faces) {
    }

    record Range(ShmMesh mesh, int group, int material, int first, int count) {
    }
}
