package com.gtl.enhancedcore.common.processreview;
import net.minecraft.network.chat.Component;
public interface UpgradeSupplyView {
    long enhancedcore$ticket();
    boolean enhancedcore$confirm(int tier);
    Component enhancedcore$status(int tier);
}