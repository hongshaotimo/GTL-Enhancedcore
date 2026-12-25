package com.gtl.enhancedcore.common.structure;
import java.io.*;
import java.util.*;
/** Source-triangle raster at 1/16 block, in a lattice centred on the schematic's cell centres.
 * This does NOT fill component bounding boxes. Only watertight components have their interior filled. */
public final class Lcp1Raster {
    public static final int N=16;
    public interface Sink {void fill(int x,int y,int z);}
    public record Clip(int x0,int y0,int z0,int x1,int y1,int z1) {
        int lo(int i){return i==0?x0:i==1?y0:z0;} int hi(int i){return i==0?x1:i==1?y1:z1;}
    }
    public static final class Part {
        final boolean closed;final float[] triangles;
        final double[] b={1e8,1e8,1e8,-1e8,-1e8,-1e8};
        public Part(boolean closed,float[] tri){this.closed=closed;this.triangles=tri;for(int i=0;i<tri.length;i++){int a=i%3;b[a]=Math.min(b[a],tri[i]);b[3+a]=Math.max(b[3+a],tri[i]);}}
        public static Part read(DataInput d)throws IOException{boolean closed=d.readBoolean();int n=d.readInt();if(n<1||n>500000)throw new IOException("CT triangles: "+n);float[] t=new float[9*n];for(int i=0;i<t.length;i++)t[i]=d.readFloat();return new Part(closed,t);}
        public void write(DataOutput d)throws IOException{d.writeBoolean(closed);d.writeInt(triangles.length/9);for(float x:triangles)d.writeFloat(x);}
    }
    private static final class Doubles { double[] a=new double[6];int n;void add(double d){if(n==a.length)a=Arrays.copyOf(a,n*2);a[n++]=d;}}
    private static final class Tmp {final double[][] s=new double[5][32]; final double[] p=s[0]; final int[] coord=new int[3];}
    private static final ThreadLocal<Tmp> TMP=ThreadLocal.withInitial(Tmp::new);
    private static int floor(double a){return (int)Math.floor(a);}
    private static int last(double a,int min){return Math.max(min,(int)Math.ceil(a-1e-8)-1);}
    private static double min(double[] p,int n,int d){double a=p[d];for(int j=1;j<n;j++)a=Math.min(a,p[3*j+d]);return a;}
    private static double max(double[] p,int n,int d){double a=p[d];for(int j=1;j<n;j++)a=Math.max(a,p[3*j+d]);return a;}
    private static int clip(double[] in,int n,double[] out,int axis,double val,boolean low){
        if(n==0)return 0; int m=0; int j=3*(n-1);
        for(int i=0;i<3*n;i+=3){
            double a=in[j+axis]-val,b=in[i+axis]-val;
            boolean from=low?a>=0:a<=0,to=low?b>=0:b<=0;
            if(from!=to){double t=a/(a-b);for(int k=0;k<3;k++)out[m++]=in[j+k]+(in[i+k]-in[j+k])*t;}
            if(to)for(int k=0;k<3;k++)out[m++]=in[i+k];j=i;
        }
        return m/3;
    }
    /** Coordinates passed to sink & clip bounds are in signed microcells, not world blocks. */
    public static void raster(Part part,double cx,double cy,double cz,double[] rot,Clip lim,Sink sink){
        // R(q) in authored local coordinates, then the single lower-pivot translation.
        double[] b=part.b;double lx=(b[0]+b[3])*.5,ly=(b[1]+b[4])*.5,lz=(b[2]+b[5])*.5,
          ex=(b[3]-b[0])*.5,ey=(b[4]-b[1])*.5,ez=(b[5]-b[2])*.5;
        double ax=N*(cx+.5+rot[0]*lx+rot[1]*ly+rot[2]*lz),ay=N*(cy+.5+rot[3]*lx+rot[4]*ly+rot[5]*lz),az=N*(cz+.5+rot[6]*lx+rot[7]*ly+rot[8]*lz);
        double wx=N*(Math.abs(rot[0])*ex+Math.abs(rot[1])*ey+Math.abs(rot[2])*ez),
          wy=N*(Math.abs(rot[3])*ex+Math.abs(rot[4])*ey+Math.abs(rot[5])*ez),wz=N*(Math.abs(rot[6])*ex+Math.abs(rot[7])*ey+Math.abs(rot[8])*ez);
        if(ax+wx<lim.x0||ax-wx>=lim.x1||ay+wy<lim.y0||ay-wy>=lim.y1||az+wz<lim.z0||az-wz>=lim.z1)return;
        Tmp t=TMP.get();double[] p=t.p;float[] tr=part.triangles;
        HashMap<Long,Doubles> hits=part.closed?new HashMap<>():null;
        for(int ii=0;ii<tr.length;ii+=9){
            for(int k=0;k<9;k+=3){
                double x=tr[ii+k],y=tr[ii+k+1],z=tr[ii+k+2];
                p[k]=N*(cx+.5+rot[0]*x+rot[1]*y+rot[2]*z);
                p[k+1]=N*(cy+.5+rot[3]*x+rot[4]*y+rot[5]*z);
                p[k+2]=N*(cz+.5+rot[6]*x+rot[7]*y+rot[8]*z);
            }
            double ux=p[3]-p[0],uy=p[4]-p[1],uz=p[5]-p[2], vx=p[6]-p[0],vy=p[7]-p[1],vz=p[8]-p[2];
            double nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
            int d=Math.abs(nx)>Math.abs(ny)?(Math.abs(nx)>Math.abs(nz)?0:2):(Math.abs(ny)>Math.abs(nz)?1:2);
            if(Math.max(Math.abs(nx),Math.max(Math.abs(ny),Math.abs(nz)))<1e-12)continue;
            if(hits!=null && Math.abs(nz)>1e-9){
                int x0=Math.max(lim.x0,(int)Math.ceil(min(p,3,0)-.5)),x1=Math.min(lim.x1-1,floor(max(p,3,0)-.5));
                int y0=Math.max(lim.y0,(int)Math.ceil(min(p,3,1)-.5)),y1=Math.min(lim.y1-1,floor(max(p,3,1)-.5));
                for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){double xx=x+.5-p[0],yy=y+.5-p[1],w=(xx*vy-yy*vx)/nz,v=(ux*yy-uy*xx)/nz;
                    if(w>=-1e-9 && v>=-1e-9 && w+v<=1+1e-9)hits.computeIfAbsent(((long)x<<32)|(y&0xffffffffL),key->new Doubles()).add(p[2]+w*uz+v*vz);}
            }
            // Clip the actual triangle against each projected microcolumn. Its remaining
            // convex polygon gives the entire depth interval; an empty projection adds nothing.
            int a=(d+1)%3,bx=(d+2)%3;int amin=floor(min(p,3,a)),amax=Math.min(lim.hi(a)-1,last(max(p,3,a),amin));
            int cmin=floor(min(p,3,d)),cmax=last(max(p,3,d),cmin);
            if(cmax<lim.lo(d)||cmin>=lim.hi(d))continue;
            for(int i=Math.max(amin,lim.lo(a));i<=amax;i++){
                int n=clip(p,3,t.s[1],a,i,true);n=clip(t.s[1],n,t.s[2],a,i+1,false);
                if(n<3)continue;
                int bmin=floor(min(t.s[2],n,bx)),bmax=Math.min(lim.hi(bx)-1,last(max(t.s[2],n,bx),bmin));
                for(int j=Math.max(bmin,lim.lo(bx));j<=bmax;j++){
                    int m=clip(t.s[2],n,t.s[3],bx,j,true);m=clip(t.s[3],m,t.s[4],bx,j+1,false);
                    if(m<3)continue;
                    int k0=floor(min(t.s[4],m,d)),k1=Math.min(lim.hi(d)-1,last(max(t.s[4],m,d),k0));
                    int[] xyz=t.coord;xyz[a]=i;xyz[bx]=j;for(int k=Math.max(lim.lo(d),k0);k<=k1;k++){xyz[d]=k;sink.fill(xyz[0],xyz[1],xyz[2]);}
                }
            }
        }
        if(hits!=null)for(var entry:hits.entrySet()){
            int x=(int)(entry.getKey()>>32),y=(int)(long)entry.getKey();Doubles h=entry.getValue();Arrays.sort(h.a,0,h.n);int n=0;
            for(int i=0;i<h.n;i++)if(n==0 || h.a[i]-h.a[n-1]>1e-5)h.a[n++]=h.a[i];
            // A grazing ray can touch a vertex without a valid pair. Do not invent a filled column.
            if((n&1)!=0)continue;
            for(int i=0;i<n;i+=2){int lo=Math.max(lim.z0,(int)Math.ceil(h.a[i]-.5)),hi=Math.min(lim.z1-1,floor(h.a[i+1]-.5));
                for(int z=lo;z<=hi;z++)sink.fill(x,y,z);}
        }
    }
    public static final double[] IDENTITY={1,0,0,0,1,0,0,0,1};
    /** Source track's axis-angle is exactly equivalent to its XYZW quaternion. */
    public static double[] rotation(double ax,double ay,double az,double angle) {
        angle=Math.IEEEremainder(angle,2*Math.PI);
        if(Math.abs(angle)<1e-6)return IDENTITY;
        double c=Math.cos(angle),s=Math.sin(angle),t=1-c;
        return new double[]{c+ax*ax*t,ax*ay*t-az*s,ax*az*t+ay*s,ay*ax*t+az*s,c+ay*ay*t,ay*az*t-ax*s,az*ax*t-ay*s,az*ay*t+ax*s,c+az*az*t};
    }
    public static int key(int x,int y,int z){return ((x&1023)<<20)|((y&1023)<<10)|(z&1023);}
    public static int component(int key,int s){return ((key>>>s & 1023)^512)-512;}
    public static int index(int x,int y,int z){return ((x&15)<<8)|((y&15)<<4)|(z&15);}
}
