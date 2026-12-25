package com.gtl.enhancedcore.common.structure;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.io.IOException;
import java.io.DataInputStream;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Sparse, immutable CTV1 masks. A transformed part is only evaluated inside its own AABB. */
public final class ThroneSurface {
    private final Int2ObjectOpenHashMap<byte[]> pages;
    private final Vector3f low = new Vector3f(Float.POSITIVE_INFINITY);
    private final Vector3f high = new Vector3f(Float.NEGATIVE_INFINITY);
    public final int cells, halves;
    private static int key(int x,int y,int z) { return (x&255)<<16 | (y&255)<<8 | z&255; }
    ThroneSurface(String name) throws IOException {
        this(name, ThroneRig.open("/data/gtl_enhancedcore/collision/"+name+".bin.gz"), true);
    }
    // FCT1 embeds multiple independent CTV1 volumes in the same gzip stream.
    ThroneSurface(String name, DataInputStream in, boolean standalone) throws IOException {
        try {
            if (in.readInt()!=0x43545631) throw new IOException("CTV1: "+name);
            int n = in.readUnsignedShort(), total = 0, bits = 0;
            if (n == 0) throw new IOException("empty volume: "+name);
            pages = new Int2ObjectOpenHashMap<>(n);
            for (int i=0; i<n; i++) {
                int px = in.readByte(), py=in.readByte(), pz=in.readByte();
                var page = new byte[512];
                in.readFully(page);
                if (pages.put(key(px,py,pz),page)!=null) throw new IOException("duplicate CTV1 page: "+name);
                for (int k=0; k<512; ++k) {
                    int mask = page[k]&255;
                    if (mask==0) continue;
                    var point = new Vector3f(8*px+(k>>6),8*py+((k>>3)&7),8*pz+(k&7));
                    low.min(point); high.max(point);
                    ++total; bits += Integer.bitCount(mask);
                }
            }
            if (total==0 || standalone && in.read()!=-1) throw new IOException("CTV1 inventory: "+name);
            low.sub(.5f,.5f,.5f); high.add(.5f,.5f,.5f);
            cells = total; halves = bits;
        } finally {
            if (standalone) in.close();
        }
    }
    public int mask(int x,int y,int z) {
        byte[] a = pages.get(key(x>>3,y>>3,z>>3));
        return a == null ? 0 : a[((x&7)<<6) | ((y&7)<<3) | (z&7)] & 255;
    }
    boolean hasPage(int x,int y,int z) { return pages.containsKey(key(x,y,z)); }
    public record Instance(ThroneSurface mesh, Vector3f min, Vector3f max, Matrix4f inverse) {
        boolean overlaps(int x0,int y0,int z0,int x1,int y1,int z1) {
            return x0 <= max.x && y0 <= max.y && z0 <= max.z && x1 >= min.x && y1 >= min.y && z1 >= min.z;
        }
        public int mask(int x,int y,int z) {
            if (!overlaps(x,y,z,x,y,z)) return 0;
            int out=0;
            for (int j=0; j<8; j++) {
                float a=x+((j&1)==0 ? -.25f:.25f), b=y+((j&2)==0 ? -.25f:.25f), c=z+((j&4)==0 ? -.25f:.25f);
                int u=half(inverse.m00()*a + inverse.m10()*b + inverse.m20()*c + inverse.m30());
                int v=half(inverse.m01()*a + inverse.m11()*b + inverse.m21()*c + inverse.m31());
                int w=half(inverse.m02()*a + inverse.m12()*b + inverse.m22()*c + inverse.m32());
                int bit=(u&1) | ((v&1)<<1) | ((w&1)<<2);
                if ((mesh.mask(u>>1,v>>1,w>>1) & (1<<bit))!=0) out |= 1<<j;
            }
            return out;
        }
        private static int half(float x) { return (int)Math.floor(2f*x+1f); }
    }
    Instance place(Matrix4f m) {
        var min=new Vector3f(); var max=new Vector3f();
        m.transformAab(low,high,min,max);
        return new Instance(this,min.sub(.5f,.5f,.5f),max.add(.5f,.5f,.5f),m.invertAffine());
    }
}
