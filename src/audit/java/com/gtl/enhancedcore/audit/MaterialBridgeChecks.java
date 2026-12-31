package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import com.gtl.enhancedcore.common.materialtrace.*;
import java.math.BigInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/** Two real NetworkStorage roots. The test storage on the second grid can pass
 * extracts to the first. That is a nested storage fixture, not a physical bus. */
final class MaterialBridgeChecks implements MEStorage {
    final MEStorage upstream;
    final AEFluidKey water;
    long volume;
    boolean forward;
    MaterialBridgeChecks() {
        var tag=new CompoundTag();
        tag.putInt("uniqueTransfer",31);
        water=AEFluidKey.of(((AEFluidKey)WATER).getFluid(),tag);
        upstream=storage.getGrid().getStorageService().getInventory();
        stock.put(water,10008192L);
    }
    public Component getDescription() { return Component.literal("Other grid"); }
    public void getAvailableStacks(KeyCounter counter) {
        counter.add(water,forward?stock.get(water):volume);
    }
    public long insert(AEKey key,long n,Actionable mode,IActionSource source) {
        if (!water.equals(key)) return 0;
        if (mode==Actionable.MODULATE)volume+=n;
        return n;
    }
    public long extract(AEKey key,long n,Actionable mode,IActionSource source) {
        if (!water.equals(key)) return 0;
        if (forward)return upstream.extract(key,n,mode,source);
        long out=Math.min(volume,n);
        if (mode==Actionable.MODULATE)volume-=out;
        return out;
    }
    @SuppressWarnings("unchecked")
    private static void totals(Object t,long in,long out) {
        var h=(MaterialHistory<MaterialSource>)field(t,"history");
        var snapshot=h.totals(1,System.currentTimeMillis()+1000);
        require(!snapshot.partial() && snapshot.in().equals(BigInteger.valueOf(in))
                && snapshot.out().equals(BigInteger.valueOf(out)),"transfer "+snapshot);
        for(var row:snapshot.sources())
            require((row.kind()==MaterialHistory.Kind.OUT || row.kind()==MaterialHistory.Kind.IN)
                    && row.source().type==MaterialSource.Type.OTHER && row.source().order==null
                    && row.source().task==null,"unknown source stays unassigned");
    }
    static void check(IGrid second) throws Exception {
        var first=storage.getGrid();
        require(first!=second,"different roots");
        var endpoint=new MaterialBridgeChecks();
        second.getStorageService().addGlobalStorageProvider(mounts->mounts.mount(endpoint));
        var root=second.getStorageService().getInventory();
        var tracker=Class.forName("com.gtl.enhancedcore.common.materialtrace.MaterialTracker");
        var acquire=tracker.getDeclaredMethod("acquire",IGrid.class,AEKey.class);
        acquire.setAccessible(true);
        var a=acquire.invoke(null,first,endpoint.water);
        var b=acquire.invoke(null,second,endpoint.water);
        var release=tracker.getDeclaredMethod("release",a.getClass());
        release.setAccessible(true);
        try {
            require(a!=b,"distinct grid subscriptions");
            var src=IActionSource.empty();
            long moved=endpoint.upstream.extract(endpoint.water,10000000,Actionable.MODULATE,src);
            require(moved==10000000 && root.insert(endpoint.water,moved,Actionable.MODULATE,src)==moved
                    && endpoint.volume==moved,"actual cross-grid move");
            totals(a,0,10000000);
            totals(b,10000000,0);
            endpoint.forward=true;
            require(root.extract(endpoint.water,4096,Actionable.SIMULATE,src)==4096,"simulate nested");
            totals(a,0,10000000);
            totals(b,10000000,0);
            for(int i=0;i<2;i++)require(root.extract(endpoint.water,4096,Actionable.MODULATE,src)==4096,"committed nested");
            require(root.extract(endpoint.water,4096,Actionable.MODULATE,src)==0,"empty nested");
            totals(a,0,10008192);
            totals(b,10000000,8192);
            record("PASS two grids 10000000 mB, nested storage fixture SIMULATE+4096+4096+0 once per root, caller unknown, no production");
        } finally {
            release.invoke(null,b);
            release.invoke(null,a);
        }
    }
}
