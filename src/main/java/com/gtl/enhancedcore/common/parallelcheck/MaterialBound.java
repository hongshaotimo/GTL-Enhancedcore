package com.gtl.enhancedcore.common.parallelcheck;

import com.gtl.enhancedcore.common.recipe.iv.LongAllocation;
import java.lang.ref.WeakReference;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/** Independent requirements or a provable cut of the admission graph. Never sum across different units. */
record MaterialBound<K>(WeakReference<K> identity, BigInteger each, BigInteger fixed, BigInteger available,
                        boolean chance, boolean joint, boolean ambiguous, boolean partial) {
    K key() { return identity.get(); }
    BigInteger shortage(long target) {
        if (partial || ambiguous) return null;
        return each.multiply(BigInteger.valueOf(target)).add(fixed).subtract(available).max(BigInteger.ZERO);
    }
    BigInteger support() {
        if (partial || ambiguous || each.signum() == 0) return null;
        return available.subtract(fixed).max(BigInteger.ZERO).divide(each);
    }
    /** Match an unchanged failed attempt without allocating quantity objects or retaining stack data. */
    static final class Memo<K> {
        private final long[] masks, units, amounts;
        private final WeakReference<?>[] keys;
        private final int flags;
        private final List<MaterialBound<K>> rows;

        Memo(LongAllocation.Proof<K> p) {
            int flags = 0;
            long used = 0;
            masks = new long[p.size()];
            units = new long[p.size()];
            for (int i = 0; i < p.size(); i++) {
                masks[i] = p.mask(i);
                used |= masks[i];
                units[i] = p.per(i);
                if (p.fixed(i)) flags |= 1 << i;
                if (p.chanced(i)) flags |= 1 << (i + LongAllocation.Proof.ROWS);
            }
            this.flags = flags;
            amounts = new long[Long.SIZE - Long.numberOfLeadingZeros(used)];
            keys = new WeakReference<?>[amounts.length];
            while (used != 0) {
                int i = Long.numberOfTrailingZeros(used);
                amounts[i] = p.quantity(i);
                keys[i] = new WeakReference<>(p.key(i));
                used &= used - 1;
            }
            rows = capture(p);
        }

        boolean matches(LongAllocation.Proof<K> p) {
            if (p.partial() || p.size() != masks.length) return false;
            long used = 0;
            for (int i = 0; i < masks.length; i++) {
                if (masks[i] != p.mask(i) || units[i] != p.per(i)
                        || p.fixed(i) != ((flags & 1 << i) != 0)
                        || p.chanced(i) != ((flags & 1 << (i + LongAllocation.Proof.ROWS)) != 0)) return false;
                used |= masks[i];
            }
            while (used != 0) {
                int i = Long.numberOfTrailingZeros(used);
                // Distinct instances are re-captured, never compared by display name or truncated hash.
                if (amounts[i] != p.quantity(i) || keys[i].get() != p.key(i)) return false;
                used &= used - 1;
            }
            return true;
        }
        List<MaterialBound<K>> rows() { return rows; }
    }

    static <K> List<MaterialBound<K>> capture(LongAllocation.Proof<K> p) {
        if (p == null || p.partial()) return List.of();
        var rows = new ArrayList<MaterialBound<K>>(p.size());
        int used = 0;
        for (int i = 0; i < p.size(); i++) {
            if ((used & 1 << i) != 0) continue;
            long sources = p.mask(i);
            boolean joint = false, ambiguous = false, chance = false;
            BigInteger each = BigInteger.ZERO, fixed = BigInteger.ZERO, amount = BigInteger.ZERO;
            for (int j = 0; j < p.size(); j++) {
                if (j != i && (sources & p.mask(j)) == 0) continue;
                if (p.mask(j) != sources) { ambiguous = true; continue; }
                used |= 1 << j;
                if (j != i) joint = true;
                chance |= p.chanced(j);
                if (p.fixed(j)) fixed = fixed.add(BigInteger.valueOf(p.per(j)));
                else each = each.add(BigInteger.valueOf(p.per(j)));
            }
            K key = null;
            while (sources != 0) {
                int n = Long.numberOfTrailingZeros(sources);
                amount = amount.add(BigInteger.valueOf(p.quantity(n)));
                if (key == null) key = p.key(n);
                else if (!key.equals(p.key(n))) ambiguous = true;
                sources &= sources - 1;
            }
            rows.add(new MaterialBound<>(new WeakReference<>(ambiguous ? null : key), each, fixed, amount,
                    chance, joint || ambiguous, ambiguous, false));
        }
        return List.copyOf(rows);
    }
}
