package com.gtl.enhancedcore.common.performance;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.objects.Object2LongFunction;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.Collection;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.ToLongFunction;

/**
 * Empty server-side pattern slots can outnumber used ones by thousands. Each still owns
 * normal fastutil tables and views. Before hashing the first insertion, restore the exact
 * default table geometry: iteration order matters for ingredient matching and extraction.
 */
public final class PatternSlotStorage {
    private static final int DEFAULT = HashCommon.arraySize(Hash.DEFAULT_INITIAL_SIZE, Hash.DEFAULT_LOAD_FACTOR);

    private PatternSlotStorage() {}

    public static <K> Object2LongOpenHashMap<K> amounts() { return new Amounts<>(); }
    public static <K> ObjectOpenHashSet<K> supplies() { return new Supplies<>(); }

    // fastutil 8.5.9: addTo writes directly; these other methods call private insert().
    // Bulk operations can expand the table before inserting anything.
    private static final class Amounts<K> extends Object2LongOpenHashMap<K> {
        private transient boolean unopened = true, trimming;

        Amounts() { super(0); }

        private void open() {
            if (!unopened) return;
            if (n < DEFAULT) super.rehash(DEFAULT);
            unopened = false;
        }

        @Override public long addTo(K key, long delta) { open(); return super.addTo(key, delta); }
        @Override public long put(K key, long value) { open(); return super.put(key, value); }
        @Override public long putIfAbsent(K key, long value) { open(); return super.putIfAbsent(key, value); }
        @Override public void putAll(Map<? extends K, ? extends Long> values) {
            if (!values.isEmpty()) open();
            super.putAll(values);
        }
        @Override public long computeIfAbsent(K key, ToLongFunction<? super K> f) {
            open();
            return super.computeIfAbsent(key, f);
        }
        @Override public long computeIfAbsent(K key, Object2LongFunction<? super K> f) {
            open();
            return super.computeIfAbsent(key, f);
        }
        @Override public long computeLong(K key, BiFunction<? super K, ? super Long, ? extends Long> f) {
            open();
            return super.computeLong(key, f);
        }
        @Override public long merge(K key, long value, BiFunction<? super Long, ? super Long, ? extends Long> f) {
            open();
            return super.merge(key, value, f);
        }

        // super(0) installs a lower final minN. Reject only automatic shrinkage below
        // the normal floor, never an explicit trim request or growth from a trimmed table.
        @Override protected void rehash(int capacity) {
            if (!trimming && minN != 0 && capacity < n && capacity < DEFAULT) return;
            super.rehash(capacity);
        }
        @Override public boolean trim(int expected) {
            open();
            trimming = true;
            try { return super.trim(expected); }
            finally { trimming = false; }
        }
    }

    private static final class Supplies<K> extends ObjectOpenHashSet<K> {
        private transient boolean unopened = true, trimming;

        Supplies() { super(0); }

        private void open() {
            if (!unopened) return;
            if (n < DEFAULT) super.rehash(DEFAULT);
            unopened = false;
        }

        @Override public boolean add(K key) { open(); return super.add(key); }
        @Override public K addOrGet(K key) { open(); return super.addOrGet(key); }
        @Override public boolean addAll(Collection<? extends K> keys) {
            if (!keys.isEmpty()) open();
            return super.addAll(keys);
        }
        @Override protected void rehash(int capacity) {
            if (!trimming && minN != 0 && capacity < n && capacity < DEFAULT) return;
            super.rehash(capacity);
        }
        @Override public boolean trim(int expected) {
            open();
            trimming = true;
            try { return super.trim(expected); }
            finally { trimming = false; }
        }
    }
}
