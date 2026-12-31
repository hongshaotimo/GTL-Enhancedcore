package com.gtl.enhancedcore.integration.ae2;

/** A scheduling hint only. Never owns an inventory, energy or a quantity of goods. */
public interface GridRecovery {
    int enhancedcore$replayAllowance(int requested);
    void enhancedcore$recordReplay(int successfulOffers);
}
