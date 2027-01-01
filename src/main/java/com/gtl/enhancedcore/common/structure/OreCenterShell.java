package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import com.gtl.enhancedcore.common.machine.ore.OreMotion;
import com.gtl.enhancedcore.common.machine.ore.OreWorks;
import it.unimi.dsi.fastutil.ints.Int2ByteOpenHashMap;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

/**
 * OCV2 stores sparse half-block octants and quarter-block rest grids for rotating parts.
 * Solid meshes only. The public collision iterator merges our eight bits with any other air shells.
 */
public final class OreCenterShell {
    private static final int[][] EXTENTS={{9,7,13},{21,13,25},{45,25,49},{81,43,85},{129,69,133}};
    private static final String PATH="/data/gtl_enhancedcore/collision/"+OreWorks.NAME+".bin.gz";
    private static final class Geometry {
        static final Layer[] LAYERS=readLayers();
    }
    private record Layer(Int2ByteOpenHashMap stationary, Part[] moving) {}
    private record Part(int id, float x,float y,float z, int x0,int y0,int z0,
                        int sx,int sy,int sz, byte[] rest, float radialSquared, float axisLimit) {
        static Part read(DataInputStream in) throws IOException {
            int id=in.readUnsignedByte();
            float x=in.readFloat(),y=in.readFloat(),z=in.readFloat();
            int x0=in.readShort(),y0=in.readShort(),z0=in.readShort();
            int sx=in.readUnsignedShort(),sy=in.readUnsignedShort(),sz=in.readUnsignedShort();
            if (id<1||id>3||sx<1||sy<1||sz<1||sx>256||sy>256||sz>256||
                    !Float.isFinite(x+y+z)) throw new IOException("Invalid moving ore component");
            byte[] data=new byte[(sx*sy*sz+7)/8];
            in.readFully(data);
            // Bound only occupied voxels. Reserve room for the outermost sample inside a cell.
            int r2=0,axis=0;
            for(int bit=0;bit<sx*sy*sz;bit++){
                if((data[bit>>>3] & (1<<(bit&7)))==0) continue;
                int a=farEdge(x0+bit/(sy*sz)), b=farEdge(y0+bit/sz%sy), c=farEdge(z0+bit%sz);
                int radial=id==1?b:c;
                r2=Math.max(r2,a*a+radial*radial);
                axis=Math.max(axis,id==1?c:b);
            }
            float radius=(float)Math.sqrt(r2)*.25f+.54f;
            return new Part(id,x,y,z,x0,y0,z0,sx,sy,sz,data,radius*radius,axis*.25f+.375f);
        }
        private static int farEdge(int index) {
            return Math.max(-index,index+1);
        }
        private boolean inside(float a,float b,float c) {
            int i=(int)Math.floor(a*4)-x0, j=(int)Math.floor(b*4)-y0, k=(int)Math.floor(c*4)-z0;
            if(i<0||i>=sx||j<0||j>=sy||k<0||k>=sz)return false;
            int bit=(i*sy+j)*sz+k;
            return (rest[bit>>>3] & (1<<(bit&7)))!=0;
        }
        int sample(int u,int v,int w,OreMotion phase) {
            float px=u-x,py=v-y,pz=w-z;
            float radial=id==1?py:pz;
            if(Math.abs(id==1?pz:py)>axisLimit||px*px+radial*radial>radialSquared)return 0;
            float angle=phase.angle(id);
            float co=(float)Math.cos(angle),si=(float)Math.sin(angle);
            int mask=0;
            for(int q=0;q<8;q++) {
                float a=px+((q&1)*2-1)*.25f,b=py+((q&2)-1)*.25f,c=pz+((q>>2)*2-1)*.25f;
                for(int sample=0;sample<8;sample++){
                    float i=a+((sample&1)*2-1)*.125f,j=b+((sample&2)-1)*.125f,k=c+((sample>>2)*2-1)*.125f;
                    if(id==1 ? inside(i*co+j*si,j*co-i*si,k) : inside(i*co-k*si,j,k*co+i*si)){
                        mask|=1<<q;
                        break;
                    }
                }
            }
            return mask;
        }
    }
    private static int key(int x,int y,int z){return ((x+64)<<16)|((y+1)<<8)|z;}
    private static Layer[] readLayers(){
        try(var src=OreCenterShell.class.getResourceAsStream(PATH)){
            if(src==null)throw new IOException("Missing "+PATH);
            try(var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(src)))) {
                if(in.readInt()!=0x4f435632)throw new IOException("Unknown ore collision data");
                Layer[] layers=new Layer[5];
                for(int i=0;i<5;i++){
                    int n=in.readInt();
                    if(n<1||n>500000)throw new IOException("Invalid ore surface size");
                    var data=new Int2ByteOpenHashMap(n);
                    for(int j=0;j<n;j++){
                        int x=in.readByte(),y=in.readByte(),z=in.readByte()+64;
                        byte mask=in.readByte();
                        if(mask==0||data.put(key(x,y,z),mask)!=0)throw new IOException("Invalid solid at "+x+","+y+","+z);
                    }
                    Part[] moving=new Part[in.readUnsignedByte()];
                    for(int j=0;j<moving.length;j++)moving[j]=Part.read(in);
                    layers[i]=new Layer(data,moving);
                }
                if(in.read()!=-1)throw new IOException("Trailing ore collision data");
                return layers;
            }
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    public static AABB bounds(DraconicModel.Placement place,int tier) {
        int[] d=EXTENTS[tier-1];var lo=new Vector3f();var hi=new Vector3f();
        place.basis().transformAab(new Vector3f(-d[0]*.5f,-1.5f,-.5f),
                new Vector3f(d[0]*.5f,d[1]-1.5f,d[2]-.5f),lo,hi);
        return new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(place.center());
    }
    private record Layout(DraconicModel.Placement place,int tier,AABB box,int[] masks) {}
    final OreCenterMachine machine;
    private volatile Layout layout;
    private OreMotion phase=OreMotion.REST;
    OreCenterShell(OreCenterMachine machine){this.machine=machine;}
    void update() {
        int tier=machine.visualTier();
        if(tier<1||tier>5||!machine.isFormed()||machine.getHolder().self().isRemoved()){
            layout=null;
            return;
        }
        phase=machine.motion(machine.getLevel().getGameTime(),0);
        var p=DraconicModel.Placement.ofPatternOrigin(machine);
        var last=layout;
        if(last!=null&&last.tier==tier&&last.place.equals(p))return;
        int[] masks=new int[256];
        var basis=p.basis();var v=new Vector3f();
        for(int i=0;i<8;i++){
            basis.transformDirection((i&1)*2-1,(i&2)-1,(i>>2)*2-1,v);
            masks[1<<i]=1<<((v.x>0?1:0)|(v.y>0?2:0)|(v.z>0?4:0));
        }
        for(int i=3;i<256;i++)masks[i]=masks[i&(i-1)]|masks[Integer.lowestOneBit(i)];
        layout=new Layout(p,tier,bounds(p,tier),masks);
    }
    boolean intersects(AABB box) {
        var l=layout;
        return l!=null&&machine.isFormed()&&l.box.intersects(box);
    }
    int mask(BlockPos pos) {
        var l=layout;
        if(l==null||!l.box.contains(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)||!machine.isFormed())return 0;
        long cell=l.place.localCell(pos);
        int x=BlockPos.getX(cell),y=BlockPos.getY(cell),z=BlockPos.getZ(cell),key=key(x,y,z);
        int result=0;
        var motion=phase;
        for(int i=0;i<l.tier&&result!=255;i++){
            Layer layer=Geometry.LAYERS[i];
            result|=layer.stationary.get(key)&255;
            if(result!=255)for(Part p:layer.moving)result|=p.sample(x,y,z,motion);
        }
        return l.masks[result];
    }
}
