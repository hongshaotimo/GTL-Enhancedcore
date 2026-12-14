package com.gtl.enhancedcore.integration.ae2;

import java.math.BigInteger;

final class AeAmounts {

    private AeAmounts() {}

    static boolean overflows(long left, long right, long sum) {
        return ((left ^ sum) & (right ^ sum)) < 0;
    }

    static long project(BigInteger amount) {
        return amount.bitLength() <= 63 ? amount.longValue() : amount.signum() > 0 ? Long.MAX_VALUE : Long.MIN_VALUE;
    }
}
