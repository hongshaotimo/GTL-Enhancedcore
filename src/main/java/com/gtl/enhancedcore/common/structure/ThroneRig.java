package com.gtl.enhancedcore.common.structure;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.throne.ThronePlan;
import com.gtl.enhancedcore.common.throne.ThroneVisual;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Shared by physics and the client. No game classes or OpenGL context required to read poses. */
public final class ThroneRig {
    public static final String ASSET = "/assets/gtl_enhancedcore/";
    private static final ThroneRig[] CACHE = new ThroneRig[6];
    public final int kind, count, fixed;
    public final Track[] tracks;
    public final ThroneSurface stationary;
    private final ThroneSurface[] moving;
    public final String model;
    public record Track(int tag, String name, float[] t, float[] q, float[] s) {
        private static float sample(float[] a, int size, int i, float f) {
            if (a.length == size) return a[i];
            int j = (int) f;
            float w = f - j;
            int k = j * size + i;
            return a[k] + (a[k+size] - a[k]) * w;
        }
        float v(int k, float frame) { return sample(t, 3, k, frame); }
        float r(int k, float frame) { return sample(q, 4, k, frame); }
        float scale(int k, float frame) { return sample(s, 3, k, frame); }
        public Matrix4f matrix(int kind, ThroneVisual.Pose p, Matrix4f out) {
            if (tag == 2) {
                var h = p.heart();
                return out.translation(0, h.y(), h.z()).rotateY(h.yaw()).scale(h.edge());
            }
            if (tag != 0) return out.identity();
            float frame = kind == 0 && q.length > 4 ? (p.seconds() % 12f) * 24f : p.frame();
            frame = Math.min(287.99997f, Math.max(0f, frame));
            var rot = new Quaternionf(r(0,frame),r(1,frame),r(2,frame),r(3,frame)).normalize();
            return out.translation(v(0,frame),v(1,frame),v(2,frame)).rotate(rot)
                    .scale(scale(0,frame),scale(1,frame),scale(2,frame));
        }
    }
    public static synchronized ThroneRig of(int kind) {
        if (CACHE[kind] != null) return CACHE[kind];
        try { return CACHE[kind] = new ThroneRig(kind); }
        catch (IOException e) { throw new UncheckedIOException("FA-1 assets for " + ThronePlan.TYPES.get(kind),e); }
    }
    public static DataInputStream open(String path) throws IOException {
        var raw = ThroneRig.class.getResourceAsStream(path);
        if (raw == null) throw new FileNotFoundException(path);
        return PackedShm.open(raw);
    }
    public void header(DataInputStream in) throws IOException {
        if (in.readInt()!=0x53484d31 || in.readUnsignedShort()!=count || in.readUnsignedShort()!=fixed ||
                in.readUnsignedShort()!=count-fixed) throw new IOException("SHM1 header: "+model);
    }
    static float[] samples(DataInputStream in,int n) throws IOException {
        int frames = in.readUnsignedShort();
        if (frames!=1 && frames!=289) throw new IOException("FA-1 frame count");
        var values = new float[n*frames];
        for (int i=0; i<values.length; i++) {
            values[i] = in.readFloat();
            if (!Float.isFinite(values[i])) throw new IOException("non-finite sample");
        }
        return values;
    }
    private ThroneRig(int kind) throws IOException {
        this.kind = kind;
        String path = ThronePlan.TYPES.get(kind);
        model = ASSET+"models/formed/"+path+".bin.gz";
        String meta = ASSET+"formed_metadata/"+path+".timeline.json";
        try (var raw = ThroneRig.class.getResourceAsStream(meta);
             var in = ModelPoseStream.open(model)) {
            if (raw == null) throw new FileNotFoundException(meta);
            var data = JsonParser.parseReader(new InputStreamReader(raw, StandardCharsets.UTF_8)).getAsJsonObject();
            var nodes = data.getAsJsonArray("nodes");
            count = nodes.size();
            fixed = data.get("fixed").getAsInt();
            if (count > 32 || fixed <= 0 || fixed >= count || data.get("samples").getAsInt() != 289 ||
                    !data.get("revision").getAsString().equals("FA-1")) throw new IOException(meta);
            header(in);
            tracks = new Track[count];
            moving = new ThroneSurface[count];
            for (int j=0; j<count; j++) {
                var part = nodes.get(j).getAsJsonObject();
                int nv = in.readInt(), ni = in.readInt();
                if (nv!=part.get("vertices").getAsInt() || ni!=part.get("triangles").getAsInt()*3 ||
                        nv<1 || nv>2_000_000 || ni<3 || ni>6_000_000) throw new IOException("mesh count: "+path);
                in.skipGeometry(nv, ni);
            }
            stationary = new ThroneSurface(path);
            for (int j=fixed; j<count; j++) {
                if (in.readShort()!=-1 || in.readUnsignedShort()!=j) throw new IOException("FA-1 record order");
                int mode=in.readUnsignedByte(), tag=in.readUnsignedByte();
                var part = nodes.get(j).getAsJsonObject();
                if (tag!=mode || tag!=part.get("tag").getAsInt()) throw new IOException("invalid FA-1 render layer");
                String name = part.get("name").getAsString();
                tracks[j] = new Track(tag, name, samples(in,3),samples(in,4),samples(in,3));
                if (tag == 0) moving[j] = new ThroneSurface(path+"_"+name.toLowerCase(Locale.ROOT));
            }
            if (in.read()!=-1) throw new IOException("trailing bytes: "+path);
        }
    }
    /** CTV1 was already converted by D. Its pose in block space is D M D. */
    public ThroneSurface.Instance[] instances(ThroneVisual.Pose p) {
        int n=0;
        for (var surface : moving) if (surface!=null) n++;
        var list = new ThroneSurface.Instance[n];
        int j=0;
        for (int i=fixed; i<count; i++) {
            if (moving[i]!=null) {
                var mat = tracks[i].matrix(kind,p,new Matrix4f());
                var dmd = new Matrix4f().scaling(-1,1,-1).mul(mat).scale(-1,1,-1);
                list[j++] = moving[i].place(dmd);
            }
        }
        return list;
    }
}
