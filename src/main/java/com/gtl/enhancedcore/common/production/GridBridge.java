package com.gtl.enhancedcore.common.production;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.function.BiConsumer;

/** Optional during independent window builds. Hook once and consume receipts, never call payment APIs. */
public final class GridBridge {
    private GridBridge(){}
    private static final Method guard;
    private static final BiConsumer<MetaMachine,BigInteger> receipt=ProductionMeter::receipt;
    static {
        Method predicate=null;
        try {
            var type=Class.forName("com.gtl.enhancedcore.common.grid.GridInsights");
            type.getMethod("listen",BiConsumer.class).invoke(null,receipt);
            predicate=type.getMethod("reserveBlocked",MetaMachine.class);
        }catch(ClassNotFoundException independent){
            // An independent base has only the local commit callbacks.
        }catch(ReflectiveOperationException mismatch){throw new IllegalStateException(mismatch);}
        guard=predicate;
    }
    public static boolean blocked(MetaMachine m){
        try{return guard!=null&&(boolean)guard.invoke(null,m);}
        catch(ReflectiveOperationException bad){return true;}
    }
}
