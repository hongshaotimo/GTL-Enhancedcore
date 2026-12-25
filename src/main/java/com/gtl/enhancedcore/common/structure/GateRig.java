package com.gtl.enhancedcore.common.structure;

import com.google.gson.JsonParser;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.slf4j.LoggerFactory;

/** DC-1: the GPU and both collision sides consume exactly the same six SHM1 transforms.
 * Mesh payloads are skipped on a dedicated server; no GL or client symbols are needed. */
public final class GateRig {
    public static final String MODEL=ThroneRig.ASSET+"models/formed/door_of_create.bin.gz";
    public static final int COUNT=23, FIXED=16, PASSAGE=22, TRIANGLES=596822;
    private static final String[] NODES={"Front_Impeller","Front_Sunwheel","Leaf_L","Leaf_R",
            "Rear_Impeller","Rear_Sunwheel","Z00_Passage"};
    private final Track[] tracks=new Track[COUNT];
    private final ThroneSurface[] moving=new ThroneSurface[PASSAGE-FIXED];
    final ThroneSurface stationary;
    final Aperture aperture;

    /** The door sheet is two-sided. Placement reverses mesh X and Z, just as for the CTV1 masks. */
    record Aperture(double plane, double bottom, double top, double halfWidth, double leafTop, double seam) {
        // Z00_Passage has a straight jamb up to Y=10, then one vertex pair per block.
        // Interpolate the same segments as the mesh instead of accepting the arch's bounding box.
        private double arch(double y) {
            return halfWidth * (1 - Math.pow((y - 10) / 53, 1.55));
        }

        boolean inside(double x, double feet, double head, double radius, double travel) {
            if (head <= bottom || feet >= top || travel <= 0) return false;
            double edge = Math.abs(x);
            if (feet < leafTop && edge + radius > seam + travel) return false;
            if (feet <= 10) return edge < halfWidth;
            double row = Math.floor(feet);
            double width = arch(row);
            return edge < width + (arch(row + 1) - width) * (feet - row);
        }
    }
    private static class Lazy {
        static final GateRig VALUE=load();
        static GateRig load() {
            try { return new GateRig(); }
            catch (IOException | RuntimeException e) {
                LoggerFactory.getLogger(GateRig.class).error("DC-1 resources unavailable; skipping visual and collision layers",e);
                return null;
            }
        }
    }
    public static GateRig get() { return Lazy.VALUE; }
    public static void header(DataInputStream in) throws IOException {
        if (in.readInt()!=0x53484d31 || in.readUnsignedShort()!=COUNT || in.readUnsignedShort()!=FIXED ||
                in.readUnsignedShort()!=COUNT-FIXED) throw new IOException("DC-1 SHM1 header");
    }
    private static float[] samples(DataInputStream in,int size) throws IOException {
        int n=in.readUnsignedShort();
        if (n!=1 && n!=385) throw new IOException("DC-1 sample count");
        var data=new float[n*size];
        for (int i=0; i<data.length; i++) {
            data[i]=in.readFloat();
            if (!Float.isFinite(data[i])) throw new IOException("DC-1 non-finite sample");
        }
        return data;
    }
    private GateRig() throws IOException {
        String meta=ThroneRig.ASSET+"formed_metadata/door_of_create.timeline.json";
        try (var raw=GateRig.class.getResourceAsStream(meta); var in=ModelPoseStream.open(MODEL)) {
            if (raw==null) throw new IOException(meta);
            var data=JsonParser.parseReader(new InputStreamReader(raw,StandardCharsets.UTF_8)).getAsJsonObject();
            var nodes=data.getAsJsonArray("nodes");
            if (nodes.size()!=COUNT || data.get("fixed").getAsInt()!=FIXED || data.get("samples").getAsInt()!=385 ||
                    !"DC-1".equals(data.get("revision").getAsString())) throw new IOException(meta);
            var sheet=nodes.get(PASSAGE).getAsJsonObject().getAsJsonArray("bounds");
            var leaf=nodes.get(18).getAsJsonObject().getAsJsonArray("bounds");
            aperture=new Aperture(-sheet.get(2).getAsDouble(), sheet.get(1).getAsDouble(),
                    sheet.get(4).getAsDouble(), sheet.get(3).getAsDouble(),
                    leaf.get(4).getAsDouble(), -leaf.get(3).getAsDouble());
            header(in);
            long indices=0;
            for (int i=0; i<COUNT; i++) {
                var node=nodes.get(i).getAsJsonObject();
                int nv=in.readInt(), ni=in.readInt();
                if (nv!=node.get("vertices").getAsInt() || ni!=node.get("triangles").getAsInt()*3 ||
                        nv<=0 || nv>2_000_000 || ni<3 || ni>6_000_000) throw new IOException("DC-1 mesh "+i);
                indices+=ni;
                in.skipGeometry(nv, ni);
            }
            if (indices!=TRIANGLES*3L) throw new IOException("DC-1 triangle count");
            stationary=new ThroneSurface("door_of_create");
            for (int i=FIXED; i<COUNT; i++) {
                var node=nodes.get(i).getAsJsonObject();
                var id=NODES[i-FIXED];
                int tag=i==PASSAGE ? 1 : 0;
                if (!id.equals(node.get("name").getAsString()) || tag!=node.get("tag").getAsInt() ||
                        in.readShort()!=-1 || in.readUnsignedShort()!=i ||
                        in.readUnsignedByte()!=tag || in.readUnsignedByte()!=tag) throw new IOException("DC-1 track "+id);
                tracks[i]=new Track(samples(in,3),samples(in,4),samples(in,3));
                if (tag==0) moving[i-FIXED]=new ThroneSurface("door_of_create_"+id.toLowerCase(Locale.ROOT));
            }
            if (in.read()!=-1) throw new IOException("Trailing DC-1 bytes");
        }
    }
    private record Track(float[] t,float[] q,float[] s) {
        private static float value(float[] a,int axis,int frame,float f) {
            if (a.length==3) return a[axis];
            int j=3*frame+axis;
            return a[j]+(a[j+3]-a[j])*f;
        }
        private Quaternionf rotation(int frame) {
            int j=q.length==4 ? 0 : 4*frame;
            return new Quaternionf(q[j],q[j+1],q[j+2],q[j+3]).normalize();
        }
        Matrix4f matrix(float frame,Matrix4f result) {
            int i=(int)frame;
            float f=frame-i;
            var r=rotation(i);
            if (q.length>4) r.slerp(rotation(i+1),f);
            return result.translation(value(t,0,i,f),value(t,1,i,f),value(t,2,i,f)).rotate(r)
                    .scale(value(s,0,i,f),value(s,1,i,f),value(s,2,i,f));
        }
    }
    public Matrix4f pose(int mesh,float seconds,float drive,Matrix4f result) {
        if (mesh<FIXED || mesh==PASSAGE) return result.identity();
        float f=mesh==18 || mesh==19 ? 24f+96f*Math.min(1f,Math.max(0f,drive)) : (seconds*24f)%384f;
        return tracks[mesh].matrix(f,result);
    }
    ThroneSurface.Instance[] instances(float seconds,float drive) {
        var parts=new ThroneSurface.Instance[moving.length];
        for (int i=0; i<moving.length; i++) {
            var trs=pose(i+FIXED,seconds,drive,new Matrix4f());
            // CTV1 is already in J-space, so instance transforms must be J M J.
            parts[i]=moving[i].place(new Matrix4f().scaling(-1,1,-1).mul(trs).scale(-1,1,-1));
        }
        return parts;
    }
}
