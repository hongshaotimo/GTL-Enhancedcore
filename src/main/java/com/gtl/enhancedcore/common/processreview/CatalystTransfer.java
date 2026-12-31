package com.gtl.enhancedcore.common.processreview;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.StorageHelper;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.function.BooleanSupplier;
import net.minecraft.world.entity.player.Player;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** A one-stack, server-owned escrow on the player entity, saved on logout and copied on respawn. */
final class CatalystTransfer {
    private static final String KEY="GTLProcessTerminalReturn";
    record Receipt(long taken,long accepted,long refunded,long held) {}
    private final ReviewScanner scan;
    private final IActionSource actor;
    private final long topology;

    CatalystTransfer(ReviewScanner scan) {
        this.scan=scan;
        actor=IActionSource.ofPlayer(scan.player);
        topology=GridGeneration.of(scan.grid).enhancedcore$topology();
    }
    boolean sameNetwork() {
        return scan.valid() && topology==GridGeneration.of(scan.grid).enhancedcore$topology();
    }
    GenericStack held() {
        var data=scan.player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return data.contains(KEY) ? GenericStack.readTag(data.getCompound(KEY)) : null;
    }
    boolean occupied() { return scan.player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains(KEY); }
    private void store(AEKey key,long n) {
        var data=scan.player.getPersistentData();
        var saved=data.getCompound(Player.PERSISTED_NBT_TAG);
        if (n>0) saved.put(KEY,GenericStack.writeTag(new GenericStack(key,n)));
        else saved.remove(KEY);
        data.put(Player.PERSISTED_NBT_TAG,saved);
    }
    long simulate(AEKey key,long n) {
        if (n<=0 || occupied() || !sameNetwork()) return 0;
        return StorageHelper.poweredExtraction(scan.grid.getEnergyService(),scan.grid.getStorageService().getInventory(),
                key,n,actor,Actionable.SIMULATE);
    }
    long recover() {
        var stack=held();
        if (stack==null || stack.amount()<=0 || !sameNetwork()) return 0;
        var energy=scan.grid.getEnergyService();
        var storage=scan.grid.getStorageService().getInventory();
        long accept=StorageHelper.poweredInsert(energy,storage,stack.what(),stack.amount(),actor,Actionable.SIMULATE);
        if (accept<=0 || !sameNetwork()) return 0;
        long returned=StorageHelper.poweredInsert(energy,storage,stack.what(),Math.min(accept,stack.amount()),actor,Actionable.MODULATE);
        store(stack.what(),stack.amount()-returned);
        return returned;
    }
    Receipt move(MEPatternBufferPartMachine b,CatalystPort port,AEKey key,long request,BooleanSupplier valid) {
        if (request<=0 || !valid.getAsBoolean()) return new Receipt(0,0,0,0);
        long amount=Math.min(request,simulate(key,request));
        if (amount<=0 || port.insert(b,key,amount,true)!=amount || !valid.getAsBoolean()) return new Receipt(0,0,0,0);
        long before=port.count(b,key);
        long taken=StorageHelper.poweredExtraction(scan.grid.getEnergyService(),scan.grid.getStorageService().getInventory(),
                key,amount,actor,Actionable.MODULATE);
        if (taken<=0) return new Receipt(0,0,0,0);
        store(key,taken);
        long accepted=0;
        if (taken<=amount && valid.getAsBoolean() && port.count(b,key)==before && port.insert(b,key,taken,true)==taken) {
            try { port.insert(b,key,taken,false); }
            catch (RuntimeException callback) {
                GTLEnhancedcore.LOGGER.warn("Checking physical catalyst balance after a failed callback at {}",b.getPos(),callback);
            }
            // A contents listener can throw after the physical write. Account for the actual delta just once.
            accepted=Math.min(taken,Math.max(0,port.count(b,key)-before));
            store(key,taken-accepted);
            if (accepted>0) {
                b.markDirty();
                GridGeneration.changed(scan.grid);
            }
        }
        long returned=taken>accepted ? recover() : 0;
        return new Receipt(taken,accepted,returned,taken-accepted-returned);
    }
}
