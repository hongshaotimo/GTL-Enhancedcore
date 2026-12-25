package com.gtl.enhancedcore.common.recipe;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Native Heart of the Cosmos only; no shared ADD energy rewrites. */
public final class HeartOfCosmosEnergyMath {
    public static final long AUXILIARY_PER_PLANE=100L;
    private HeartOfCosmosEnergyMath(){}
    /** Widen BEFORE the product: a positive parallel and positive power factor must never wrap. */
    public static BigDecimal parallelPower(long parallel,long multiplier) {
        return BigDecimal.valueOf(parallel).multiply(BigDecimal.valueOf(multiplier));
    }
    /** Zero is an unavailable optional fluid request, never an accepted zero-cost request. */
    public static long normalAuxiliary(long parallel) {
        return parallel>0&&parallel<=Long.MAX_VALUE/AUXILIARY_PER_PLANE?parallel*AUXILIARY_PER_PLANE:0L;
    }
    /** The native resonance factor is retained. Round only after the full exact positive demand. */
    public static long reducedAuxiliary(long parallel,double scale) {
        if(parallel<=0||!Double.isFinite(scale)||scale<=0)return 0L;
        var required=BigDecimal.valueOf(parallel).multiply(BigDecimal.valueOf(AUXILIARY_PER_PLANE))
                .multiply(BigDecimal.valueOf(scale)).setScale(0,RoundingMode.HALF_UP);
        return required.signum()>0&&required.compareTo(BigDecimal.valueOf(Long.MAX_VALUE))<=0
                ?required.longValueExact():0L;
    }
}
