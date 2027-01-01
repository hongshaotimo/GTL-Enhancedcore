// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.MachineResidency.DrawClock;
import com.gtl.enhancedcore.common.structure.Elevator22Clock;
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
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.zip.GZIPInputStream;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryUtil;

final class Elevator22Mesh implements AutoCloseable {
    static final String NAME = "space_elevator_mkii";
    static final String PATH = "models/formed/space_elevator_mkii";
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
        "Solar",
        "Tint",
        "Stripe",
        "Trim",
        "Marker",
        "Beacon",
        "Amber",
        "Proceed",
        "BeaconBlue",
        "Mist"
    };
    static final int METALS = 13;
    static final int MIST = 19;
    static final int N = 192;
    private static final int FRAMES = 6001;
    private static final int MAX_VERTICES = 24252;
    private static final int STRIDE = 10;
    private static final Set<String> EFFECTS = Set.of(
        "ExpressAscend", "ExpressDescend", "ExpressLamps", "AirflowDown", "AirflowUp", "ShuttleAscend", "ShuttleDescend", "ShuttleLamps", "Route"
    );
    private static final String[] GROUPS = new String[]{"Housing", "Express", "Shuttle"};
    private static final int X = 0;
    private static final int Y = 1;
    private static final int Z = 2;
    final Elevator22Mesh.Segment[] shells = new Elevator22Mesh.Segment[192];
    final Elevator22Mesh.Rigid[] groups = new Elevator22Mesh.Rigid[3];
    final AABB[] cars = new AABB[]{null, new AABB(-24.3, 21.48, -8.22, -1.7, 102.03, 13.66), new AABB(1.7, 21.48, -8.22, 24.3, 78.03, 13.96)};
    final AABB[] effects = new AABB[]{null, new AABB(-26.0, 0.0, -8.3, -0.5, 140.0, 14.0), new AABB(0.5, 0.0, -8.3, 26.0, 115.0, 14.2)};
    final float[][] pigment = new float[MAT.length][4];
    final float[] mist = new float[6];
    final float[] ending = new float[192];
    final float[] beginning = new float[192];
    final Map<String, float[][]> keys = new HashMap<>();
    final Map<Integer, Elevator22Mesh.Field> route = new HashMap<>();
    final ArrayList<Elevator22Mesh.Field> moving = new ArrayList<>();
    final DrawClock paint;
    private int vao;
    private int vbo;
    private int ebo;
    private int nv;
    private int nOpaque;
    private int nTrans;
    private FloatBuffer vertices;
    private IntBuffer idx;
    private final int[] opq = new int[24252];
    private final int[] translucent = new int[24252];
    private final long[] depth = new long[8084];
    private final float[] tmp = new float[6];

    private static void req(boolean ok) throws IOException {
        if (!ok) {
            throw new IOException("Invalid SE2-2 assembled model");
        }
    }

    private static float f(JsonElement e, float lo, float hi) throws IOException {
        float v = e.getAsFloat();
        req(Float.isFinite(v) && v >= lo && v <= hi);
        return v;
    }

    private static int mat(String m) throws IOException {
        int i = Arrays.asList(MAT).indexOf(m);
        req(i >= 0);
        return i;
    }

    private static JsonObject json(MachineUpload<?> upload, String suffix) throws IOException {
        JsonObject var3;
        try (InputStreamReader r = new InputStreamReader(
                upload.open(GTLEnhancedcore.id("models/formed/space_elevator_mkii" + suffix)), StandardCharsets.UTF_8
            )) {
            var3 = JsonParser.parseReader(r).getAsJsonObject();
        }

        return var3;
    }

    Elevator22Mesh(MachineUpload<?> input) throws IOException {
        this.paint = input.clock;
        JsonObject j = json(input, ".timeline.json");
        JsonArray m = j.getAsJsonArray("materialIndex");
        req(Elevator22Clock.ready() && j.get("version").getAsString().equals("SE2-2") && m.size() == MAT.length);
        req(j.get("fps").getAsInt() == 24 && j.get("tetherCap").getAsInt() == 24576);

        for (int i = 0; i < MAT.length; i++) {
            req(m.get(i).getAsString().equals(MAT[i]));
            if (i >= 13) {
                JsonArray v = j.getAsJsonObject(i == 19 ? "film" : "emissive").getAsJsonArray(MAT[i]);
                if (i == 19) {
                    for (int k = 0; k < 3; k++) {
                        this.mist[k] = f(v.get(0).getAsJsonArray().get(k), 0.0F, 1.0F);
                    }

                    this.mist[3] = f(v.get(1), 0.0F, 1.0F);
                    this.mist[4] = f(v.get(2), 0.0F, 1.0F);
                    this.mist[5] = f(v.get(3), 0.0F, 4.0F);
                } else {
                    for (int k = 0; k < 3; k++) {
                        this.pigment[i][k] = f(v.get(0).getAsJsonArray().get(k), 0.0F, 1.0F);
                    }

                    this.pigment[i][3] = f(v.get(1), 0.0F, 8.0F);
                }
            }
        }

        try (DataInputStream in = new DataInputStream(PackedShm.open(input.open(GTLEnhancedcore.id("models/formed/space_elevator_mkii.bin.gz"))))) {
            req(in.readInt() == 1397247281 && in.readUnsignedShort() == 3 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 2);
            int total = 0;

            for (int g = 0; g < 3; g++) {
                ShmMesh mesh = ShmMesh.read(in, input);
                Elevator22Mesh.Range[] ranges = range(j.getAsJsonObject("shmRanges").getAsJsonArray(GROUPS[g]), mesh.indexCount());
                int cursor = 0;

                for (Elevator22Mesh.Range r : ranges) {
                    req(r.material < 19 && r.first == cursor);
                    cursor += r.count;
                }

                req(cursor == mesh.indexCount());
                total += cursor;
                this.groups[g] = new Elevator22Mesh.Rigid(mesh, ranges);
            }

            req(total == 636768);

            for (int g = 1; g <= 2; g++) {
                req(in.readShort() == -1 && in.readShort() == g && in.readUnsignedByte() == 0 && in.readUnsignedByte() == g - 1);
                req(in.readUnsignedShort() == 6001);

                for (int t = 0; t < 6001; t++) {
                    req(in.readFloat() == 0.0F && Math.abs(in.readFloat() - Elevator22Clock.lift(g, t)) < 0.003F && in.readFloat() == 0.0F);
                }

                req(in.readUnsignedShort() == 6001);

                for (int t = 0; t < 6001; t++) {
                    req(in.readFloat() == 0.0F && in.readFloat() == 0.0F && in.readFloat() == 0.0F && in.readFloat() == 1.0F);
                }

                req(in.readUnsignedShort() == 1 && in.readFloat() == 1.0F && in.readFloat() == 1.0F && in.readFloat() == 1.0F);
            }

            req(in.read() == -1);
        }

        JsonObject field = j.getAsJsonObject("field");

        for (Entry<String, JsonElement> e : field.getAsJsonObject("tracks").entrySet()) {
            String k = e.getKey();
            req(EFFECTS.contains(k));
            JsonObject o = e.getValue().getAsJsonObject();
            int channels = o.getAsJsonArray("channels").size();
            int want = k.equals("Route") ? 6 : (k.endsWith("Lamps") ? 2 : 3);
            JsonArray samples = o.getAsJsonArray("keys");
            req(channels == want && samples.size() == 6001);
            float[][] table = new float[6001][channels];

            for (int ix = 0; ix < 6001; ix++) {
                for (int a = 0; a < channels; a++) {
                    table[ix][a] = f(samples.get(ix).getAsJsonArray().get(a), 0.0F, 1.0F);
                }
            }

            this.keys.put(k, table);
        }

        req(this.keys.size() == EFFECTS.size());

        byte[] data;
        try (GZIPInputStream z = new GZIPInputStream(input.open(GTLEnhancedcore.id("models/formed/space_elevator_mkii.field.gz")))) {
            data = z.readNBytes(3000001);
            req(data.length <= 3000000 && z.read() == -1);
        }

        ByteBuffer var37 = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int var41 = 0;

        for (JsonElement q : field.getAsJsonArray("arrays")) {
            input.check();
            JsonObject en = q.getAsJsonObject();
            String n = en.get("group").getAsString();
            req(this.keys.containsKey(n));
            int m0 = mat(en.get("material").getAsString());
            int verts = en.get("vertices").getAsInt();
            int ni = en.get("triangles").getAsInt() * 3;
            req(m0 >= 13 && verts > 0 && verts <= 7000 && ni > 0 && ni <= 12000);
            var41 += ni / 3;
            float[] p = floats(var37, en.getAsJsonArray("position3"), verts * 3, 24600.0F);
            view(var37, en.getAsJsonArray("uv2"), verts * 2);
            JsonArray ds = en.getAsJsonArray("morphs");
            req(ds.size() == this.keys.get(n)[0].length);
            float[][] d = new float[ds.size()][];

            for (int ix = 0; ix < d.length; ix++) {
                d[ix] = floats(var37, ds.get(ix).getAsJsonArray(), verts * 3, 20001.0F);
            }

            int[] ids = new int[ni];
            view(var37, en.getAsJsonArray("indices"), ni).asIntBuffer().get(ids);

            for (int ix : ids) {
                req(ix >= 0 && ix < verts);
            }

            Elevator22Mesh.Field fd = new Elevator22Mesh.Field(n, n.equals("Route") ? 0 : (n.startsWith("Shuttle") ? 2 : 1), m0, p, d, ids);
            if (fd.car == 0) {
                req(this.route.putIfAbsent(m0, fd) == null);
            } else {
                this.moving.add(fd);
            }
        }

        if (var41 == 8084 && this.route.size() == 2 && this.moving.size() == 12) {
            JsonObject index = json(input, ".segments.json");
            JsonArray entries = index.getAsJsonArray("segments");
            req(index.get("version").getAsString().equals("SE2-2") && index.get("spacing").getAsInt() == 128 && entries.size() == 192);
            BitSet physical = new BitSet();
            HashMap<Integer, BitSet> optical = new HashMap<>();

            for (int ix = 0; ix < 192; ix++) {
                JsonObject s = entries.get(ix).getAsJsonObject();
                req(s.get("id").getAsInt() == ix);
                Elevator22Mesh.Slice sol = this.slice(s.getAsJsonObject("Housing"), true, physical, optical);
                Elevator22Mesh.Slice fx = this.slice(s.getAsJsonObject("Route"), false, physical, optical);
                req(sol != null || fx != null);
                AABB b = sol == null ? fx.box : (fx == null ? sol.box : sol.box.minmax(fx.box));
                this.beginning[ix] = (float)b.minY;
                this.ending[ix] = (float)b.maxY;
                this.shells[ix] = new Elevator22Mesh.Segment(ix, sol, fx);
            }

            req(physical.cardinality() == this.groups[0].mesh.indexCount() / 3);

            for (Entry<Integer, Elevator22Mesh.Field> r : this.route.entrySet()) {
                req(optical.get(r.getKey()).cardinality() == r.getValue().indices.length / 3);
            }

            for (int ix = 1; ix < 192; ix++) {
                this.ending[ix] = Math.max(this.ending[ix - 1], this.ending[ix]);
            }

            for (int ix = 190; ix >= 0; ix--) {
                this.beginning[ix] = Math.min(this.beginning[ix + 1], this.beginning[ix]);
            }
        } else {
            throw new IOException("Unexpected SE2-2 assembled field: triangles " + var41 + ", fixed " + this.route.size() + ", moving " + this.moving.size());
        }
    }

    private Elevator22Mesh.Slice slice(JsonObject j, boolean solid, BitSet used, Map<Integer, BitSet> seen) throws IOException {
        if (j == null) {
            return null;
        } else {
            JsonArray min = j.getAsJsonArray("min");
            JsonArray max = j.getAsJsonArray("max");
            float[] v = new float[6];

            for (int x = 0; x < 3; x++) {
                v[x] = f(min.get(x), -152.0F, 24577.0F);
                v[3 + x] = f(max.get(x), -152.0F, 24577.0F);
                req(v[x] <= v[3 + x]);
            }

            req(Math.abs(v[0]) < 152.0F && Math.abs(v[3]) < 152.0F && Math.abs(v[2]) < 92.0F && Math.abs(v[5]) < 92.0F);
            Elevator22Mesh.Range[] r = range(j.getAsJsonArray("ranges"), solid ? this.groups[0].mesh.indexCount() : 12000);

            for (Elevator22Mesh.Range z : r) {
                BitSet b = used;
                if (solid) {
                    boolean material = false;

                    for (Elevator22Mesh.Range a : this.groups[0].ranges) {
                        if (a.material == z.material && z.first >= a.first && z.first + z.count <= a.first + a.count) {
                            material = true;
                            break;
                        }
                    }

                    req(material);
                } else {
                    Elevator22Mesh.Field ax = this.route.get(z.material);
                    req(ax != null && z.first + z.count <= ax.indices.length);
                    b = seen.computeIfAbsent(z.material, unused -> new BitSet());
                }

                int i = z.first / 3;
                int k = i + z.count / 3;
                int hit = b.nextSetBit(i);
                req(hit < 0 || hit >= k);
                b.set(i, k);
            }

            return new Elevator22Mesh.Slice(new AABB(v[0] - 0.02, v[1] - 0.02, v[2] - 0.02, v[3] + 0.02, v[4] + 0.02, v[5] + 0.02), r);
        }
    }

    private static Elevator22Mesh.Range[] range(JsonArray a, int limit) throws IOException {
        req(a != null && a.size() > 0 && a.size() < 1024);
        Elevator22Mesh.Range[] r = new Elevator22Mesh.Range[a.size()];

        for (int i = 0; i < a.size(); i++) {
            JsonArray e = a.get(i).getAsJsonArray();
            int m = mat(e.get(0).getAsString());
            int s = e.get(1).getAsInt();
            int n = e.get(2).getAsInt();
            req(s >= 0 && n > 0 && s % 3 == 0 && n % 3 == 0 && s <= limit - n);
            r[i] = new Elevator22Mesh.Range(m, s, n);
        }

        return r;
    }

    private static ByteBuffer view(ByteBuffer b, JsonArray r, int n) throws IOException {
        int l = r.get(0).getAsInt();
        int len = r.get(1).getAsInt();
        req(len == n * 4 && l >= 0 && l <= b.limit() - len);
        return b.slice(l, len).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static float[] floats(ByteBuffer b, JsonArray r, int n, float max) throws IOException {
        float[] a = new float[n];
        view(b, r, n).asFloatBuffer().get(a);

        for (float v : a) {
            req(Float.isFinite(v) && Math.abs(v) <= max);
        }

        return a;
    }

    private static int search(float[] a, double v, boolean upper) {
        int lo = 0;
        int hi = a.length;

        while (lo < hi) {
            int h = lo + hi >>> 1;
            if (!(a[h] < v) && (!upper || a[h] != v)) {
                hi = h;
            } else {
                lo = h + 1;
            }
        }

        return lo;
    }

    int first(double ymin) {
        return search(this.ending, ymin, false);
    }

    int after(double ymax) {
        return search(this.beginning, ymax, true);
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
            this.vertices = MemoryUtil.memAllocFloat(242520);
            this.idx = MemoryUtil.memAllocInt(24252);
        }
    }

    void startField() {
        this.nv = this.nOpaque = this.nTrans = 0;
        this.stream();
        this.vertices.clear();
    }

    private static float smooth(float x) {
        x = Math.clamp(x, 0.0F, 1.0F);
        return x * x * (3.0F - 2.0F * x);
    }

    void addField(Elevator22Mesh.Field a, int first, int count, float originY, Matrix4f m, Elevator22Clock.Frame frame) {
        float[][] table = this.keys.get(a.name);
        float t = frame.signal();
        int i = Math.clamp((long)((int)t), 0, 5999);
        float sub = t - i;
        int channels = table[0].length;

        for (int j = 0; j < channels; j++) {
            this.tmp[j] = table[i][j] + (table[i + 1][j] - table[i][j]) * sub;
        }

        float fAmount = frame.amount();
        if (a.car != 0 && frame.recovering()) {
            float speed = frame.v(a.car);
            float sign = !a.name.endsWith("Down") && !a.name.endsWith("Descend") ? 1.0F : -1.0F;
            float v = sign * speed * 20.0F;
            if (a.name.startsWith("Airflow")) {
                this.tmp[1] = fAmount * smooth((v - 36.0F) / 92.0F) * smooth((16600.0F - frame.express()) / 5600.0F);
                this.tmp[2] = this.tmp[1] * (0.5F + 0.5F * (float)Math.cos(t * 0.256));
            } else if (!a.name.endsWith("Lamps")) {
                this.tmp[1] = fAmount * smooth(v / 8.0F);
                this.tmp[2] = smooth(v / (a.car == 1 ? 224 : 46));
            }
        }

        float gain = 0.0F;
        if (a.car == 0) {
            for (int j = 0; j < channels; j++) {
                gain += this.tmp[j];
            }
        } else {
            gain = this.tmp[1];
        }

        if (!(gain <= 0.001F) && !(fAmount <= 0.001F)) {
            boolean film = a.material == 19;
            float[] v = film ? this.mist : this.pigment[a.material];
            float mx = m.m02();
            float my = m.m12();
            float mz = m.m22();
            int k = first;

            while (k < first + count) {
                float center = 0.0F;
                int from = this.nv;

                for (int j = 0; j < 3; j++) {
                    int l = a.indices[k++] * 3;
                    float x = a.xyz[l];
                    float z = a.xyz[l + 2];
                    float y = (float)((double)a.xyz[l + 1] - originY + (a.car == 0 ? 0.0F : frame.p(a.car)));

                    for (int q = a.car == 0 ? 0 : 1; q < channels; q++) {
                        float c = this.tmp[q];
                        float[] d = a.delta[q];
                        x += d[l] * c;
                        y += d[l + 1] * c;
                        z += d[l + 2] * c;
                    }

                    center += mx * x + my * y + mz * z;
                    this.vertices
                        .put(x)
                        .put(y)
                        .put(z)
                        .put(v[0])
                        .put(v[1])
                        .put(v[2])
                        .put(film ? v[3] * gain * fAmount : 1.0F)
                        .put(film ? v[4] : 0.0F)
                        .put(film ? v[5] : v[3] * fAmount)
                        .put(film ? 1.0F : 0.0F);
                    this.nv++;
                }

                if (!film) {
                    this.opq[this.nOpaque++] = from;
                    this.opq[this.nOpaque++] = from + 1;
                    this.opq[this.nOpaque++] = from + 2;
                } else {
                    int q = this.nTrans;
                    int r = Float.floatToIntBits(center);
                    r ^= r >> 31 & 2147483647;
                    this.depth[this.nTrans / 3] = (long)r << 32 | q;
                    this.translucent[this.nTrans++] = from;
                    this.translucent[this.nTrans++] = from + 1;
                    this.translucent[this.nTrans++] = from + 2;
                }
            }
        }
    }

    boolean uploadField() {
        if (this.nv == 0) {
            return false;
        } else {
            Arrays.sort(this.depth, 0, this.nTrans / 3);
            this.vertices.flip();
            GlStateManager._glBindVertexArray(this.vao);
            GlStateManager._glBindBuffer(34962, this.vbo);
            GL15.glBufferData(34962, this.vertices, 35040);
            return true;
        }
    }

    void drawField(boolean film) {
        int n = film ? this.nTrans : this.nOpaque;
        if (n != 0) {
            this.idx.clear();
            if (!film) {
                this.idx.put(this.opq, 0, n);
            } else {
                for (int i = 0; i < n / 3; i++) {
                    int q = (int)this.depth[i];
                    this.idx.put(this.translucent, q, 3);
                }
            }

            this.idx.flip();
            GlStateManager._glBindVertexArray(this.vao);
            GlStateManager._glBindBuffer(34963, this.ebo);
            GL15.glBufferData(34963, this.idx, 35040);
            GL11.glDrawElements(4, n, 5125, 0L);
            this.paint.submitted();
        }
    }

    @Override
    public void close() {
        if (this.vertices != null) {
            MemoryUtil.memFree(this.vertices);
        }

        if (this.idx != null) {
            MemoryUtil.memFree(this.idx);
        }

        int keep = this.vbo == 0 ? 0 : GL11.glGetInteger(34964);
        if (this.vao != 0) {
            GlStateManager._glDeleteVertexArrays(this.vao);
        }

        if (this.vbo != 0) {
            GlStateManager._glDeleteBuffers(this.vbo);
        }

        if (this.ebo != 0) {
            GlStateManager._glDeleteBuffers(this.ebo);
        }

        if (keep != 0 && keep != this.vbo && keep != this.ebo) {
            GlStateManager._glBindBuffer(34962, keep);
        }

        this.vao = this.vbo = this.ebo = 0;
        this.vertices = null;
        this.idx = null;
    }

    record Field(String name, int car, int material, float[] xyz, float[][] delta, int[] indices) {
    }

    record Range(int material, int first, int count) {
    }

    record Rigid(ShmMesh mesh, Elevator22Mesh.Range[] ranges) {
    }

    record Segment(int id, Elevator22Mesh.Slice solid, Elevator22Mesh.Slice route) {
    }

    record Slice(AABB box, Elevator22Mesh.Range[] ranges) {
    }
}
