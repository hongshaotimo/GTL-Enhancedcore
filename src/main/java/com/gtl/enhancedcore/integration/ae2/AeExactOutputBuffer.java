package com.gtl.enhancedcore.integration.ae2;

import appeng.api.stacks.AEKey;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;

/** The long map remains the upstream view; only out-of-range keys need a wide balance. */
public final class AeExactOutputBuffer extends PendingLongOutputs {
    private static final String WIDE_TAG = "gtl_enhancedcore:ae_output_wide";
    private Map<AEKey, BigInteger> wide;

    public void addAmount(AEKey key, long delta) {
        BigInteger exact = wideAmount(key);
        if (exact != null) {
            setAmount(key, exact.add(BigInteger.valueOf(delta)));
            return;
        }
        long previous = getOrDefault(key, 0L);
        long sum = previous + delta;
        if (AeAmounts.overflows(previous, delta, sum)) {
            setAmount(key, BigInteger.valueOf(previous).add(BigInteger.valueOf(delta)));
        } else if (sum == 0) {
            removeLong(key);
        } else {
            put(key, sum);
        }
    }

    public void addAmount(AEKey key, BigInteger delta) {
        BigInteger exact = wideAmount(key);
        setAmount(key, (exact != null ? exact : BigInteger.valueOf(getOrDefault(key, 0L))).add(delta));
    }

    private void setAmount(AEKey key, BigInteger amount) {
        if (amount.bitLength() > 63) {
            if (wide == null) wide = new HashMap<>();
            wide.put(key, amount);
        } else {
            forgetWideAmount(key);
        }
        if (amount.signum() == 0) removeLong(key);
        else put(key, AeAmounts.project(amount));
    }

    public BigInteger wideAmount(AEKey key) {
        return wide == null ? null : wide.get(key);
    }

    @Override
    void debit(AEKey key, long paid) {
        if (wideAmount(key) != null) addAmount(key, -paid);
        else super.debit(key, paid);
    }

    @Override
    public long removeLong(Object key) {
        forgetWideAmount(key);
        return super.removeLong(key);
    }

    private void forgetWideAmount(Object key) {
        if (wide != null) {
            wide.remove(key);
            if (wide.isEmpty()) wide = null;
        }
    }

    public boolean hasWideAmounts() {
        return wide != null;
    }

    public void mergeBatch(Object2LongOpenHashMap<AEKey> batch) {
        for (var it = batch.object2LongEntrySet().fastIterator(); it.hasNext();) {
            Object2LongMap.Entry<AEKey> entry = it.next();
            AEKey key = entry.getKey();
            BigInteger exact = batch instanceof AeExactOutputBuffer source ? source.wideAmount(key) : null;
            if (exact != null) addAmount(key, exact);
            else addAmount(key, entry.getLongValue());
        }
    }

    @Override
    public void clear() {
        super.clear();
        wide = null;
    }

    public void saveWideAmounts(CompoundTag root) {
        if (wide == null) {
            root.remove(WIDE_TAG);
            return;
        }
        ListTag entries = new ListTag();
        wide.forEach((key, amount) -> {
            CompoundTag entry = new CompoundTag();
            entry.put("key", key.toTagGeneric());
            entry.putByteArray("amount", amount.toByteArray());
            entries.add(entry);
        });
        root.put(WIDE_TAG, entries);
    }

    public void loadWideAmounts(CompoundTag root) {
        ListTag entries = root.getList(WIDE_TAG, Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            AEKey key = AEKey.fromTagGeneric(entry.getCompound("key"));
            byte[] amount = entry.getByteArray("amount");
            if (key != null && amount.length != 0) setAmount(key, new BigInteger(amount));
        }
    }
}
