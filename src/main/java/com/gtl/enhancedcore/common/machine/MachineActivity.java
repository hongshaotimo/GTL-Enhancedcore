package com.gtl.enhancedcore.common.machine;

/** Read-only activity for machines without recipe logic. Never used for processing or persistence. */
public interface MachineActivity {
    boolean enhanced$running();
}
